package ug.ugainsurance.applications;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.ApplicationViews.FrequencyOption;
import ug.ugainsurance.applications.ApplicationViews.PolicyRef;
import ug.ugainsurance.applications.ApplicationViews.Summary;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.Beneficiary;
import ug.ugainsurance.applications.domain.Confirmation;
import ug.ugainsurance.applications.domain.Policy;
import ug.ugainsurance.applications.domain.Quote;
import ug.ugainsurance.applications.domain.SigningRecord;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.BeneficiaryRepository;
import ug.ugainsurance.applications.infrastructure.ConfirmationRepository;
import ug.ugainsurance.applications.infrastructure.PolicyRepository;
import ug.ugainsurance.applications.infrastructure.QuoteRepository;
import ug.ugainsurance.applications.infrastructure.SigningRecordRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.notifications.SmsSendException;
import ug.ugainsurance.notifications.SmsSender;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * Confirming and signing a quote (UC-03; FR-P-05 to FR-P-07).
 *
 * <ol>
 *   <li>The client reads the one-screen summary and picks how often to pay.</li>
 *   <li>Confirming stores the quote, the frequency and the content version they read.</li>
 *   <li>A 6-digit code goes by SMS to their registered number. It works for 5 minutes and only
 *       for that exact summary: if the frequency, quote or beneficiaries change, it stops working.</li>
 *   <li>Three wrong codes lock signing for 30 minutes.</li>
 *   <li>The right code signs: the quote and beneficiaries freeze, and the policy is created
 *       awaiting payment. Cover starts only once the first payment arrives (FR-M-02).</li>
 * </ol>
 */
@Service
@Transactional
public class Signing {

    /**
     * The signing rules of FR-P-07: a code works for 5 minutes, three wrong tries lock signing for 30 minutes, a
     * new code cannot be asked for within a minute, and at most 5 are sent an hour. The lock is long on purpose:
     * signing makes a contract, so a guess must be expensive.
     */
    static final Duration CODE_LIFETIME = Duration.ofMinutes(5);
    static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    static final Duration LOCK = Duration.ofMinutes(30);
    static final int MAX_TRIES = 3;
    static final int MAX_CODES_AN_HOUR = 5;
    /**
     * Times in SMS and on screen are Ugandan time, not the server's.
     */
    private static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ApplicationRepository applications;
    private final QuoteRepository quotes;
    private final ConfirmationRepository confirmations;
    private final SigningRecordRepository records;
    private final PolicyRepository policies;
    private final BeneficiaryRepository beneficiaries;
    private final ApplicationStates states;
    private final ApplicationParts parts;
    private final PublishedContent content;
    private final ClientDirectory clients;
    private final SmsSender sms;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;
    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    Signing(ApplicationRepository applications, QuoteRepository quotes, ConfirmationRepository confirmations,
            SigningRecordRepository records, PolicyRepository policies, BeneficiaryRepository beneficiaries,
            ApplicationStates states, ApplicationParts parts, PublishedContent content, ClientDirectory clients,
            SmsSender sms, AuditLog audit, JdbcTemplate jdbc, @Value("${ugainsurance.security.pepper:}") String pepper) {
        this.applications = applications;
        this.quotes = quotes;
        this.confirmations = confirmations;
        this.records = records;
        this.policies = policies;
        this.beneficiaries = beneficiaries;
        this.states = states;
        this.parts = parts;
        this.content = content;
        this.clients = clients;
        this.sms = sms;
        this.audit = audit;
        this.jdbc = jdbc;
        if (pepper == null || pepper.length() < 16) {
            throw new IllegalStateException("Set ugainsurance.security.pepper (PIN_PEPPER) to at least 16 characters");
        }
        this.key = ("sign:" + pepper).getBytes(StandardCharsets.UTF_8);
    }

    /** The one-screen summary (FR-P-05). */
    @Transactional(readOnly = true)
    public Summary summary(UUID clientId, UUID id) {
        return view(own(clientId, id));
    }

