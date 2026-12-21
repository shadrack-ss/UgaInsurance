package ug.ugainsurance.staff;

import ug.ugainsurance.shared.security.Actor;

import java.util.Set;

/**
 * One kind of second-person action (approval.action), implemented by the module that owns the
 * record: what it needs, who may agree to it, and what happens when they do. For example the
 * applications module's handler for "application_decline" lets a second underwriter agree and then
 * moves the application to Declined.
 */
public interface ApprovalHandler {

    /** The approval.action value, e.g. "application_decline". */
    String action();

    /** Roles that may decide it; the requester is always excluded. */
    Set<String> approverRoles();

    /** Plain words for the Approvals list, e.g. "Changes what clients read and sign". */
    String whyItNeedsASecondPerson();

    /** One line naming what is asked, e.g. "Decline application APP-1042". */
    default String title(ApprovalRequest request) {
        return request.requestReason();
    }

    /** What exactly changes, in plain words, for the person deciding (e.g. "Payment: yearly → quarterly, yearly"). */
    default String detail(ApprovalRequest request) {
        return null;
    }

    /**
     * Whether the request's amount is money the approver would release, and so must be within the approver's own
     * limit (claim payouts, refunds). False when the amount is only a figure being set, such as a new limit.
     */
    default boolean amountIsMoney() {
        return true;
    }

    /** Called in the deciding transaction; throw an ApiException to refuse. */
    void approved(ApprovalRequest request, Actor approver);

    void rejected(ApprovalRequest request, Actor approver);
}
