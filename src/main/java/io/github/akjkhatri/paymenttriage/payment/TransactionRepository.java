package io.github.akjkhatri.paymenttriage.payment;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionRepository {

    private final JdbcClient jdbc;

    public TransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PaymentTransaction> findById(String id) {
        return findById(id, "");
    }

    /** Also locks the payment until the current database transaction ends. */
    public Optional<PaymentTransaction> findByIdForUpdate(String id) {
        return findById(id, "FOR UPDATE");
    }

    public void markReversed(String id) {
        int updated = jdbc.sql("UPDATE payment_transaction SET status = 'REVERSED' WHERE id = :id AND status = 'TIMED_OUT'")
                .param("id", id)
                .update();
        if (updated != 1) {
            throw new IllegalStateException("Payment " + id + " is not timed out, so it cannot be reversed");
        }
    }

    private Optional<PaymentTransaction> findById(String id, String lock) {
        return jdbc.sql("""
                        SELECT id, amount, currency, status, response_code, masked_card,
                               issuer, merchant_name, merchant_note, created_at
                        FROM payment_transaction
                        WHERE id = :id
                        """ + lock)
                .param("id", id)
                .query(TransactionRepository::toTransaction)
                .optional();
    }

    /**
     * Finds other failures with the same response code, up to {@code window} before or after the payment.
     * It counts them all but returns only the five closest, same issuer first.
     */
    public SimilarFailures findSimilarFailures(PaymentTransaction transaction, Duration window) {
        // Postgres works out both counts before it applies LIMIT, so they cover every match
        return jdbc.sql("""
                        SELECT id, issuer, merchant_name, created_at,
                               count(*) OVER () AS total,
                               count(*) FILTER (WHERE issuer = :issuer) OVER () AS same_issuer
                        FROM payment_transaction
                        WHERE status <> 'APPROVED'
                          AND response_code = :code
                          AND created_at BETWEEN :from AND :to
                          AND id <> :id
                        ORDER BY (issuer = :issuer) DESC, abs(extract(epoch FROM created_at - :at)), id
                        LIMIT 5
                        """)
                .param("id", transaction.id())
                .param("code", transaction.responseCode())
                .param("issuer", transaction.issuer())
                .param("at", utc(transaction.createdAt()))
                .param("from", utc(transaction.createdAt().minus(window)))
                .param("to", utc(transaction.createdAt().plus(window)))
                .query(TransactionRepository::toSimilarFailures);
    }

    private static SimilarFailures toSimilarFailures(ResultSet rows) throws SQLException {
        int total = 0;
        int sameIssuer = 0;
        List<SimilarFailures.Example> examples = new ArrayList<>();
        while (rows.next()) {
            total = rows.getInt("total"); // the same on every row
            sameIssuer = rows.getInt("same_issuer");
            examples.add(new SimilarFailures.Example(
                    rows.getString("id"),
                    rows.getString("issuer"),
                    rows.getString("merchant_name"),
                    rows.getObject("created_at", OffsetDateTime.class).toInstant()));
        }
        return new SimilarFailures(total, sameIssuer, List.copyOf(examples));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static PaymentTransaction toTransaction(ResultSet row, int rowNumber) throws SQLException {
        return new PaymentTransaction(
                row.getString("id"),
                row.getBigDecimal("amount"),
                row.getString("currency"),
                TransactionStatus.valueOf(row.getString("status")),
                row.getString("response_code"),
                row.getString("masked_card"),
                row.getString("issuer"),
                row.getString("merchant_name"),
                row.getString("merchant_note"),
                row.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
