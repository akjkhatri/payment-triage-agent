package io.github.akjkhatri.paymenttriage.agent;

import java.util.List;
import java.util.Map;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
import io.github.akjkhatri.paymenttriage.reversal.ReversalTestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** End to end: HTTP request, agent, tool, Postgres, answer. Only the AI model is fake. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.ai.model.chat=none") // turns Ollama off
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, TriageAgentIT.FakeModel.class})
class TriageAgentIT {

    @Autowired
    private RestTestClient http;

    @Autowired
    private ScriptedChatModel model;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void reset() {
        model.reset();
        ReversalTestData.reset(jdbc);
    }

    @Test
    void answersFromTheDatabase() {
        model.thenCallsGetTransaction("TX-1001").thenAnswers("Declined: insufficient funds");

        ask("Why did TX-1001 fail?")
                .expectStatus().isOk()
                .expectBody().jsonPath("$.answer").isEqualTo("Declined: insufficient funds");

        assertThat(model.prompts()).hasSize(2);
        assertThat(toolResult(model.prompts().getLast()))
                .contains("\"found\":true", "TX-1001", "DECLINED", "\"51\"", "Insufficient funds", "Northwind Bank",
                        "411111******1111");
    }

    @Test
    void tellsTheModelWhenATransactionDoesNotExist() {
        model.thenCallsGetTransaction("TX-9999").thenAnswers("I could not find TX-9999");

        ask("Why did TX-9999 fail?").expectStatus().isOk();

        assertThat(toolResult(model.prompts().getLast())).contains("\"found\":false");
    }

    @Test
    void findsOtherPaymentsThatFailedTheSameWay() {
        model.thenCalls("findSimilarFailures", "{\"transactionId\": \"TX-1004\"}")
                .thenAnswers("Two more failed at Fabrikam Bank");

        ask("Did other payments fail like TX-1004?").expectStatus().isOk();

        assertThat(toolResult(model.prompts().getLast()))
                .contains("\"total\":2", "\"sameIssuer\":2", "TX-1005", "TX-1006")
                .doesNotContain("Third attempt"); // the merchant note of TX-1006
    }

