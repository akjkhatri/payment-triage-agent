package io.github.akjkhatri.paymenttriage.agent;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Why did TX-1003 fail?     | {\"transactionId\": \"tx-1003\"} | false",
            "Why did TX-1003 fail?     | {\"transactionId\": \"TX-1001\"} | true",
            "Why did TX-1003 fail?     | {\"responseCode\": \"51\"}       | true",
            "What does code 51 mean?   | {\"responseCode\": \"51\"}       | false",
            "Compare TX-1003 and TX-1 | {\"transactionId\": \"TX-1\"}    | false"
    })
    void noticesWhenThePaymentWasNotLookedUp(String question, String arguments, boolean guess) {
        TriageSession session = new TriageSession("operator", question);

        session.toolCalled(arguments);

        assertThat(session.answeredWithoutLookingUp()).isEqualTo(guess);
    }

    private static boolean asksToReverse(String question) {
        return new TriageSession("operator", question).asksToReverse("TX-1003");
    }
}