    /**
     * The client accepts the summary and picks a frequency (FR-P-05). Stores the content
     * version with the confirmation (FR-P-06). Stores the content
     * version they read with the quote. Choosing again before signing replaces the choice, and any
     * code already sent stops working because the summary changed.
     */
    public Summary confirm(UUID clientId, UUID id, String frequency, Boolean accepted) {
        Application a = own(clientId, id);
        if (!ApplicationStates.QUOTED.equals(a.getStatus()) && !ApplicationStates.CONFIRMED.equals(a.getStatus())) {
            throw notSignable(a);
        }
        Quote q = current(a);
        if (expired(q)) {
            throw ApiException.conflict("quote_expired", "This quote has expired. Ask the insurer for a new one.");
        }
        if (!Boolean.TRUE.equals(accepted)) {
            throw ApiException.unprocessable("accept_required", "Tick to say you have read the summary and accept it", "accepted");
        }
        String f = frequency == null ? "" : frequency.trim();
        if (option(q, f) == null) {
            throw ApiException.unprocessable("invalid_frequency", "Choose one of the ways to pay shown", "frequency");
        }
        Confirmation c = confirmations.findByQuoteId(q.getId()).orElseGet(Confirmation::new);
        c.setInsurerId(a.getInsurerId());
        c.setQuote(q);
        c.setVersionId(a.getContentVersionId());
        c.setConfirmedById(clientId);
        c.setFrequency(f);
        c.setConfirmedAt(OffsetDateTime.now());
        confirmations.save(c);
        a.setUpdatedAt(OffsetDateTime.now());
        if (ApplicationStates.QUOTED.equals(a.getStatus())) {
            q.setStatus("confirmed");
            quotes.save(q);
            states.move(a, ApplicationStates.CONFIRMED, Actor.client(clientId), "quote_confirmed", null);
        } else {
            audit.record(Actor.client(clientId), "quote_reconfirmed", "applications", a.getId(), Map.of("frequency", f));
        }
        return view(applications.save(a));
    }

