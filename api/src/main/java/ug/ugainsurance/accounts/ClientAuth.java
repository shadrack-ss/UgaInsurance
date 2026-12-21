package ug.ugainsurance.accounts;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.domain.Client;
import ug.ugainsurance.accounts.domain.ClientDevice;
import ug.ugainsurance.accounts.domain.RefreshToken;
import ug.ugainsurance.accounts.infrastructure.ClientDeviceRepository;
import ug.ugainsurance.accounts.infrastructure.ClientRepository;
import ug.ugainsurance.accounts.infrastructure.RefreshTokenRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.privacy.Consents;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

/**
 * Client sign-up, PIN log-in, new-device check, PIN reset and sessions (SRS FR-A-01, 03, 04, 08;
 * SDD 5.2.1). Access tokens last 15 minutes; refresh tokens 30 days, replaced on every use. A
 * refresh token used twice means it was copied, so every session of that client is ended.
 */
@Service
public class ClientAuth {

    /**
     * Refresh tokens last 30 days and are replaced each time they are used (SDD 5.2.1 iii): a phone used every
     * week never asks for the PIN again, one left untouched for a month does.
     */
    static final Duration REFRESH_LIFETIME = Duration.ofDays(30);
    /**
     * Five wrong PINs lock log-in. A 4-digit PIN has only 10,000 values, so it is this limit, not the length
     * of the PIN, that stops guessing.
     */
    static final int MAX_PIN_TRIES = 5;
    /**
     * Five tries every 30 minutes is about 240 guesses a day against 10,000 possible PINs: slow enough to be
     * pointless, short enough that a client who forgot is not stuck. The SMS PIN reset works at once.
     */
    static final Duration PIN_LOCK = Duration.ofMinutes(30);

    public record Device(String deviceId, String platform) {
    }

    public record Names(String firstName, String middleName, String surname) {
    }

    public record Session(String accessToken, String tokenType, long expiresIn, String refreshToken, ClientSummary client) {
    }

    public record ClientSummary(String id, String firstName, String surname, String phone) {
    }

    private final ClientRepository clients;
    private final ClientDeviceRepository devices;
    private final RefreshTokenRepository refreshTokens;
    private final Secrets secrets;
    private final ClientTokens tokens;
    private final Consents consents;
    private final AuditLog audit;
    private final SmsCodes codes;
    private final SecureRandom random = new SecureRandom();

    /**
     * The four languages the app is written for: English, Luganda, Runyankole and Swahili (NFR-L-01).
     */
    static final java.util.Set<String> LANGUAGES = java.util.Set.of("en", "lg", "nyn", "sw");

    public ClientAuth(ClientRepository clients, ClientDeviceRepository devices, RefreshTokenRepository refreshTokens,
            Secrets secrets, ClientTokens tokens, Consents consents, AuditLog audit, SmsCodes codes) {
        this.codes = codes;
        this.clients = clients;
        this.devices = devices;
        this.refreshTokens = refreshTokens;
        this.secrets = secrets;
        this.tokens = tokens;
        this.consents = consents;
        this.audit = audit;
    }

    /** Last step of sign-up: names, PIN and consents together, after the SMS code (FR-A-01). */
    @Transactional
    public Session register(String ticket, Names names, String language, String pin, Consents.Choices choices, Device device) {
        UUID insurer = InsurerContext.require();
        ClientTokens.Ticket t = tokens.readTicket(ticket, "register", insurer);
        String phone = t.phone();
        if (language != null && !language.isBlank() && !LANGUAGES.contains(language)) {
            throw ApiException.badRequest("invalid_language", "Choose English, Luganda, Runyankole or Swahili", "language");
        }
        codes.useTicket(t);
        if (clients.findByInsurerIdAndPhone(insurer, phone).isPresent()) {
            throw ApiException.conflict("phone_registered", "This number already has an account. Log in instead.");
        }
        checkPin(pin);
        requireDevice(device);
        Client client = new Client();
        client.setInsurerId(insurer);
        client.setPhone(phone);
        client.setFirstName(name(names.firstName(), "firstName", true));
        client.setMiddleName(name(names.middleName(), "middleName", false));
        client.setSurname(name(names.surname(), "surname", true));
        client.setLanguage(language == null || language.isBlank() ? "en" : language);
        client.setPinHash(secrets.hashPin(pin));
        client.setStatus("active");
        clients.saveAndFlush(client);
        consents.record(client.getId(), choices);
        trust(client, device);
        audit.record(Actor.client(client.getId()), "client_registered", "clients", client.getId(), Map.of());
        return startSession(client, device);
    }

