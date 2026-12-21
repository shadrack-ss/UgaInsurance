package ug.ugainsurance.notifications;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/** The messages we sent a client, in their copy; and removing them in a deletion, since nothing needs them kept (FR-A-05). */
@Component
class NotificationData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;

    NotificationData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String section() {
        return "Messages we sent you";
    }

    @Override
    public Object collect(UUID clientId) {
        return jdbc.queryForList("select channel, body, status, created_at from notifications where client_id = ? order by created_at", clientId);
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        int n = jdbc.update("delete from notifications where client_id = ?", clientId);
        return new Outcome(n == 0 ? List.of() : List.of("The " + n + " messages we sent you."), List.of());
    }
}
