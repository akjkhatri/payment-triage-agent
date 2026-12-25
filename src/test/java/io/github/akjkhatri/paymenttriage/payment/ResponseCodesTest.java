package io.github.akjkhatri.paymenttriage.payment;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ResponseCodesTest {

    @ParameterizedTest
    @CsvSource({"51, Insufficient funds", "54, Expired card", "91, Issuer or switch not available"})
    void explainsAKnownCode(String code, String meaning) {
        assertThat(ResponseCodes.explain(code)).hasValueSatisfying(explanation -> {
            assertThat(explanation.meaning()).isEqualTo(meaning);
            assertThat(explanation.suggestedNextStep()).isNotBlank();
        });
    }

    @Test
    void returnsEmptyForAnUnknownCode() {
        assertThat(ResponseCodes.explain("ZZ")).isEmpty();
    }
}