    /**
     * Log in with phone and PIN (FR-A-03). The PIN is checked first; a phone the account has not
     * seen also needs a new_device ticket from an SMS code (SDD 5.2.1 ii). Five wrong PINs lock
     * log-in for 30 minutes.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Session logIn(String rawPhone, String pin, Device device, String newDeviceTicket) {
        UUID insurer = InsurerContext.require();
        String phone = Phones.e164(rawPhone);
        requireDevice(device);
        Client client = clients.findByInsurerIdAndPhone(insurer, phone).filter(c -> "active".equals(c.getStatus()))
                .orElseThrow(() -> ApiException.notFound("no_account", "No account uses this number. Create one instead."));
        OffsetDateTime now = OffsetDateTime.now();
        if (client.getLockedUntil() != null && client.getLockedUntil().isAfter(now)) {
            throw locked(client.getLockedUntil());
        }
        if (!secrets.pinMatches(pin == null ? "" : pin, client.getPinHash())) {
            int tries = client.getPinFailedAttempts() + 1;
            if (tries >= MAX_PIN_TRIES) {
                client.setPinFailedAttempts(0);
                client.setLockedUntil(now.plus(PIN_LOCK));
                throw locked(client.getLockedUntil());
            }
            client.setPinFailedAttempts(tries);
            int left = MAX_PIN_TRIES - tries;
            throw ApiException.unprocessable("wrong_pin",
                    "That PIN is not right. " + left + (left == 1 ? " try" : " tries") + " left.", "pin");
        }
        client.setPinFailedAttempts(0);
        client.setLockedUntil(null);
        boolean known = devices.findByClientIdAndDeviceId(client.getId(), device.deviceId())
                .map(ClientDevice::getTrusted).orElse(false);
        if (!known) {
            if (newDeviceTicket == null || newDeviceTicket.isBlank()) {
                throw ApiException.forbidden("new_device", "This phone is new to your account. Confirm it with an SMS code.");
            }
            ClientTokens.Ticket t = tokens.readTicket(newDeviceTicket, "new_device", insurer);
            if (!t.phone().equals(phone)) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "ticket_invalid", "This step has expired. Ask for a new SMS code.", "ticket");
            }
            codes.useTicket(t);
            trust(client, device);
        }
        return startSession(client, device);
    }

    /** Forgotten PIN: SMS code, then a new PIN; every other session is ended. */
    @Transactional
    public Session resetPin(String ticket, String pin, Device device) {
        UUID insurer = InsurerContext.require();
        ClientTokens.Ticket t = tokens.readTicket(ticket, "reset_pin", insurer);
        String phone = t.phone();
        checkPin(pin);
        codes.useTicket(t);
        requireDevice(device);
        Client client = clients.findByInsurerIdAndPhone(insurer, phone).filter(c -> "active".equals(c.getStatus()))
                .orElseThrow(() -> ApiException.notFound("no_account", "No account uses this number. Create one instead."));
        client.setPinHash(secrets.hashPin(pin));
        client.setPinFailedAttempts(0);
        client.setLockedUntil(null);
        refreshTokens.revokeAllForClient(client.getId(), OffsetDateTime.now());
        trust(client, device);
        audit.record(Actor.client(client.getId()), "pin_reset", "clients", client.getId(), Map.of());
        return startSession(client, device);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session refresh(String refreshToken, String deviceId) {
        RefreshToken current = refreshTokens.findByTokenHash(Secrets.sha256(refreshToken == null ? "" : refreshToken))
                .orElseThrow(ClientAuth::sessionEnded);
        OffsetDateTime now = OffsetDateTime.now();
        Client client = current.getClient();
        if (current.getRevokedAt() != null || current.getReplacedBy() != null) {
            // Used twice: someone has a copy. End every session of this client.
            refreshTokens.revokeAllForClient(client.getId(), now);
            throw sessionEnded();
        }
        if (current.getExpiresAt().isBefore(now) || !current.getDeviceId().equals(deviceId)
                || !"active".equals(client.getStatus()) || !client.getInsurerId().equals(InsurerContext.require())) {
            throw sessionEnded();
        }
        Session next = startSession(client, new Device(deviceId, null));
        RefreshToken replacement = refreshTokens.findByTokenHash(Secrets.sha256(next.refreshToken())).orElseThrow();
        current.setReplacedBy(replacement);
        current.setRevokedAt(now);
        return next;
    }

    @Transactional
    public void logOut(String refreshToken) {
        refreshTokens.findByTokenHash(Secrets.sha256(refreshToken == null ? "" : refreshToken))
                .filter(t -> t.getRevokedAt() == null)
                .ifPresent(t -> t.setRevokedAt(OffsetDateTime.now()));
    }

    private Session startSession(Client client, Device device) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken row = new RefreshToken();
        row.setInsurerId(client.getInsurerId());
        row.setClient(client);
        row.setDeviceId(device.deviceId());
        row.setTokenHash(Secrets.sha256(refresh));
        row.setExpiresAt(OffsetDateTime.now().plus(REFRESH_LIFETIME));
        refreshTokens.saveAndFlush(row);
        devices.findByClientIdAndDeviceId(client.getId(), device.deviceId())
                .ifPresent(d -> d.setLastSeenAt(OffsetDateTime.now()));
        return new Session(tokens.accessToken(client.getId(), client.getInsurerId(), device.deviceId()), "Bearer",
                ClientTokens.ACCESS_LIFETIME.toSeconds(), refresh,
                new ClientSummary(client.getId().toString(), client.getFirstName(), client.getSurname(),
                        Phones.masked(client.getPhone())));
    }

