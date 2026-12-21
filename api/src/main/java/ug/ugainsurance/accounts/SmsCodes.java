package ug.ugainsurance.accounts;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.domain.OtpCode;
import ug.ugainsurance.accounts.infrastructure.ClientRepository;
import ug.ugainsurance.accounts.infrastructure.OtpCodeRepository;
import ug.ugainsurance.notifications.SmsSendException;
import ug.ugainsurance.notifications.SmsSender;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One-time SMS codes (SDD 5.2.1 i): 6 digits, valid 5 minutes, at most 5 tries, and at most
 * 3 resends an hour (4 codes an hour per number), with a minute between sends. Only a keyed
 * hash of the code is stored. A confirmed code returns a 10-minute ticket for the next step.
 */
@Service
public class SmsCodes {

    /**
     * What a code can be for. A code made for one purpose is refused for another, so a code read out for
     * signing up cannot reset a PIN.
     */
    public static final Set<String> PURPOSES = Set.of("register", "new_device", "reset_pin");
    /**
     * Five minutes (SDD 5.2.1 i): long enough to read an SMS on a slow network, too short to be worth stealing.
     */
    static final Duration LIFETIME = Duration.ofMinutes(5);
    /**
     * A new code cannot be asked for within 60 seconds. It stops a double tap from sending two SMS and
     * costing two messages.
     */
    static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    /**
     * Five wrong guesses and the code is dead: a 6-digit code has a million values, so five tries is a one in
     * 200,000 chance.
     */
    static final int MAX_TRIES = 5;
    /**
     * The first code and the 3 resends an hour of SDD 5.2.1 i. It also caps what a stranger typing
     * someone else's number can cost the insurer in SMS.
     */
    static final int MAX_PER_HOUR = 4;
    /** Codes one sender address may ask for in an hour, across all numbers (stops SMS pumping). */
    static final int MAX_PER_IP_PER_HOUR = 10;

    /** Sent: when the code stops working and when another may be asked for. */
    public record Sent(String phone, long expiresInSeconds, long resendInSeconds) {
    }

    private final OtpCodeRepository codes;
    private final ClientRepository clients;
    private final SmsSender sms;
    private final Secrets secrets;
    private final ClientTokens tokens;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public SmsCodes(OtpCodeRepository codes, ClientRepository clients, SmsSender sms, Secrets secrets, ClientTokens tokens) {
        this.codes = codes;
        this.clients = clients;
        this.sms = sms;
        this.secrets = secrets;
        this.tokens = tokens;
        this.clock = Clock.systemUTC();
    }

    @Transactional
    public Sent send(String rawPhone, String purpose, String ip) {
        String phone = Phones.e164(rawPhone);
        if (!PURPOSES.contains(purpose)) {
            throw ApiException.badRequest("invalid_purpose", "Purpose must be register, new_device or reset_pin", "purpose");
        }
        UUID insurer = InsurerContext.require();
        boolean registered = clients.findByInsurerIdAndPhone(insurer, phone).filter(c -> "active".equals(c.getStatus())).isPresent();
        if ("register".equals(purpose) && registered) {
            throw ApiException.conflict("phone_registered", "This number already has an account. Log in instead.");
        }
        if (!"register".equals(purpose) && !registered) {
            throw ApiException.notFound("no_account", "No account uses this number. Create one instead.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Optional<OtpCode> last = codes.findFirstByInsurerIdAndPhoneOrderByCreatedAtDesc(insurer, phone);
        if (last.isPresent() && last.get().getCreatedAt().isAfter(now.minus(RESEND_AFTER))) {
            long wait = Duration.between(now, last.get().getCreatedAt().plus(RESEND_AFTER)).toSeconds() + 1;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "resend_too_soon", "Wait " + wait + " seconds before asking again");
        }
        if (ip != null && codes.countByRequestedIpAndCreatedAtAfter(ip, now.minusHours(1)) >= MAX_PER_IP_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_codes",
                    "Too many codes have been asked for from this connection. Try again in an hour.");
        }
        if (codes.countByInsurerIdAndPhoneAndCreatedAtAfter(insurer, phone, now.minusHours(1)) >= MAX_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_codes",
                    "Too many codes for this number. Try again in an hour.");
        }
        String code = "%06d".formatted(random.nextInt(1_000_000));
        OtpCode row = new OtpCode();
        row.setInsurerId(insurer);
        row.setPhone(phone);
        row.setPurpose(purpose);
        row.setCodeHash(secrets.hashCode(phone, purpose, code));
        row.setExpiresAt(now.plus(LIFETIME));
        row.setCreatedAt(now);
        row.setRequestedIp(ip);
        codes.save(row);
        // No name, ID or policy detail in the SMS (FR-N-04)
        try {
            sms.send(phone, "Your UgaInsurance code is " + code + ". It expires in 5 minutes. Never share it.", null);
        } catch (SmsSendException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "sms_unavailable",
                    "We could not send the SMS just now. Try again in a minute.");
        }
        return new Sent(Phones.masked(phone), LIFETIME.toSeconds(), RESEND_AFTER.toSeconds());
    }

    /**
     * Marks a ticket used, in the caller's transaction: a second use is refused. If the step that
     * uses it fails and rolls back, the ticket can be tried again.
     */
    @Transactional
    public void useTicket(ClientTokens.Ticket ticket) {
        OtpCode row = codes.findById(ticket.codeId()).filter(c -> c.getInsurerId().equals(ticket.insurerId())
                        && c.getPhone().equals(ticket.phone()) && c.getPurpose().equals(ticket.purpose()))
                .orElseThrow(SmsCodes::ticketInvalid);
        if (row.getTicketUsedAt() != null) {
            throw ticketInvalid();
        }
        row.setTicketUsedAt(OffsetDateTime.now(clock));
        codes.flush();
    }

    private static ApiException ticketInvalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "ticket_invalid", "This step has expired. Ask for a new SMS code.", "ticket");
    }

    /** A wrong try is counted even though the request fails, so the rollback is suppressed. */
    @Transactional(noRollbackFor = ApiException.class)
    public String verify(String rawPhone, String purpose, String code) {
        String phone = Phones.e164(rawPhone);
        UUID insurer = InsurerContext.require();
        OffsetDateTime now = OffsetDateTime.now(clock);
        OtpCode row = codes.findFirstByInsurerIdAndPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(insurer, phone, purpose)
                .filter(c -> c.getExpiresAt().isAfter(now) && c.getAttempts() < MAX_TRIES)
                .orElseThrow(() -> ApiException.unprocessable("code_expired", "This code has expired. Ask for a new one.", "code"));
        if (code == null || !Secrets.sameHash(row.getCodeHash(), secrets.hashCode(phone, purpose, code.trim()))) {
            row.setAttempts(row.getAttempts() + 1);
            int left = MAX_TRIES - row.getAttempts();
            if (left == 0) {
                throw ApiException.unprocessable("code_expired", "Too many tries. Ask for a new code.", "code");
            }
            throw ApiException.unprocessable("wrong_code",
                    "That code is not right. " + left + (left == 1 ? " try" : " tries") + " left.", "code");
        }
        row.setConsumedAt(now);
        return tokens.ticket(phone, purpose, insurer, row.getId());
    }
}
