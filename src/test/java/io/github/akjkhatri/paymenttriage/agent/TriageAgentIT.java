package io.github.akjkhatri.paymenttriage.agent;

import java.util.List;
import java.util.Map;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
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

    @BeforeEach
    void resetModel() {
        model.reset();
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
    void sendsTheSystemPromptAndOnlyTheReadOnlyTools() {
        model.thenAnswers("Which transaction?");

        ask("Why did it fail?").expectStatus().isOk();

        Prompt prompt = model.prompts().getFirst();
        assertThat(prompt.getInstructions().getFirst()).isInstanceOf(SystemMessage.class);
        assertThat(prompt.getInstructions().getFirst().getText()).isNotBlank();
        assertThat(((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks())
                .extracting(tool -> tool.getToolDefinition().name())
                .containsExactlyInAnyOrder("getTransaction", "findSimilarFailures", "explainResponseCode");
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

    private RestTestClient.ResponseSpec ask(String question) {
        return http.post().uri("/api/triage").body(Map.of("question", question)).exchange();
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
