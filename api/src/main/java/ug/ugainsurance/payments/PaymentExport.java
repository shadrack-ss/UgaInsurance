package ug.ugainsurance.payments;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.export.CoreExportSource;
import ug.ugainsurance.shared.tenant.InsurerContext;

/** New and changed payments for the core system (EIR-05): amount, provider, outcome and receipt, so the ledger can be matched. */
@Component
class PaymentExport implements CoreExportSource {

    private final JdbcTemplate jdbc;

    PaymentExport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String kind() {
        return "payments";
    }

    @Override
    public List<String> header() {
        return List.of("receipt_no", "policy_number", "client_id", "amount_ugx", "provider", "provider_reference", "status",
                "failure_reason", "initiated_at", "paid_at", "updated_at");
    }

    @Override
    public List<List<String>> rows(OffsetDateTime since) {
        List<List<String>> out = new ArrayList<>();
        for (Map<String, Object> p : jdbc.queryForList("select p.receipt_no, po.number, p.client_id, p.amount_ugx, p.provider, "
                + "p.provider_reference, p.status, p.failure_reason, p.initiated_at, p.paid_at, coalesce(p.updated_at, p.created_at) as changed "
                + "from payments p join policies po on po.id = p.policy_id where p.insurer_id = ? and coalesce(p.updated_at, p.created_at) >= ? "
                + "order by changed", InsurerContext.require(), since)) {
            out.add(List.of(s(p.get("receipt_no")), s(p.get("number")), s(p.get("client_id")), s(p.get("amount_ugx")), s(p.get("provider")),
                    s(p.get("provider_reference")), s(p.get("status")), s(p.get("failure_reason")), s(p.get("initiated_at")),
                    s(p.get("paid_at")), s(p.get("changed"))));
        }
        return out;
    }

    private static String s(Object o) {
        return o == null ? "" : o.toString();
    }
}
