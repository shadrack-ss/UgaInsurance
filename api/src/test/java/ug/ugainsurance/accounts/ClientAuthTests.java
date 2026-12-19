package ug.ugainsurance.accounts;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.configuration.InsurerDirectory;
import ug.ugainsurance.notifications.sms.MockSmsGateway;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Client sign-up, log-in, new-device check, PIN reset and sessions through real HTTP requests
 * (SDD 5.2.1). SMS goes to the mock gateway, whose outbox gives the code. Uses the local database.
 */
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@SpringBootTest(properties = "ugainsurance.sms.egosms.username=")
class ClientAuthTests {

    @Autowired
    WebApplicationContext context;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockSmsGateway outbox;

    @Autowired
    InsurerDirectory insurers;

    @Autowired
    MockMvc mvc;
    final List<String> phones = new ArrayList<>();
    /** Each test asks for codes from its own address, so the per-address limit does not leak between tests. */
    final String ip = "10.9." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256);

    @AfterEach
    void cleanUp() {
        for (String phone : phones) {
            String e164 = "+256" + phone.substring(1);
            jdbc.update("delete from consent where client_id in (select id from clients where phone = ?)", e164);
            jdbc.update("delete from refresh_tokens where client_id in (select id from clients where phone = ?)", e164);
            jdbc.update("delete from client_devices where client_id in (select id from clients where phone = ?)", e164);
            jdbc.update("delete from clients where phone = ?", e164);
            jdbc.update("delete from otp_codes where phone = ?", e164);
        }
        jdbc.update("delete from otp_codes where requested_ip = ?", ip);
    }

    // ---- sign-up ----

    @Test
    void signUpThenReadMyProfile() throws Exception {
        String phone = newPhone();
        JsonNode session = register(phone, "2580", "device-a");
        assertThat(session.get("client").get("phone").asString()).endsWith("••• " + phone.substring(7));
        assertThat(session.get("expiresIn").asInt()).isEqualTo(900);

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + session.get("accessToken").asString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Amina"))
                .andExpect(jsonPath("$.middleName").doesNotExist())
                .andExpect(jsonPath("$.surname").value("Nakato"))
                .andExpect(jsonPath("$.privacy.needsReconsent").value(false))
                .andExpect(jsonPath("$.privacy.health").value(true))
                .andExpect(jsonPath("$.privacy.analytics").value(false));

        String e164 = "+256" + phone.substring(1);
        String pinHash = jdbc.queryForObject("select pin_hash from clients where phone = ?", String.class, e164);
        assertThat(pinHash).startsWith("$argon2id$").doesNotContain("2580");
        Integer consents = jdbc.queryForObject("select count(*) from consent c join clients k on k.id = c.client_id "
                + "where k.phone = ? and c.notice_version = '1.0'", Integer.class, e164);
        assertThat(consents).isEqualTo(4);
    }

    @Test
    void anAlreadyRegisteredNumberIsSentToLogIn() throws Exception {
        String phone = newPhone();
        register(phone, "2580", "device-a");
        sendCode(phone, "register").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("phone_registered"));
    }

    @Test
    void weakPinsAndAMissingAgreementAreRefused() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register").andExpect(status().isAccepted());
        String ticket = ticket(phone, "register", lastCode(phone));
        postJson("/v1/auth/register", registration(ticket, "1234", true))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("weak_pin"));
        postJson("/v1/auth/register", registration(ticket, "12a4", true))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_pin"));
        postJson("/v1/auth/register", registration(ticket, "2580", false))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("consent_required"));
        postJson("/v1/auth/register", registration(ticket, "2580", true)).andExpect(status().isCreated());
    }

    // ---- SMS codes ----

    @Test
    void wrongCodesAreCountedAndTheFifthEndsTheCode() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register").andExpect(status().isAccepted());
        String code = lastCode(phone);
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int left = 4; left >= 1; left--) {
            verify(phone, "register", wrong).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("wrong_code"))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(left + (left == 1 ? " try" : " tries"))));
        }
        verify(phone, "register", wrong).andExpect(jsonPath("$.code").value("code_expired"));
        verify(phone, "register", code).andExpect(jsonPath("$.code").value("code_expired"));
        String stored = jdbc.queryForObject("select code_hash from otp_codes where phone = ?", String.class, "+256" + phone.substring(1));
        assertThat(stored).doesNotContain(code).hasSize(64);
    }

    @Test
    void resendsWaitAMinuteAndStopAfterFourAnHour() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register").andExpect(status().isAccepted());
        sendCode(phone, "register").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("resend_too_soon"));
        for (int i = 0; i < 3; i++) {
            ageCodes(phone);
            sendCode(phone, "register").andExpect(status().isAccepted());
        }
        ageCodes(phone);
        sendCode(phone, "register").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("too_many_codes"));
    }

    @Test
    void aTicketWorksOnlyOnce() throws Exception {
        String phone = newPhone();
        register(phone, "2580", "device-a");
        ageCodes(phone);
        sendCode(phone, "reset_pin").andExpect(status().isAccepted());
        String ticket = ticket(phone, "reset_pin", lastCode(phone));
        postJson("/v1/auth/pin/reset", Map.of("ticket", ticket, "pin", "3691", "deviceId", "device-a")).andExpect(status().isOk());
        postJson("/v1/auth/pin/reset", Map.of("ticket", ticket, "pin", "4702", "deviceId", "device-a"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("ticket_invalid"));
    }

    @Test
    void aFailedStepLeavesTheTicketUsable() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register").andExpect(status().isAccepted());
        String ticket = ticket(phone, "register", lastCode(phone));
        postJson("/v1/auth/register", registration(ticket, "1111", true)).andExpect(jsonPath("$.code").value("weak_pin"));
        postJson("/v1/auth/register", registration(ticket, "2580", true)).andExpect(status().isCreated());
        postJson("/v1/auth/register", registration(ticket, "2580", true)).andExpect(status().isUnauthorized());
    }

    @Test
    void oneAddressCannotAskForCodesForManyNumbers() throws Exception {
        for (int i = 0; i < SmsCodes.MAX_PER_IP_PER_HOUR; i++) {
            sendCode(newPhone(), "register").andExpect(status().isAccepted());
        }
        sendCode(newPhone(), "register").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("too_many_codes"));
        sendCodeFrom("10.8.0.1", newPhone(), "register").andExpect(status().isAccepted());
        jdbc.update("delete from otp_codes where requested_ip = '10.8.0.1'");
    }

    @Test
    void anUnknownLanguageIsRefused() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register").andExpect(status().isAccepted());
        Map<String, Object> body = registration(ticket(phone, "register", lastCode(phone)), "2580", true);
        body.put("language", "fr");
        postJson("/v1/auth/register", body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("language"));
    }

    @Test
    void aBadNumberIsRefused() throws Exception {
        postJson("/v1/auth/otp", Map.of("phone", "12345", "purpose", "register"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("phone"));
    }

    // ---- log-in ----

    @Test
    void aNewPhoneNeedsTheSmsCodeAndThePin() throws Exception {
        String phone = newPhone();
        register(phone, "2580", "device-a");
        logIn(phone, "2580", "device-a", null).andExpect(status().isOk());

        logIn(phone, "2580", "device-b", null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("new_device"));
        ageCodes(phone);
        sendCode(phone, "new_device").andExpect(status().isAccepted());
        String ticket = ticket(phone, "new_device", lastCode(phone));
        logIn(phone, "1111", "device-b", ticket).andExpect(jsonPath("$.code").value("wrong_pin"));
        logIn(phone, "2580", "device-b", ticket).andExpect(status().isOk());
        logIn(phone, "2580", "device-b", null).andExpect(status().isOk()); // trusted from now on
    }

    @Test
    void fiveWrongPinsLockLogInFor30Minutes() throws Exception {
        String phone = newPhone();
        register(phone, "2580", "device-a");
        for (int i = 0; i < 4; i++) {
            logIn(phone, "1111", "device-a", null).andExpect(jsonPath("$.code").value("wrong_pin"));
        }
        logIn(phone, "1111", "device-a", null).andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("pin_locked"));
        logIn(phone, "2580", "device-a", null).andExpect(status().isLocked());
    }

    // ---- sessions ----

    @Test
    void refreshTokensRotateAndACopiedOneEndsEverySession() throws Exception {
        String phone = newPhone();
        JsonNode first = register(phone, "2580", "device-a");
        JsonNode second = body(postJson("/v1/auth/refresh",
                Map.of("refreshToken", first.get("refreshToken").asString(), "deviceId", "device-a")).andExpect(status().isOk()));
        assertThat(second.get("refreshToken").asString()).isNotEqualTo(first.get("refreshToken").asString());

        postJson("/v1/auth/refresh", Map.of("refreshToken", first.get("refreshToken").asString(), "deviceId", "device-a"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("session_ended"));
        postJson("/v1/auth/refresh", Map.of("refreshToken", second.get("refreshToken").asString(), "deviceId", "device-a"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logOutEndsTheSession() throws Exception {
        String phone = newPhone();
        JsonNode session = register(phone, "2580", "device-a");
        postJson("/v1/auth/logout", Map.of("refreshToken", session.get("refreshToken").asString())).andExpect(status().isNoContent());
        postJson("/v1/auth/refresh", Map.of("refreshToken", session.get("refreshToken").asString(), "deviceId", "device-a"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aForgottenPinIsResetWithAnSmsCodeAndOtherSessionsEnd() throws Exception {
        String phone = newPhone();
        JsonNode old = register(phone, "2580", "device-a");
        ageCodes(phone);
        sendCode(phone, "reset_pin").andExpect(status().isAccepted());
        String ticket = ticket(phone, "reset_pin", lastCode(phone));
        postJson("/v1/auth/pin/reset", Map.of("ticket", ticket, "pin", "3691", "deviceId", "device-c"))
                .andExpect(status().isOk());

        postJson("/v1/auth/refresh", Map.of("refreshToken", old.get("refreshToken").asString(), "deviceId", "device-a"))
                .andExpect(status().isUnauthorized());
        logIn(phone, "2580", "device-c", null).andExpect(jsonPath("$.code").value("wrong_pin"));
        logIn(phone, "3691", "device-c", null).andExpect(status().isOk());
    }

    @Test
    void aTicketIsNotAnAccessToken() throws Exception {
        String phone = newPhone();
        sendCode(phone, "register");
        String ticket = ticket(phone, "register", lastCode(phone));
        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + ticket)).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("sign_in_required"));
    }

    @Test
    void aChangedNoticeAsksForConsentAgain() throws Exception {
        String phone = newPhone();
        String token = register(phone, "2580", "device-a").get("accessToken").asString();
        jdbc.update("update insurers set settings = settings || '{\"privacyNoticeVersion\": \"2.0\", "
                + "\"privacyNoticeChanges\": \"We now share claim photos with loss adjusters.\"}' where code = 'demo'");
        insurers.evict("demo");
        try {
            mvc.perform(get("/v1/me").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.privacy.needsReconsent").value(true))
                    .andExpect(jsonPath("$.privacy.changes").value("We now share claim photos with loss adjusters."));
            mvc.perform(post("/v1/me/consents").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("noticeVersion", "1.0", "agreed", true))))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("notice_changed"));
            mvc.perform(post("/v1/me/consents").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("noticeVersion", "2.0", "agreed", true, "analytics", true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.needsReconsent").value(false))
                    .andExpect(jsonPath("$.analytics").value(true));
        } finally {
            jdbc.update("update insurers set settings = (settings - 'privacyNoticeChanges') || '{\"privacyNoticeVersion\": \"1.0\"}' where code = 'demo'");
            insurers.evict("demo");
        }
    }

    // ---- helpers ----

    private String newPhone() {
        String phone = "07" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        phones.add(phone);
        return phone;
    }

    private JsonNode register(String phone, String pin, String deviceId) throws Exception {
        sendCode(phone, "register").andExpect(status().isAccepted());
        String ticket = ticket(phone, "register", lastCode(phone));
        Map<String, Object> body = registration(ticket, pin, true);
        body.put("deviceId", deviceId);
        return body(postJson("/v1/auth/register", body).andExpect(status().isCreated()));
    }

    private Map<String, Object> registration(String ticket, String pin, boolean agreed) {
        Map<String, Object> consent = Map.of("noticeVersion", "1.0", "agreed", agreed, "health", true, "analytics", false, "marketing", false);
        Map<String, Object> body = new java.util.HashMap<>(Map.of("ticket", ticket, "firstName", " Amina ", "surname", "Nakato",
                "language", "en", "pin", pin, "deviceId", "device-a", "platform", "android", "consent", consent));
        return body;
    }

    private ResultActions sendCode(String phone, String purpose) throws Exception {
        return sendCodeFrom(ip, phone, purpose);
    }

    private ResultActions sendCodeFrom(String address, String phone, String purpose) throws Exception {
        return mvc.perform(post("/v1/auth/otp").contentType(MediaType.APPLICATION_JSON)
                .with(r -> { r.setRemoteAddr(address); return r; })
                .content(json.writeValueAsString(Map.of("phone", phone, "purpose", purpose))));
    }

    private ResultActions verify(String phone, String purpose, String code) throws Exception {
        return postJson("/v1/auth/otp/verify", Map.of("phone", phone, "purpose", purpose, "code", code));
    }

    private String ticket(String phone, String purpose, String code) throws Exception {
        return body(verify(phone, purpose, code).andExpect(status().isOk())).get("ticket").asString();
    }

    private ResultActions logIn(String phone, String pin, String deviceId, String ticket) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("phone", phone, "pin", pin, "deviceId", deviceId));
        if (ticket != null) {
            body.put("ticket", ticket);
        }
        return postJson("/v1/auth/pin", body);
    }

    private String lastCode(String phone) {
        String msisdn = "256" + phone.substring(1);
        String message = outbox.outbox().stream().filter(s -> s.msisdn().equals(msisdn)).findFirst().orElseThrow().message();
        Matcher m = Pattern.compile("(\\d{6})").matcher(message);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    /** Moves this number's codes two minutes into the past, past the one-minute resend wait. */
    private void ageCodes(String phone) {
        jdbc.update("update otp_codes set created_at = created_at - interval '2 minutes' where phone = ?", "+256" + phone.substring(1));
    }

    private ResultActions postJson(String path, Object body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
