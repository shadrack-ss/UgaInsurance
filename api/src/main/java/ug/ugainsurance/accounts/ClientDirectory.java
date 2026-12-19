package ug.ugainsurance.accounts;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.domain.Client;
import ug.ugainsurance.accounts.infrastructure.ClientRepository;
import ug.ugainsurance.shared.crypto.FieldCipher;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * What other modules may know about a client: names, phone and language. The National ID
 * number is kept encrypted on the client (SDD 5.2.3 iii) and shown only masked.
 */
@Service
public class ClientDirectory {

    /** Uganda's National Identification Number: 14 letters and digits, starting CM or CF. */
    private static final Pattern NIN = Pattern.compile("^C[MF][A-Z0-9]{12}$");

    public record Person(UUID id, String firstName, String middleName, String surname, String phone,
                         String maskedPhone, String language, String maskedNationalId) {

        public String fullName() {
            return firstName + (middleName == null || middleName.isBlank() ? "" : " " + middleName) + " " + surname;
        }
    }

    private final ClientRepository clients;
    private final FieldCipher cipher;

    ClientDirectory(ClientRepository clients, FieldCipher cipher) {
        this.clients = clients;
        this.cipher = cipher;
    }

    @Transactional(readOnly = true)
    public Optional<Person> find(UUID clientId) {
        return clients.findById(clientId)
                .filter(c -> c.getInsurerId().equals(InsurerContext.require()))
                .map(this::person);
    }

    /** Checks and stores a National ID number encrypted; returns it masked. */
    @Transactional
    public String setNationalId(UUID clientId, String nin) {
        String n = nin == null ? "" : nin.replaceAll("\\s", "").toUpperCase();
        if (!NIN.matcher(n).matches()) {
            throw ApiException.badRequest("invalid_national_id", "A National ID number has 14 letters and digits, starting CM or CF", "nationalId");
        }
        Client c = clients.findById(clientId).filter(x -> x.getInsurerId().equals(InsurerContext.require()))
                .orElseThrow(() -> ApiException.notFound("client_not_found", "No such client"));
        c.setNationalIdEnc(cipher.encrypt(FieldCipher.Key.GENERAL, n));
        clients.save(c);
        return mask(n);
    }

    static String mask(String nin) {
        return nin.substring(0, 4) + "•••••••" + nin.substring(nin.length() - 3);
    }

    private Person person(Client c) {
        String nin = c.getNationalIdEnc() == null ? null : mask(cipher.decrypt(c.getNationalIdEnc()));
        return new Person(c.getId(), c.getFirstName(), c.getMiddleName(), c.getSurname(), c.getPhone(),
                Phones.masked(c.getPhone()), c.getLanguage(), nin);
    }
}
