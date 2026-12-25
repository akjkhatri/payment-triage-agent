package io.github.akjkhatri.paymenttriage.payment;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionIdsTest {

    @ParameterizedTest
    @ValueSource(strings = {"TX-1001", "tx-1001", "  Tx-1001\n"})
    void fixesCaseAndSpaces(String text) {
        assertThat(TransactionIds.parse(text)).contains("TX-1001");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1001", "TX-", "TX-10 01", "TX-1001; DROP TABLE x", "TX-1001\u0000", "TX-1234567890123"})
    void rejectsAnythingElse(String text) {
        assertThat(TransactionIds.parse(text)).isEmpty();
    }
}
