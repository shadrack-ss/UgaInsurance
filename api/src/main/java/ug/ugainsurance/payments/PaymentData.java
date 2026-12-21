package ug.ugainsurance.payments;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/** Payments in a client's copy (FR-A-05, FR-S-13), and the statement that they are kept in a deletion: they are accounting records. */
@Component
class PaymentData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;

    PaymentData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String section() {
        return "Your payments";
    }

    @Override
    public Object collect(UUID clientId) {
        return jdbc.queryForList("select amount_ugx, provider, payer_phone, status, receipt_no, initiated_at, paid_at "
                + "from payments where client_id = ? order by initiated_at", clientId);
    }

    @Override
    public boolean mustKeepRecords(UUID clientId) {
        return jdbc.queryForObject("select count(*) from payments where client_id = ?", Integer.class, clientId) > 0;
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        return new Outcome(List.of(), mustKeepRecords(clientId)
                ? List.of("Your payments and receipts: the insurer's accounts must show them.") : List.of());
    }
}
