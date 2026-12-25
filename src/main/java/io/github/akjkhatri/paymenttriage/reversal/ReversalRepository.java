package io.github.akjkhatri.paymenttriage.reversal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReversalRepository {

    private final JdbcClient jdbc;

    ReversalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(ReversalRequest request) {
        jdbc.sql("""
                        INSERT INTO reversal_request
                            (id, transaction_id, reason, status, requested_by, requested_at, expires_at)
                        VALUES (:id, :transactionId, :reason, :status, :requestedBy, :requestedAt, :expiresAt)
                        """)
                .param("id", request.id())
                .param("transactionId", request.transactionId())
                .param("reason", request.reason())
                .param("status", request.status().name())
                .param("requestedBy", request.requestedBy())
                .param("requestedAt", utc(request.requestedAt()))
                .param("expiresAt", utc(request.expiresAt()))
                .update();
    }

    Optional<ReversalRequest> findById(UUID id) {
        return jdbc.sql("SELECT * FROM reversal_request WHERE id = :id")
                .param("id", id)
                .query(ReversalRepository::toRequest)
                .optional();
    }

    Optional<ReversalRequest> findPending(String transactionId) {
        return jdbc.sql("SELECT * FROM reversal_request WHERE transaction_id = :id AND status = 'PENDING'")
                .param("id", transactionId)
                .query(ReversalRepository::toRequest)
                .optional();
    }

    List<ReversalRequest> findWaiting(Instant now) {
        return jdbc.sql("""
                        SELECT * FROM reversal_request
                        WHERE status = 'PENDING' AND expires_at > :now
                        ORDER BY requested_at
                        LIMIT 100
                        """)
                .param("now", utc(now))
                .query(ReversalRepository::toRequest)
                .list();
    }

    /** Closes a request. {@code decidedBy} is null when it expired. */
    void close(UUID id, ReversalRequest.Status status, String decidedBy, Instant at) {
        jdbc.sql("""
                        UPDATE reversal_request SET status = :status, decided_by = :by, decided_at = :at
                        WHERE id = :id AND status = 'PENDING'
                        """)
                .param("id", id)
                .param("status", status.name())
                .param("by", decidedBy)
                .param("at", utc(at))
                .update();
    }

    void audit(Instant at, String actor, AuditAction action, String transactionId, UUID requestId, String detail) {
        jdbc.sql("""
                        INSERT INTO audit_event (at, actor, action, transaction_id, request_id, detail)
                        VALUES (:at, :actor, :action, :transactionId, :requestId, :detail)
                        """)
                .param("at", utc(at))
                .param("actor", actor)
                .param("action", action.name())
                .param("transactionId", transactionId)
                .param("requestId", requestId)
                .param("detail", detail)
                .update();
    }

    private static ReversalRequest toRequest(ResultSet row, int rowNumber) throws SQLException {
        return new ReversalRequest(
                row.getObject("id", UUID.class),
                row.getString("transaction_id"),
                row.getString("reason"),
                ReversalRequest.Status.valueOf(row.getString("status")),
                row.getString("requested_by"),
                instant(row, "requested_at"),
                instant(row, "expires_at"),
                row.getString("decided_by"),
                instant(row, "decided_at"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    enum AuditAction {
        REVERSAL_REQUESTED, REVERSAL_REFUSED, APPROVAL_REFUSED, REVERSAL_APPROVED, REVERSAL_REJECTED, REVERSAL_EXPIRED
    }
}
