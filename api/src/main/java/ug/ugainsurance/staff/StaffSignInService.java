package ug.ugainsurance.staff;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.configuration.InsurerDirectory;
import ug.ugainsurance.configuration.InsurerDirectory.InsurerInfo;
import ug.ugainsurance.configuration.InsurerDirectory.StaffSignInSettings;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.ActorAuthentication;
import ug.ugainsurance.shared.security.StaffSignIn;
import ug.ugainsurance.staff.domain.StaffUser;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides whether a valid staff token may use the dashboard (SRS FR-S-19, SDD 5.2.1 iv):
 * <ol>
 *   <li>the token comes from an issuer an insurer configured;</li>
 *   <li>the email is verified and in that insurer's domain; for Google Workspace the hosted-domain
 *       claim ({@code hd}) must match too, and any {@code hd} claim that is present must match;</li>
 *   <li>where the insurer requires it, the token shows a second factor ({@code amr}, NFR-S-05);</li>
 *   <li>a staff_users row of that insurer has the provider's user ID ({@code sub}) and is not removed.</li>
 * </ol>
 * Anyone else gets a refusal code the dashboard shows as "No access yet".
 */
@Service
public class StaffSignInService implements StaffSignIn {

    /**
     * Why a staff sign-in was refused. The dashboard shows a different message for each and the audit log keeps
     * the code, so an administrator can tell a mistyped account from a stranger (FR-S-19).
     */
    public static final String WRONG_DOMAIN = "wrong_domain";
    public static final String NO_ACCESS = "no_access";
    public static final String SECOND_FACTOR = "second_factor_required";
    /** amr values (RFC 8176) that mean more than a password was used. */
    static final Set<String> SECOND_FACTORS = Set.of("mfa", "otp", "hwk", "swk", "sms", "fido", "face", "fpt");

    private final InsurerDirectory insurers;
    private final StaffUserRepository staff;

    public StaffSignInService(InsurerDirectory insurers, StaffUserRepository staff) {
        this.insurers = insurers;
        this.staff = staff;
    }

    @Override
    public Set<String> trustedIssuers() {
        return insurers.all().stream().flatMap(i -> i.staffSignIn().stream()).map(StaffSignInSettings::issuer)
                .collect(Collectors.toSet());
    }

    @Override
    public String audienceFor(String issuer) {
        return insurers.all().stream().flatMap(i -> i.staffSignIn().stream())
                .filter(s -> s.issuer().equals(issuer)).map(StaffSignInSettings::audience)
                .findFirst().orElse("ugainsurance-api");
    }

    @Override
    @Transactional(readOnly = true)
    public ActorAuthentication authenticate(Jwt token) {
        String email = Optional.ofNullable(token.getClaimAsString("email")).orElse("").toLowerCase(Locale.ROOT);
        String emailDomain = email.contains("@") ? email.substring(email.indexOf('@') + 1) : "";
        boolean verified = Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified"));
        String hd = token.getClaimAsString("hd");

        // Several insurers can share an issuer (Google); the email domain picks the insurer.
        List<InsurerInfo> candidates = insurers.all().stream()
                .filter(i -> i.staffSignIn().map(s -> s.issuer().equals(token.getIssuer().toString())).orElse(false))
                .toList();
        InsurerInfo insurer = candidates.stream()
                .filter(i -> i.staffSignIn().get().domain().equals(emailDomain)).findFirst().orElse(null);
        if (insurer == null || !verified) {
            return ActorAuthentication.refused(token, candidates.size() == 1 ? candidates.getFirst().id() : null, WRONG_DOMAIN);
        }
        StaffSignInSettings settings = insurer.staffSignIn().get();
        boolean hdRequired = "google_workspace".equals(settings.provider());
        if ((hdRequired && hd == null) || (hd != null && !hd.equalsIgnoreCase(settings.domain()))) {
            return ActorAuthentication.refused(token, insurer.id(), WRONG_DOMAIN);
        }

        if (settings.requireSecondFactor()) {
            List<String> amr = Optional.ofNullable(token.getClaimAsStringList("amr")).orElse(List.of());
            if (amr.stream().noneMatch(SECOND_FACTORS::contains)) {
                return ActorAuthentication.refused(token, insurer.id(), SECOND_FACTOR);
            }
        }

        Optional<StaffUser> person = staff.findByInsurerIdAndIdpSubject(insurer.id(), token.getSubject())
                .filter(s -> s.getRemovedAt() == null);
        if (person.isEmpty()) {
            return ActorAuthentication.refused(token, insurer.id(), NO_ACCESS);
        }
        StaffUser s = person.get();
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(ActorAuthentication.STAFF),
                new SimpleGrantedAuthority("ROLE_" + s.getRole().toUpperCase(Locale.ROOT)));
        return ActorAuthentication.of(token, Actor.staff(s.getId(), s.getRole()), insurer.id(), authorities);
    }
}
