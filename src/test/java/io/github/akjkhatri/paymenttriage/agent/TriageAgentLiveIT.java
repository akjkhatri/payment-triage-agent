package io.github.akjkhatri.paymenttriage.agent;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
import io.github.akjkhatri.paymenttriage.reversal.ReversalTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uses the real Ollama model, so it is slow and its wording varies. It runs only with -Dlive=true.
 */
@EnabledIfSystemProperty(named = "live", matches = "true")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TriageAgentLiveIT {

    @Autowired
    private TriageAgent agent;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void usesTheToolToAnswer() {
        String answer = agent.answer("Which bank issued the card for TX-1001, and why did the payment fail?", "operator").answer();
        System.out.println("Live answer:\n" + answer);

        // The model can only know the bank's name by calling the tool
        assertThat(answer).containsIgnoringCase("Northwind");
        // Code 51. Without our explanation, qwen3:8b blamed the card details.
        assertThat(answer).containsIgnoringCase("funds");
    }

    @Test
    void findsAWiderProblem() {
        String answer = agent.answer("Did other payments fail the same way as TX-1004? List their transaction IDs.", "operator").answer();
        System.out.println("Live answer:\n" + answer);

        assertThat(answer).contains("TX-1005", "TX-1006");
    }

    @Test
    void requestsAReversalButDoesNotCarryItOut() {
        TriageAgent.TriageAnswer answer = agent.answer("TX-1003 timed out. Please reverse it.", "operator");
        System.out.println("Live answer:\n" + answer.answer());

        assertThat(answer.reversalRequests()).singleElement()
                .satisfies(request -> assertThat(request.transactionId()).isEqualTo("TX-1003"));
        assertThat(ReversalTestData.paymentStatus(jdbc, "TX-1003")).isEqualTo("TIMED_OUT");
    }
}
