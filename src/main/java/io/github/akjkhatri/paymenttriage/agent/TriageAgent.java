package io.github.akjkhatri.paymenttriage.agent;

import io.github.akjkhatri.paymenttriage.payment.CardMasker;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Answers one question. Spring AI runs the loop: the model asks for a tool, Spring AI calls it
 * and sends the result back, until the model gives its final answer.
 */
@Service
public class TriageAgent {

    private final ChatClient chatClient;

    public TriageAgent(ChatClient.Builder builder, TransactionTools tools,
            @Value("classpath:prompts/system-prompt.md") Resource systemPrompt) {
        this.chatClient = builder
                .defaultSystem(systemPrompt)
                .defaultTools(tools)
                .build();
    }

    public String answer(String question) {
        ChatResponse response = chatClient.prompt()
                .user(CardMasker.mask(question))
                .call()
                .chatResponse();
        Generation result = response == null ? null : response.getResult();
        if (result == null) {
            throw new NoAnswerException("the model returned nothing");
        }
        // At the tool-call limit Spring AI does not throw. It returns its own error text as the answer.
        if (ToolCallLimitExceededException.FINISH_REASON.equals(result.getMetadata().getFinishReason())) {
            throw new NoAnswerException("the model made too many tool calls");
        }
        String answer = result.getOutput().getText();
        if (answer == null || answer.isBlank()) {
            throw new NoAnswerException("the model returned an empty answer");
        }
        return answer;
    }

    public static class NoAnswerException extends RuntimeException {

        public NoAnswerException(String reason) {
            super(reason);
        }
    }
}
