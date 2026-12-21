package ug.ugainsurance.applications;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.shared.export.CoreExportSource;
import ug.ugainsurance.shared.tenant.InsurerContext;

/** New and changed policies for the core system (EIR-05): who holds what cover, from when to when, and its state. */
@Component
class PolicyExport implements CoreExportSource {

    private final JdbcTemplate jdbc;
    private final ClientDirectory clients;

    PolicyExport(JdbcTemplate jdbc, ClientDirectory clients) {
        this.jdbc = jdbc;
        this.clients = clients;
    }

    @Override
    public String kind() {
        return "policies";
    }

    @Override
    public List<String> header() {
        return List.of("policy_number", "client_id", "client_name", "client_phone", "product", "status", "start_date", "end_date",
                "frequency", "activated_at", "cancelled_at", "updated_at");
    }

    @Override
    public List<List<String>> rows(OffsetDateTime since) {
        List<List<String>> out = new ArrayList<>();
        for (Map<String, Object> p : jdbc.queryForList("select p.number, p.client_id, pr.name, p.status, p.start_date, p.end_date, "
                + "p.frequency, p.activated_at, p.cancelled_at, coalesce(p.updated_at, p.created_at) as changed "
                + "from policies p join products pr on pr.id = p.product_id where p.insurer_id = ? and coalesce(p.updated_at, p.created_at) >= ? "
                + "order by changed", InsurerContext.require(), since)) {
            UUID clientId = (UUID) p.get("client_id");
            ClientDirectory.Person c = clients.find(clientId).orElse(null);
            out.add(List.of(s(p.get("number")), clientId.toString(), c == null ? "" : c.fullName(), c == null ? "" : c.phone(),
                    s(p.get("name")), s(p.get("status")), s(p.get("start_date")), s(p.get("end_date")), s(p.get("frequency")),
                    s(p.get("activated_at")), s(p.get("cancelled_at")), s(p.get("changed"))));
        }
        return out;
    }

    private static String s(Object o) {
        return o == null ? "" : o.toString();
    }
}
