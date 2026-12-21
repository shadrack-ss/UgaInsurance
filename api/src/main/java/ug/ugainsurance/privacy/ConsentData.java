package ug.ugainsurance.privacy;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/**
 * What the client agreed to, in their copy; and in a deletion, marketing and analytics are switched off while
 * the record of what they agreed to earlier is kept, because it is how the insurer shows it had permission (FR-A-04).
 */
@Component
class ConsentData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;

    ConsentData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String section() {
        return "What you agreed to";
    }

    @Override
    public Object collect(UUID clientId) {
        return jdbc.queryForList("select purpose, granted, notice_version, recorded_at from consent where client_id = ? order by recorded_at", clientId);
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        int n = jdbc.update("insert into consent (insurer_id, client_id, purpose, granted, notice_version) "
                + "select insurer_id, client_id, purpose, false, notice_version from (select distinct on (purpose) * from consent "
                + "where client_id = ? and purpose in ('analytics', 'marketing') order by purpose, recorded_at desc) latest where granted", clientId);
        return new Outcome(n == 0 ? List.of() : List.of("Your permission for analytics and marketing is withdrawn."),
                List.of("The record of what you agreed to earlier, so the insurer can show it had your permission."));
    }
}
