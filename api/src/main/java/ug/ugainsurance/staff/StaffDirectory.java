package ug.ugainsurance.staff;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Staff names and roles for other modules' screens ("Submitted by Brian Ouma, content editor"). */
@Service
public class StaffDirectory {

    public record Person(UUID id, String name, String role) {
    }

    private final StaffUserRepository staff;

    public StaffDirectory(StaffUserRepository staff) {
        this.staff = staff;
    }

    @Transactional(readOnly = true)
    public Optional<Person> find(UUID id) {
        return id == null ? Optional.empty() : staff.findById(id).map(StaffDirectory::person);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Person> findAll(Collection<UUID> ids) {
        return staff.findAllById(ids).stream().map(StaffDirectory::person).collect(Collectors.toMap(Person::id, Function.identity()));
    }

    /** What this person may approve on their own, in UGX (claim payouts above it need a manager, FR-C-11). */
    @Transactional(readOnly = true)
    public long approvalLimit(UUID id) {
        return staff.findById(id).map(ug.ugainsurance.staff.domain.StaffUser::getApprovalLimitUgx).orElse(0L);
    }

    /** People in a role who still have access, for assigning work. */
    @Transactional(readOnly = true)
    public java.util.List<Person> active(UUID insurerId, String role) {
        return staff.findByInsurerIdAndRoleAndRemovedAtIsNull(insurerId, role).stream().map(StaffDirectory::person).toList();
    }

    private static Person person(ug.ugainsurance.staff.domain.StaffUser s) {
        String name = s.getMiddleName() == null ? s.getFirstName() + " " + s.getSurname()
                : s.getFirstName() + " " + s.getMiddleName() + " " + s.getSurname();
        return new Person(s.getId(), name, s.getRole());
    }
}
