package ug.ugainsurance.accounts;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.crypto.FieldCipher;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;

/**
 * The client's own details in a copy of their data, and the closing of the account in a deletion (FR-A-05).
 *
 * <p>The copy includes the whole National ID number: it goes to the person it belongs to. Deleting closes the
 * account only when no policy, claim or payment needs keeping, because those records point at the person. In
 * that case the name, phone and ID are replaced, not removed, so the rows that must stay still have something
 * to point at. The phone is replaced by a number made from the client's own ID, as the column is unique and
 * must look like a phone.
 */
@Component
class AccountData implements ClientDataSource, ClientDataEraser {

    private final JdbcTemplate jdbc;
    private final FieldCipher cipher;

    AccountData(JdbcTemplate jdbc, FieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String section() {
        return "About you";
    }

    @Override
    public Object collect(UUID clientId) {
        Map<String, Object> out = new LinkedHashMap<>();
        jdbc.query("select first_name, middle_name, surname, phone, language, status, national_id_enc, created_at from clients where id = ?",
                rs -> {
                    out.put("firstName", rs.getString("first_name"));
                    out.put("middleName", rs.getString("middle_name"));
                    out.put("surname", rs.getString("surname"));
                    out.put("phone", rs.getString("phone"));
                    out.put("language", rs.getString("language"));
                    out.put("status", rs.getString("status"));
                    byte[] nin = rs.getBytes("national_id_enc");
                    out.put("nationalId", nin == null ? null : cipher.decrypt(nin));
                    out.put("registeredAt", rs.getObject("created_at", java.time.OffsetDateTime.class).toString());
                }, clientId);
        List<Map<String, Object>> devices = jdbc.queryForList(
                "select platform, first_seen_at, last_seen_at from client_devices where client_id = ? order by first_seen_at", clientId);
        out.put("phonesYouSignedInOn", devices);
        return out;
    }

    @Override
    public Outcome erase(UUID clientId, boolean closeAccount) {
        if (!closeAccount) {
            return new Outcome(List.of(), List.of("Your name, phone number and National ID, because your policy, claim and payment records "
                    + "name you and the insurer must keep them."));
        }
        jdbc.update("delete from refresh_tokens where client_id = ?", clientId);
        jdbc.update("delete from client_devices where client_id = ?", clientId);
        String stand = "+2560" + String.format("%08d", Math.abs(clientId.hashCode()) % 100_000_000);
        jdbc.update("update clients set first_name = 'Deleted', middle_name = null, surname = 'client', national_id_enc = null, "
                + "pin_hash = 'erased', phone = ?, status = 'closed', updated_at = now() where id = ?", stand, clientId);
        return new Outcome(List.of("Your name, phone number, National ID and the phones you signed in on. Your account is closed."), List.of());
    }
}