    /** Sends the signing code to the client's registered number (FR-P-07). */
    public Summary sendCode(UUID clientId, UUID id, String device) {
        Application a = own(clientId, id);
        if (!ApplicationStates.CONFIRMED.equals(a.getStatus())) {
            throw notSignable(a);
        }
        Quote q = current(a);
        if (expired(q)) {
            throw ApiException.conflict("quote_expired", "This quote has expired. Ask the insurer for a new one.");
        }
        OffsetDateTime now = OffsetDateTime.now();
        locked(a, now);
        SigningRecord last = records.findFirstByApplicationIdOrderByCreatedAtDesc(a.getId()).orElse(null);
        if (last != null && last.getSignedAt() == null && last.getCreatedAt().isAfter(now.minus(RESEND_AFTER))) {
            long wait = Duration.between(now, last.getCreatedAt().plus(RESEND_AFTER)).toSeconds() + 1;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "code_recently_sent",
                    "A code was just sent. You can ask for another in " + wait + " seconds.");
        }
        if (records.countByApplicationIdAndCreatedAtAfter(a.getId(), now.minusHours(1)) >= MAX_CODES_AN_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_codes", "Too many codes for this summary. Try again in an hour.");
        }
        Confirmation c = confirmation(q);
        ClientDirectory.Person person = clients.find(clientId)
                .orElseThrow(() -> ApiException.notFound("client_not_found", "No such client"));
        String hash = summaryHash(a, q, c);
        String code = "%06d".formatted(random.nextInt(1_000_000));
        SigningRecord r = new SigningRecord();
        r.setInsurerId(a.getInsurerId());
        r.setApplication(a);
        r.setConfirmation(c);
        r.setSummaryVersionId(c.getVersionId());
        r.setSummaryHash(hash);
        r.setPhone(person.phone());
        r.setDevice(device(device));
        r.setCodeHash(codeHash(a.getId(), hash, code));
        r.setExpiresAt(now.plus(CODE_LIFETIME));
        r.setCreatedAt(now);
        records.save(r);
        audit.record(Actor.client(clientId), "signing_code_sent", "applications", a.getId(), Map.of());
        // The code only, never the premium or names (FR-N-04)
        try {
            sms.send(person.phone(), "Your UgaInsurance signing code is " + code
                    + ". Entering it signs your cover summary. It expires in 5 minutes. Never share it.", null);
        } catch (SmsSendException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "sms_unavailable",
                    "We could not send the SMS just now. Try again in a minute.");
        }
        return view(a);
    }

    /**
     * Signs with the code (FR-P-06, FR-P-07). A wrong code counts a try, kept even though the
     * request fails; the third locks signing for 30 minutes. The right code freezes the quote and
     * beneficiaries and creates the policy, awaiting payment, in one transaction.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Summary sign(UUID clientId, UUID id, String code, String device) {
        Application a = own(clientId, id);
        if (!ApplicationStates.CONFIRMED.equals(a.getStatus())) {
            throw notSignable(a);
        }
        OffsetDateTime now = OffsetDateTime.now();
        locked(a, now);
        SigningRecord r = records.findFirstByApplicationIdOrderByCreatedAtDesc(a.getId())
                .filter(x -> x.getSignedAt() == null)
                .orElseThrow(() -> ApiException.unprocessable("no_code", "Ask for a signing code first", "code"));
        if (!r.getExpiresAt().isAfter(now)) {
            throw ApiException.unprocessable("code_expired", "This code has expired. Ask for a new one.", "code");
        }
        Quote q = current(a);
        if (expired(q)) {
            throw ApiException.conflict("quote_expired", "This quote has expired. Ask the insurer for a new one.");
        }
        Confirmation c = confirmation(q);
        String hash = summaryHash(a, q, c);
        if (!hash.equals(r.getSummaryHash())) {
            throw ApiException.conflict("summary_changed",
                    "The summary changed after the code was sent. Read it again and ask for a new code.");
        }
        String entered = code == null ? "" : code.replaceAll("\\s", "");
        if (!MessageDigest.isEqual(codeHash(a.getId(), hash, entered).getBytes(StandardCharsets.UTF_8),
                r.getCodeHash().getBytes(StandardCharsets.UTF_8))) {
            r.setAttempts(r.getAttempts() + 1);
            int left = MAX_TRIES - r.getAttempts();
            if (left <= 0) {
                r.setLockedUntil(now.plus(LOCK));
                records.save(r);
                audit.record(Actor.client(clientId), "signing_locked", "applications", a.getId(), Map.of());
                throw new ApiException(HttpStatus.LOCKED, "signing_locked", "Three wrong codes. For your safety, signing is locked until "
                        + r.getLockedUntil().atZoneSameInstant(KAMPALA).format(TIME) + ".", "code");
            }
            records.save(r);
            throw ApiException.unprocessable("wrong_code",
                    "That code is not right. " + left + (left == 1 ? " try" : " tries") + " left.", "code");
        }
        r.setSignedAt(now);
        if (device != null) {
            r.setDevice(device(device));
        }
        records.save(r);
        c.setSignedAt(now);
        confirmations.save(c);
        q.setStatus("signed");
        q.setSignedAt(now);
        quotes.save(q);
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.SIGNED, Actor.client(clientId), "application_signed", null);
        applications.save(a);

        LocalDate today = LocalDate.now(KAMPALA);
        LocalDate start = q.getCoverStart().isBefore(today) ? today : q.getCoverStart();
        Policy p = new Policy();
        p.setInsurerId(a.getInsurerId());
        p.setConfirmation(c);
        p.setClientId(clientId);
        p.setProductId(a.getProductId());
        p.setContentVersionId(c.getVersionId());
        p.setNumber("POL-" + today.getYear() + "-" + jdbc.queryForObject("select nextval('policy_number_seq')", Long.class));
        p.setStartDate(start);
        p.setEndDate(start.plusYears(1).minusDays(1));
        p.setFrequency(c.getFrequency());
        policies.saveAndFlush(p);
        audit.record(Actor.client(clientId), "policy_created", "policies", p.getId(), Map.of("number", p.getNumber()));
        return view(a);
    }

    // ---- helpers ----

    private Application own(UUID clientId, UUID id) {
        return applications.findByIdAndInsurerId(id, InsurerContext.require())
                .filter(a -> a.getClientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("application_not_found", "No such application"));
    }

    private static ApiException notSignable(Application a) {
        return switch (a.getStatus()) {
            case "quoted" -> ApiException.conflict("confirm_first", "Confirm the summary first");
            case "signed", "active" -> ApiException.conflict("already_signed", "This summary is already signed");
            case "expired" -> ApiException.conflict("quote_expired", "This quote has expired. Ask the insurer for a new one.");
            default -> ApiException.conflict("no_quote", "There is no quote to sign yet");
        };
    }

    private Quote current(Application a) {
        return quotes.findByApplicationIdOrderByCreatedAtDesc(a.getId()).stream()
                .filter(q -> Set.of("issued", "confirmed", "signed").contains(q.getStatus()))
                .findFirst()
                .orElseThrow(() -> ApiException.conflict("no_quote", "There is no quote to sign yet"));
    }

    private Confirmation confirmation(Quote q) {
        return confirmations.findByQuoteId(q.getId())
                .orElseThrow(() -> ApiException.conflict("confirm_first", "Confirm the summary first"));
    }

    private static boolean expired(Quote q) {
        return q.getValidUntil().isBefore(LocalDate.now(KAMPALA));
    }

    private void locked(Application a, OffsetDateTime now) {
        records.findByApplicationIdAndLockedUntilAfter(a.getId(), now).stream()
                .map(SigningRecord::getLockedUntil).max(Comparator.naturalOrder())
                .ifPresent(until -> {
                    throw new ApiException(HttpStatus.LOCKED, "signing_locked", "Signing is locked after three wrong codes. Try again after "
                            + until.atZoneSameInstant(KAMPALA).format(TIME) + ".");
                });
    }

    static FrequencyOption option(Quote q, String frequency) {
        return ApplicationParts.options(q).stream().filter(o -> o.frequency().equals(frequency)).findFirst().orElse(null);
    }

    /**
     * What the code is bound to: the quote and its figures, the chosen frequency, the content
     * version and the beneficiaries. Any change gives another hash, so an old code stops working.
     */
    String summaryHash(Application a, Quote q, Confirmation c) {
        StringBuilder s = new StringBuilder()
                .append(a.getId()).append('|').append(q.getId()).append('|').append(c.getFrequency()).append('|')
                .append(c.getVersionId()).append('|').append(q.getPremiumUgx()).append('|').append(q.getSumInsuredUgx())
                .append('|').append(q.getExcessUgx()).append('|').append(q.getCoverStart()).append('|')
                .append(q.getValidUntil()).append('|').append(q.getInsuredSummary()).append('|').append(q.getTerms())
                .append('|').append(q.getFrequencyOptions());
        List<Beneficiary> people = beneficiaries.findByApplicationIdOrderByCreatedAtAsc(a.getId()).stream()
                .sorted(Comparator.comparing(b -> b.getId().toString())).toList();
        for (Beneficiary b : people) {
            s.append('|').append(b.getId()).append(':').append(b.getFirstName()).append(':').append(b.getMiddleName())
                    .append(':').append(b.getSurname()).append(':').append(b.getRelationship()).append(':')
                    .append(b.getPhone()).append(':').append(b.getSharePercent());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String codeHash(UUID applicationId, String summaryHash, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((applicationId + ":" + summaryHash + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String device(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        return userAgent.length() > 200 ? userAgent.substring(0, 200) : userAgent;
    }

    Summary view(Application a) {
        PublishedContent.ProductTerms p = content.terms(a.getProductId()).orElseThrow();
        ApplicationViews.Quote quote = parts.currentQuote(a.getId());
        Quote q = quote == null ? null : quotes.findById(quote.id()).orElse(null);
        Confirmation c = q == null ? null : confirmations.findByQuoteId(q.getId()).orElse(null);
        FrequencyOption chosen = c == null ? null : option(q, c.getFrequency());
        OffsetDateTime now = OffsetDateTime.now();

        ApplicationViews.Signing signing = null;
        SigningRecord r = records.findFirstByApplicationIdOrderByCreatedAtDesc(a.getId()).orElse(null);
        OffsetDateTime lockedUntil = records.findByApplicationIdAndLockedUntilAfter(a.getId(), now).stream()
                .map(SigningRecord::getLockedUntil).max(Comparator.naturalOrder()).orElse(null);
        if (r != null && r.getSignedAt() == null) {
            boolean stillValid = c != null && r.getSummaryHash().equals(summaryHash(a, q, c));
            signing = new ApplicationViews.Signing(clients.find(a.getClientId()).map(ClientDirectory.Person::maskedPhone).orElse(null),
                    stillValid ? r.getCreatedAt() : null, stillValid ? r.getExpiresAt() : null,
                    Math.max(0, MAX_TRIES - r.getAttempts()), lockedUntil, r.getCreatedAt().plus(RESEND_AFTER));
        } else if (lockedUntil != null || ApplicationStates.CONFIRMED.equals(a.getStatus())) {
            signing = new ApplicationViews.Signing(clients.find(a.getClientId()).map(ClientDirectory.Person::maskedPhone).orElse(null),
                    null, null, MAX_TRIES, lockedUntil, null);
        }

        PolicyRef policy = null;
        if (c != null) {
            policy = policies.findByConfirmationId(c.getId())
                    .map(x -> new PolicyRef(x.getId(), x.getNumber(), x.getStatus(), chosen == null ? 0 : chosen.instalmentUgx()))
                    .orElse(null);
        }
        LocalDate today = LocalDate.now(KAMPALA);
        LocalDate start = q == null ? null : q.getCoverStart().isBefore(today) ? today : q.getCoverStart();
        return new Summary(a.getId(), a.getNumber(), p.title(), p.category(), a.getStatus(), a.getContentVersionId(), quote,
                c == null ? null : c.getFrequency(), chosen == null ? null : chosen.instalmentUgx(), start,
                start == null ? null : start.plusYears(1).minusDays(1), p.beneficiaries(), parts.beneficiaries(a.getId()),
                c == null ? null : c.getConfirmedAt(), q != null && expired(q), signing, policy, parts.renewal(a));
    }
}
