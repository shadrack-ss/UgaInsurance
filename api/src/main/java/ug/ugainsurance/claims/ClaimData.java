package ug.ugainsurance.claims;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/** Claims and the messages about them in a client's copy (FR-A-05, FR-S-13), and the statement that they are kept in a deletion. */
@Component
class ClaimData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;

    ClaimData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String section() {
        return "Your claims";
    }

    @Override
    public Object collect(UUID clientId) {
        List<java.util.Map<String, Object>> claims = jdbc.queryForList("select id, claim_no, type, status, incident_at, description, "
                + "amount_claimed_ugx, amount_approved_ugx, excess_applied_ugx, decision_clause, decision_reason, reported_at, paid_at "
                + "from claims where client_id = ? order by reported_at", clientId);
        for (java.util.Map<String, Object> c : claims) {
            c.put("messages", jdbc.queryForList("select sender_type, body, sent_at from messages where claim_id = ? order by sent_at", c.get("id")));
            c.remove("id");
        }
        return claims;
    }

    @Override
    public boolean mustKeepRecords(UUID clientId) {
        return jdbc.queryForObject("select count(*) from claims where client_id = ?", Integer.class, clientId) > 0;
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        return new Outcome(List.of(), mustKeepRecords(clientId)
                ? List.of("Your claims, the documents and the messages about them: the insurer must keep claim records.") : List.of());
    }
}