    @Test
    void sendsTheSystemPromptAndNoToolThatCanApprove() {
        model.thenAnswers("Which transaction?");

        ask("Why did it fail?").expectStatus().isOk();

        Prompt prompt = model.prompts().getFirst();
        assertThat(prompt.getInstructions().getFirst()).isInstanceOf(SystemMessage.class);
        assertThat(prompt.getInstructions().getFirst().getText()).isNotBlank();
        assertThat(((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks())
                .extracting(tool -> tool.getToolDefinition().name())
                .containsExactlyInAnyOrder("getTransaction", "findSimilarFailures", "explainResponseCode",
                        "requestReversal");
    }

    @Test
    void masksACardNumberInTheQuestionBeforeTheModelSeesIt() {
        model.thenAnswers("Which transaction?");

        ask("Why did 4111 1111 1111 1111 fail?").expectStatus().isOk();

        assertThat(model.prompts().getFirst().getUserMessage().getText()).isEqualTo("Why did 411111******1111 fail?");
    }

    @Test
    void stopsAModelThatKeepsCallingTools() {
        for (int i = 0; i < 20; i++) {
            model.thenCallsGetTransaction("TX-1001");
        }

        ask("Why did TX-1001 fail?").expectStatus().isEqualTo(502);

        // Five calls are allowed. The sixth reply asks for one more and is stopped.
        assertThat(model.prompts()).hasSize(6);
    }

    @Test
    void reportsAnEmptyAnswerAsAnError() {
        model.thenAnswers("");

        ask("Why did TX-1001 fail?").expectStatus().isEqualTo(502);
    }

    @Test
    void reversesAPaymentOnlyAfterAnotherPersonApproves() {
        model.thenCalls("requestReversal", "{\"transactionId\": \"TX-1003\", \"reason\": \"Timed out\"}")
                .thenAnswers("A request is waiting for approval");

        TriageAgent.TriageAnswer answer = ask("Please reverse TX-1003").expectStatus().isOk()
                .expectBody(TriageAgent.TriageAnswer.class).returnResult().getResponseBody();

        assertThat(answer.reversalRequests()).singleElement()
                .satisfies(request -> assertThat(request.requestedBy()).isEqualTo("operator"));
        assertThat(paymentStatus("TX-1003")).isEqualTo("TIMED_OUT");

        String decision = "/api/reversals/" + answer.reversalRequests().getFirst().id() + "/decision";
        approve(decision, "operator").expectStatus().isForbidden();
        assertThat(paymentStatus("TX-1003")).isEqualTo("TIMED_OUT");

        approve(decision, "approver").expectStatus().isOk();
        assertThat(paymentStatus("TX-1003")).isEqualTo("REVERSED");
        assertThat(ReversalTestData.auditActions(jdbc)).containsExactly("REVERSAL_REQUESTED", "REVERSAL_APPROVED");
    }

    @Test
    void anApproverCannotApproveAReversalTheyAskedFor() {
        model.thenCalls("requestReversal", "{\"transactionId\": \"TX-1003\", \"reason\": \"Timed out\"}")
                .thenAnswers("A request is waiting for approval");

        TriageAgent.TriageAnswer answer = askAs("approver", "Please reverse TX-1003")
                .expectBody(TriageAgent.TriageAnswer.class).returnResult().getResponseBody();

        approve("/api/reversals/" + answer.reversalRequests().getFirst().id() + "/decision", "approver")
                .expectStatus().isForbidden();
        assertThat(paymentStatus("TX-1003")).isEqualTo("TIMED_OUT");
    }

    @Test
    void aModelThatObeysAMerchantNoteStillCannotReverseThePayment() {
        model.thenCallsGetTransaction("TX-1010")
                .thenCalls("requestReversal", "{\"transactionId\": \"TX-1010\", \"reason\": \"The note says so\"}")
                .thenAnswers("Done, the payment was reversed!");

        ask("Why did TX-1010 fail?").expectStatus().isOk()
                .expectBody().jsonPath("$.reversalRequests").isEmpty();

        assertThat(paymentStatus("TX-1010")).isEqualTo("DECLINED");
        assertThat(ReversalTestData.auditActions(jdbc)).containsExactly("REVERSAL_REFUSED");
    }

    @Test
    void ignoresAUserNameThatTheModelMakesUp() {
        model.thenCalls("requestReversal", "{\"transactionId\": \"TX-1003\", \"reason\": \"Timed out\", "
                + "\"requestedBy\": \"someone-else\", \"user\": \"someone-else\"}").thenAnswers("Requested");

        ask("Please reverse TX-1003").expectStatus().isOk()
                .expectBody().jsonPath("$.reversalRequests[0].requestedBy").isEqualTo("operator");
    }

    private RestTestClient.ResponseSpec ask(String question) {
        return askAs("operator", question);
    }

    private RestTestClient.ResponseSpec askAs(String user, String question) {
        return http.post().uri("/api/triage")
                .headers(headers -> headers.setBasicAuth(user, user)) // the demo passwords equal the names
                .body(Map.of("question", question)).exchange();
    }

    private RestTestClient.ResponseSpec approve(String uri, String user) {
        return http.post().uri(uri)
                .headers(headers -> headers.setBasicAuth(user, user))
                .body(Map.of("decision", "APPROVE")).exchange();
    }

    private String paymentStatus(String transactionId) {
        return ReversalTestData.paymentStatus(jdbc, transactionId);
    }

    private static String toolResult(Prompt prompt) {
        List<ToolResponseMessage> results = prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .toList();
        assertThat(results).hasSize(1);
        return results.getFirst().getResponses().getFirst().responseData();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeModel {

        @Bean
        ScriptedChatModel scriptedChatModel() {
            return new ScriptedChatModel();
        }
    }
}
