package io.github.akjkhatri.paymenttriage.agent;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import io.github.akjkhatri.paymenttriage.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.ResourceAccessException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TriageController.class)
@Import(SecurityConfiguration.class)
class TriageControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TriageAgent agent;

    @Test
    void returnsTheAgentsAnswer() throws Exception {
        when(agent.answer("Why did TX-1001 fail?", "operator"))
                .thenReturn(new TriageAgent.TriageAnswer(UUID.randomUUID(), "Insufficient funds", List.of()));

        ask("{\"question\": \"Why did TX-1001 fail?\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Insufficient funds"));
    }

    @Test
    void aLoginIsRequired() throws Exception {
        mvc.perform(post("/api/triage").contentType(MediaType.APPLICATION_JSON).content("{\"question\": \"Hi\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(agent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"question\": \"\"}", "{\"question\": \"   \"}", "not json"})
    void rejectsAMissingQuestionWithoutCallingTheAgent(String body) throws Exception {
        ask(body).andExpect(status().isBadRequest());

        verifyNoInteractions(agent);
    }

    @Test
    void rejectsAVeryLongQuestionWithoutCallingTheAgent() throws Exception {
        ask("{\"question\": \"" + "a".repeat(1001) + "\"}").andExpect(status().isBadRequest());

        verifyNoInteractions(agent);
    }

    static Stream<RuntimeException> modelFailures() {
        return Stream.of(
                new ResourceAccessException("http://internal-host:11434 refused"),
                new TransientAiException("HTTP 500 from internal-host"),
                new NonTransientAiException("HTTP 404 from internal-host: model not found"));
    }

    @ParameterizedTest
    @MethodSource("modelFailures")
    void hidesInternalDetailsWhenTheModelIsNotAvailable(RuntimeException failure) throws Exception {
        when(agent.answer(anyString(), anyString())).thenThrow(failure);

        ask("{\"question\": \"Why did TX-1001 fail?\"}")
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("internal-host"))));
    }

    @Test
    void reportsAMissingAnswerAsAnError() throws Exception {
        when(agent.answer(anyString(), anyString())).thenThrow(new TriageAgent.NoAnswerException("empty"));

        ask("{\"question\": \"Why did TX-1001 fail?\"}").andExpect(status().isBadGateway());
    }

    private ResultActions ask(String body) throws Exception {
        return mvc.perform(post("/api/triage").with(httpBasic("operator", "operator"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
