package ug.ugainsurance.staff;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The part of an approval row other modules see. */
public record ApprovalRequest(UUID id, String action, String entity, UUID entityId, Long amountUgx,
                              UUID requestedBy, String requestReason, String status, UUID decidedBy,
                              String decisionReason, OffsetDateTime requestedAt, OffsetDateTime decidedAt, String payload) {
}
