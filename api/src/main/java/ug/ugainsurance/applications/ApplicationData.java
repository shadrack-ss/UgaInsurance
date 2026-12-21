package ug.ugainsurance.applications;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.crypto.FieldCipher;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Applications, policies and beneficiaries in a client's copy (FR-A-05, FR-S-13), health answers included, and
 * the statement that they are kept in a deletion. A policy is a contract and the insurer must keep the record
 * of it, so a client with an application that went further than a draft has records to keep.
 */
@Component
class ApplicationData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;
    private final FieldCipher cipher;
    private final ObjectMapper json;

    ApplicationData(JdbcTemplate jdbc, FieldCipher cipher, ObjectMapper json) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.json = json;
    }

    @Override
    public String section() {
        return "Your applications and policies";
    }

    @Override
    public Object collect(UUID clientId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> a : jdbc.queryForList("select id, status, answers, health_answers_enc, submitted_at, created_at "
                + "from applications where client_id = ? order by created_at", clientId)) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("status", a.get("status"));
            one.put("startedAt", String.valueOf(a.get("created_at")));
            one.put("submittedAt", a.get("submitted_at") == null ? null : String.valueOf(a.get("submitted_at")));
            one.put("answers", a.get("answers"));
            byte[] health = (byte[]) a.get("health_answers_enc");
            one.put("healthAnswers", health == null ? null : json.readValue(cipher.decrypt(health), new TypeReference<Map<String, Object>>() { }));
            one.put("beneficiaries", jdbc.queryForList("select first_name, middle_name, surname, relationship, phone, share_percent "
                    + "from beneficiaries where application_id = ?", a.get("id")));
            out.add(one);
        }
        List<Map<String, Object>> policies = jdbc.queryForList("select number, status, start_date, end_date, frequency, activated_at, "
                + "cancelled_at, cancel_reason from policies where client_id = ? order by created_at", clientId);
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("applications", out);
        all.put("policies", policies);
        return all;
    }

    @Override
    public boolean mustKeepRecords(UUID clientId) {
        return jdbc.queryForObject("select count(*) from policies where client_id = ?", Integer.class, clientId) > 0
                || jdbc.queryForObject("select count(*) from applications where client_id = ? and status <> 'draft'", Integer.class, clientId) > 0;
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        List<String> deleted = new ArrayList<>();
        int drafts = jdbc.update("delete from applications where client_id = ? and status = 'draft' "
                + "and id not in (select application_id from quotes)", clientId);
        if (drafts > 0) {
            deleted.add("Applications you started and never sent (" + drafts + ").");
        }
        List<String> kept = mustKeepRecords(clientId)
                ? List.of("Your applications, policies and beneficiaries: they are the contract, and the insurer must keep the record of it.")
                : List.of();
        return new Outcome(deleted, kept);
    }
}
