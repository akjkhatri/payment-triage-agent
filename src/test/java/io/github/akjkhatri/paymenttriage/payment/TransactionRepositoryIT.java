package io.github.akjkhatri.paymenttriage.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Runs the real migrations and queries against Postgres. Each test is rolled back. */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({TestcontainersConfiguration.class, TransactionRepository.class})
class TransactionRepositoryIT {

    @Autowired
    private TransactionRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void findsATransactionWithAllItsFields() {
        assertThat(repository.findById("TX-1003")).contains(new PaymentTransaction(
                "TX-1003", new BigDecimal("980.00"), "GBP", TransactionStatus.TIMED_OUT, "68",
                "411111******1111", "Northwind Bank", "Skyline Travel",
                "Customer says the money left the account", Instant.parse("2026-12-01T10:02:00Z")));
    }

    @Test
    void returnsEmptyForAnUnknownId() {
        assertThat(repository.findById("TX-9999")).isEmpty();
    }

    @Test
    void treatsTheIdAsDataNotSql() {
        assertThat(repository.findById("' OR '1'='1")).isEmpty();
    }

    @Test
    void everyDemoTransactionIsValidAndItsCodeIsExplained() {
        List<String> ids = jdbc.sql("SELECT id FROM payment_transaction").query(String.class).list();

        assertThat(ids).hasSize(10).allSatisfy(id -> assertThat(repository.findById(id))
                .hasValueSatisfying(transaction ->
                        assertThat(ResponseCodes.explain(transaction.responseCode())).isPresent()));
    }

    @Test
    void databaseRejectsAFullCardNumber() {
        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> insert("DECLINED", "51", "4111111111111111"));
    }

    @Test
    void databaseRejectsAnApprovedPaymentWithADeclineCode() {
        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> insert("APPROVED", "51", "411111******1111"));
    }

    private void insert(String status, String responseCode, String card) {
        jdbc.sql("""
                        INSERT INTO payment_transaction
                            (id, amount, currency, status, response_code, masked_card, issuer, merchant_name, created_at)
                        VALUES ('TX-TEST', 10.00, 'GBP', :status, :code, :card, 'Test Bank', 'Test Shop', now())
                        """)
                .param("status", status)
                .param("code", responseCode)
                .param("card", card)
                .update();
    }
}
