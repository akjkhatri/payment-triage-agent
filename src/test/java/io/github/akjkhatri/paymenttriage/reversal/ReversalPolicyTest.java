package io.github.akjkhatri.paymenttriage.reversal;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.TransactionStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReversalPolicyTest {

    private final ReversalPolicy policy = new ReversalPolicy(
            new ReversalProperties(Map.of("GBP", new BigDecimal("1000")), Duration.ofHours(24)));

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "999.99", "1000.00"})
    void allowsATimedOutPaymentUpToTheLimit(String amount) {
        assertThat(policy.refusalReason(payment(TransactionStatus.TIMED_OUT, "68", amount, "GBP"))).isEmpty();
    }

    @Test
    void refusesAnAmountOverTheLimit() {
        assertThat(policy.refusalReason(payment(TransactionStatus.TIMED_OUT, "68", "1000.01", "GBP")))
                .hasValueSatisfying(reason -> assertThat(reason).contains("over the limit"));
    }

    @Test
    void refusesACurrencyWithoutALimit() {
        assertThat(policy.refusalReason(payment(TransactionStatus.TIMED_OUT, "68", "1.00", "PKR")))
                .hasValueSatisfying(reason -> assertThat(reason).contains("PKR"));
    }

    @ParameterizedTest
    @CsvSource({"APPROVED, 00", "DECLINED, 51", "REVERSED, 68"})
    void refusesAPaymentThatDidNotTimeOut(TransactionStatus status, String code) {
        assertThat(policy.refusalReason(payment(status, code, "10.00", "GBP")))
                .hasValueSatisfying(reason -> assertThat(reason).contains("Only a timed-out payment"));
    }

    @ParameterizedTest
    @CsvSource({"sam, false", "SAM, false", "alex, true"})
    void nobodyApprovesTheirOwnRequest(String approver, boolean allowed) {
        Instant now = Instant.parse("2026-12-01T09:00:00Z");
        ReversalRequest request = new ReversalRequest(UUID.randomUUID(), "TX-1", "Timed out",
                ReversalRequest.Status.PENDING, "sam", now, now.plusSeconds(60), null, null);

        assertThat(policy.mayApprove(request, approver)).isEqualTo(allowed);
    }

    private static PaymentTransaction payment(TransactionStatus status, String code, String amount, String currency) {
        return new PaymentTransaction("TX-1", new BigDecimal(amount), currency, status, code, "411111******1111",
                "Test Bank", "Test Shop", null, Instant.parse("2026-12-01T09:00:00Z"));
    }
}
