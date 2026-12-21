package ug.ugainsurance.complaints;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/** The client's complaints and our answers in their copy (FR-A-05); a deletion keeps them, as proof of how the complaint was handled. */
@Component
class ComplaintData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;

    ComplaintData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String section() {
        return "Your complaints";
    }

    @Override
    public Object collect(UUID clientId) {
        return jdbc.queryForList("select body, status, reply_by, response, created_at, responded_at from complaint where client_id = ? order by created_at", clientId);
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        boolean any = jdbc.queryForObject("select count(*) from complaint where client_id = ?", Integer.class, clientId) > 0;
        return new Outcome(List.of(), any ? List.of("Your complaints and our answers: the regulator can ask to see how a complaint was handled.") : List.of());
    }
}
