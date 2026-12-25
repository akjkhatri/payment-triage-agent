package io.github.akjkhatri.paymenttriage.payment;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CardMaskerTest {

    @ParameterizedTest
    @CsvSource({
            "4111111111111111, 411111******1111",
            "4111 1111 1111 1111, 411111******1111",
            "4111-1111-1111-1111, 411111******1111",
            "378282246310005, 378282*****0005",
            "3782 822463 10005, 378282*****0005",
            "Card 4111 1111 1111 1111 12/27 failed, Card 411111******1111 12/27 failed",
            "4111111111111111 and 5555555555554444, 411111******1111 and 555555******4444"
    })
    void masksCardNumbers(String text, String expected) {
        assertThat(CardMasker.mask(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Why did TX-1001 fail?",
            "TX-1001 2026-12-25 10:30",
            "Amount 125.50, reference 123456789012",
            "411111******1111",
            ""
    })
    void leavesOtherTextAlone(String text) {
        assertThat(CardMasker.mask(text)).isEqualTo(text);
    }

    @Test
    void acceptsNull() {
        assertThat(CardMasker.mask(null)).isNull();
    }
}
