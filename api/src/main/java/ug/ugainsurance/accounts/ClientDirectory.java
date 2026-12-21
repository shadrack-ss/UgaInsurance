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

    /** One line of a staff search: enough to pick the right person, with the phone still masked. */
    public record Found(UUID id, String name, String maskedPhone, String status) {
    }

    /** Everything staff may see once they have given a reason: the full phone, the ID still masked. */
    public record Detail(UUID id, String name, String phone, String language, String maskedNationalId, boolean hasNationalId,
                         String status, java.time.OffsetDateTime registeredAt) {
    }

    /** Most people a search returns; a longer list means the search was too loose. */
    static final int SEARCH_LIMIT = 25;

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

    /** Finds registered clients by part of a name or of a phone number, as the staff search needs. */
    @Transactional(readOnly = true)
    public java.util.List<Found> search(String text) {
        String q = text == null ? "" : text.trim().toLowerCase();
        String digits = q.replaceAll("\\D", "");
        String phone = digits.length() >= 3 ? "%" + digits + "%" : "no-phone-match";
        return clients.search(InsurerContext.require(), "%" + q + "%", phone, org.springframework.data.domain.PageRequest.of(0, SEARCH_LIMIT))
                .stream().map(c -> new Found(c.getId(), (nz(c.getFirstName()) + " " + nz(c.getSurname())).trim(),
                        Phones.masked(c.getPhone()), c.getStatus())).toList();
    }

    @Transactional(readOnly = true)
    public Optional<Detail> detail(UUID clientId) {
        return clients.findById(clientId).filter(c -> c.getInsurerId().equals(InsurerContext.require())).map(c -> new Detail(c.getId(),
                (nz(c.getFirstName()) + " " + nz(c.getSurname())).trim(), c.getPhone(), c.getLanguage(),
                c.getNationalIdEnc() == null ? null : mask(cipher.decrypt(c.getNationalIdEnc())), c.getNationalIdEnc() != null,
                c.getStatus(), c.getCreatedAt()));
    }

    /** The whole National ID number. Callers must have asked for a reason first and written the log (FR-S-12). */
    @Transactional(readOnly = true)
    public Optional<String> fullNationalId(UUID clientId) {
        return clients.findById(clientId).filter(c -> c.getInsurerId().equals(InsurerContext.require()))
                .filter(c -> c.getNationalIdEnc() != null).map(c -> cipher.decrypt(c.getNationalIdEnc()));
    }

    /** A correction the compliance officer makes after checking who is asking (FR-S-13): names and language only. */
    @Transactional
    public Person correct(UUID clientId, String firstName, String middleName, String surname, String language) {
        Client c = clients.findById(clientId).filter(x -> x.getInsurerId().equals(InsurerContext.require()))
                .orElseThrow(() -> ApiException.notFound("client_not_found", "No such client"));
        if (firstName != null && !firstName.isBlank()) {
            c.setFirstName(firstName.trim());
        }
        if (middleName != null) {
            c.setMiddleName(middleName.isBlank() ? null : middleName.trim());
        }
        if (surname != null && !surname.isBlank()) {
            c.setSurname(surname.trim());
        }
        if (language != null && !language.isBlank()) {
            if (!java.util.Set.of("en", "lg", "nyn", "sw").contains(language)) {
                throw ApiException.badRequest("invalid_language", "Choose en, lg, nyn or sw", "language");
            }
            c.setLanguage(language);
        }
        return person(clients.save(c));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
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
