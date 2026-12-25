package io.github.akjkhatri.paymenttriage.payment;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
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
        return jdbc.sql("""
                        SELECT id, amount, currency, status, response_code, masked_card,
                               issuer, merchant_name, merchant_note, created_at
                        FROM payment_transaction
                        WHERE id = :id
                        """)
                .param("id", id)
                .query(TransactionRepository::toTransaction)
                .optional();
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
