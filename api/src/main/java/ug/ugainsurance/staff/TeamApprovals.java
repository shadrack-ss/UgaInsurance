package ug.ugainsurance.staff;

import java.util.Set;
import java.util.function.BiConsumer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ug.ugainsurance.shared.security.Actor;

/**
 * The four second-person actions on the team: role, limit, and giving or taking away the health-data permission
 * (SDD 3.7.5). All need a second <b>administrator</b>; the approval service already refuses the requester.
 */
@Configuration
class TeamApprovals {

    private static final Set<String> ADMIN = Set.of("administrator");

    private record Team(String action, String why, BiConsumer<ApprovalRequest, Actor> onApproved, StaffAdmin admin) implements ApprovalHandler {

        @Override
        public boolean amountIsMoney() {
            return false;
        }

        @Override
        public Set<String> approverRoles() {
            return ADMIN;
        }

        @Override
        public String whyItNeedsASecondPerson() {
            return why;
        }

        @Override
        public String title(ApprovalRequest request) {
            return admin.summary(request);
        }

        @Override
        public void approved(ApprovalRequest request, Actor approver) {
            onApproved.accept(request, approver);
        }

        @Override
        public void rejected(ApprovalRequest request, Actor approver) {
            // Nothing changes: the person keeps the role, limit or permission they had
        }
    }

    @Bean
    ApprovalHandler roleChange(StaffAdmin admin) {
        return new Team("role_change", "A role decides what a person can see and release", admin::applyRole, admin);
    }

    @Bean
    ApprovalHandler limitChange(StaffAdmin admin) {
        return new Team("limit_change", "A limit decides how much a person can approve alone", admin::applyLimit, admin);
    }

    @Bean
    ApprovalHandler healthGrant(StaffAdmin admin) {
        return new Team("staff_permission_grant", "Health answers are the most private thing we hold", admin::applyGrant, admin);
    }

    @Bean
    ApprovalHandler healthWithdraw(StaffAdmin admin) {
        return new Team("staff_permission_withdraw", "Taking this away changes who can decide health claims", admin::applyWithdraw, admin);
    }
}