    private void trust(Client client, Device device) {
        ClientDevice d = devices.findByClientIdAndDeviceId(client.getId(), device.deviceId()).orElseGet(() -> {
            ClientDevice n = new ClientDevice();
            n.setInsurerId(client.getInsurerId());
            n.setClient(client);
            n.setDeviceId(device.deviceId());
            return n;
        });
        d.setPlatform(device.platform() == null ? d.getPlatform() : device.platform());
        d.setTrusted(true);
        d.setLastSeenAt(OffsetDateTime.now());
        devices.save(d);
    }

    /** 4 digits (FR-A-08), and not one that anyone would guess first. */
    static void checkPin(String pin) {
        if (pin == null || !pin.matches("\\d{4}")) {
            throw ApiException.badRequest("invalid_pin", "Your PIN must be 4 digits", "pin");
        }
        boolean same = pin.chars().distinct().count() == 1;
        boolean up = "0123456789".contains(pin);
        boolean down = "9876543210".contains(pin);
        if (same || up || down) {
            throw ApiException.unprocessable("weak_pin", "Choose a PIN that is harder to guess than " + pin, "pin");
        }
    }

    private static String name(String value, String field, boolean required) {
        String v = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) {
            if (required) {
                throw ApiException.badRequest("name_required", "Enter your " + (field.equals("surname") ? "surname" : "first name"), field);
            }
            return null;
        }
        if (v.length() > 60) {
            throw ApiException.badRequest("name_too_long", "Use at most 60 characters", field);
        }
        return v;
    }

    private static void requireDevice(Device device) {
        if (device == null || device.deviceId() == null || device.deviceId().isBlank() || device.deviceId().length() > 100) {
            throw ApiException.badRequest("device_required", "The app must send its device ID", "deviceId");
        }
    }

    private static ApiException locked(OffsetDateTime until) {
        String at = until.atZoneSameInstant(ZoneId.of("Africa/Kampala")).format(DateTimeFormatter.ofPattern("HH:mm"));
        return new ApiException(HttpStatus.LOCKED, "pin_locked",
                "Too many wrong PINs. Try again after " + at + " or reset your PIN.");
    }

    private static ApiException sessionEnded() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "session_ended", "Log in again with your PIN");
    }
}
