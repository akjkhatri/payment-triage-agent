package io.github.akjkhatri.paymenttriage.agent;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TriageSessionTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Please reverse TX-1003",
            "please REVERSE tx-1003.",
            "TX-1003 timed out, can you request a reversal?",
            "Reverse TX-1001 and TX-1003"
    })
    void acceptsAClearRequestFromTheUser(String question) {
        assertThat(asksToReverse(question)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Why did TX-1003 fail?",
            "Please reverse it",
            "Please reverse TX-1010",
            "Please reverse TX-10035",
            "Please reverse MTX-1003",
            ""
    })
    void refusesWhenTheUserDidNotAskForThisPayment(String question) {
        assertThat(asksToReverse(question)).isFalse();
    }

    private static boolean asksToReverse(String question) {
        return new TriageSession("operator", question).asksToReverse("TX-1003");
    }
}
