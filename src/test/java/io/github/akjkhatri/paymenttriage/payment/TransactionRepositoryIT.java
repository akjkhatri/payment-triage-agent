package io.github.akjkhatri.paymenttriage.payment;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
    void findsFailuresWithTheSameCodeAndLeavesOutThePaymentItself() {
        SimilarFailures similar = similarTo("TX-1004");

        assertThat(similar.total()).isEqualTo(2);
        assertThat(similar.sameIssuer()).isEqualTo(2);
        assertThat(similar.examples()).extracting(SimilarFailures.Example::id).containsExactly("TX-1005", "TX-1006");
    }

    @Test
    void findsNothingWhenThePaymentIsTheOnlyOneWithItsCode() {
        assertThat(similarTo("TX-1001")).isEqualTo(new SimilarFailures(0, 0, List.of()));
    }

    @Test
    void includesTheEdgesOfTheTimeWindowAndNothingOutside() {
        Instant failedAt = Instant.parse("2026-12-01T10:05:00Z"); // TX-1004
        insertFailure("TX-EDGE-1", "Fabrikam Bank", failedAt.minus(Duration.ofHours(24)));
        insertFailure("TX-EDGE-2", "Fabrikam Bank", failedAt.plus(Duration.ofHours(24)));
        insertFailure("TX-OUT-1", "Fabrikam Bank", failedAt.minus(Duration.ofHours(24)).minusSeconds(1));
        insertFailure("TX-OUT-2", "Fabrikam Bank", failedAt.plus(Duration.ofHours(24)).plusSeconds(1));

        assertThat(similarTo("TX-1004").examples()).extracting(SimilarFailures.Example::id)
                .contains("TX-EDGE-1", "TX-EDGE-2")
                .doesNotContain("TX-OUT-1", "TX-OUT-2");
    }

    @Test
    void countsEveryFailureButListsFiveWithTheSameIssuerFirst() {
        Instant failedAt = Instant.parse("2026-12-01T10:05:00Z"); // TX-1004
        for (int i = 1; i <= 6; i++) {
            insertFailure("TX-OTHER-" + i, "Other Bank", failedAt.plusSeconds(i));
        }

        SimilarFailures similar = similarTo("TX-1004");

        assertThat(similar.total()).isEqualTo(8);
        assertThat(similar.sameIssuer()).isEqualTo(2);
        assertThat(similar.examples()).extracting(SimilarFailures.Example::id)
                .containsExactly("TX-1005", "TX-1006", "TX-OTHER-1", "TX-OTHER-2", "TX-OTHER-3");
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

    private SimilarFailures similarTo(String id) {
        return repository.findSimilarFailures(repository.findById(id).orElseThrow(), Duration.ofHours(24));
    }

    private void insertFailure(String id, String issuer, Instant createdAt) {
        jdbc.sql("""
                        INSERT INTO payment_transaction
                            (id, amount, currency, status, response_code, masked_card, issuer, merchant_name, created_at)
                        VALUES (:id, 10.00, 'GBP', 'DECLINED', '91', '411111******1111', :issuer, 'Test Shop', :createdAt)
                        """)
                .param("id", id)
                .param("issuer", issuer)
                .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
                .update();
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
