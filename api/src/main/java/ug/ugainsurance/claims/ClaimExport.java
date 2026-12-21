package ug.ugainsurance.claims;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.export.CoreExportSource;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * New and changed claims for the core system (EIR-05): number, state, amounts and dates. The description and anything
 * a client wrote are left out on purpose: a claim can be about an illness, and an export is a file that travels.
 */
@Component
class ClaimExport implements CoreExportSource {

    private final JdbcTemplate jdbc;

    ClaimExport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String kind() {
        return "claims";
    }

    @Override
    public List<String> header() {
        return List.of("claim_number", "policy_number", "client_id", "type", "status", "incident_at", "reported_at", "amount_claimed_ugx",
                "amount_approved_ugx", "excess_applied_ugx", "decided_at", "paid_at", "closed_at", "updated_at");
    }

    @Override
    public List<List<String>> rows(OffsetDateTime since) {
        List<List<String>> out = new ArrayList<>();
        for (Map<String, Object> c : jdbc.queryForList("select c.claim_no, po.number, c.client_id, c.type, c.status, c.incident_at, c.reported_at, "
                + "c.amount_claimed_ugx, c.amount_approved_ugx, c.excess_applied_ugx, c.decided_at, c.paid_at, c.closed_at, "
                + "coalesce(c.updated_at, c.created_at) as changed from claims c join policies po on po.id = c.policy_id "
                + "where c.insurer_id = ? and coalesce(c.updated_at, c.created_at) >= ? order by changed", InsurerContext.require(), since)) {
            out.add(List.of(s(c.get("claim_no")), s(c.get("number")), s(c.get("client_id")), s(c.get("type")), s(c.get("status")),
                    s(c.get("incident_at")), s(c.get("reported_at")), s(c.get("amount_claimed_ugx")), s(c.get("amount_approved_ugx")),
                    s(c.get("excess_applied_ugx")), s(c.get("decided_at")), s(c.get("paid_at")), s(c.get("closed_at")), s(c.get("changed"))));
        }
        return out;
    }

    private static String s(Object o) {
        return o == null ? "" : o.toString();
    }
}
