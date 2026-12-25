package io.github.akjkhatri.paymenttriage.payment;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class PaymentTransactionTest {

    private static final String MASKED = "411111******1111";

    @Test
    void acceptsAValidTransaction() {
        PaymentTransaction transaction = transaction("10.00", TransactionStatus.DECLINED, "51", MASKED);

        assertThat(transaction.maskedCard()).isEqualTo(MASKED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"4111111111111111", "411111 ****** 1111", "************1111", "41111111****1111", ""})
    void rejectsACardNumberThatIsNotMaskedCorrectly(String card) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> transaction("10.00", TransactionStatus.DECLINED, "51", card))
                .withMessage("card number must be masked");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1.00"})
    void rejectsAnAmountThatIsNotPositive(String amount) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> transaction(amount, TransactionStatus.DECLINED, "51", MASKED))
                .withMessage("amount must be positive");
    }

    @ParameterizedTest
    @CsvSource({"APPROVED, 51", "DECLINED, 00", "TIMED_OUT, 00"})
    void rejectsAStatusThatContradictsTheResponseCode(TransactionStatus status, String responseCode) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> transaction("10.00", status, responseCode, MASKED))
                .withMessageContaining("does not match response code");
    }

    @Test
    void rejectsAMissingStatus() {
        assertThatNullPointerException()
                .isThrownBy(() -> transaction("10.00", null, "51", MASKED))
                .withMessage("status");
    }

    @Test
    void masksACardNumberInTheMerchantNote() {
        PaymentTransaction transaction = new PaymentTransaction("TX-1", new BigDecimal("10.00"), "GBP",
                TransactionStatus.DECLINED, "51", MASKED, "Test Bank", "Test Shop",
                "Customer used 4111 1111 1111 1111", Instant.parse("2026-12-01T09:00:00Z"));

        assertThat(transaction.merchantNote()).isEqualTo("Customer used 411111******1111");
    }

    private static PaymentTransaction transaction(
            String amount, TransactionStatus status, String responseCode, String card) {
        return new PaymentTransaction("TX-1", new BigDecimal(amount), "GBP", status, responseCode, card,
                "Test Bank", "Test Shop", null, Instant.parse("2026-12-01T09:00:00Z"));
    }
}
