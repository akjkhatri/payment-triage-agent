package io.github.akjkhatri.paymenttriage.reversal;

import java.time.Instant;
import java.util.UUID;

/**
 * @param reason    written by the AI model; treat it as untrusted
 * @param decidedBy null until someone approves or rejects it
 * @param decidedAt null until someone approves or rejects it
 */
public record ReversalRequest(
        UUID id,
        String transactionId,
        String reason,
        Status status,
        String requestedBy,
        Instant requestedAt,
        Instant expiresAt,
        String decidedBy,
        Instant decidedAt) {

    public enum Status {
        PENDING, APPROVED, REJECTED, EXPIRED
    }
}
