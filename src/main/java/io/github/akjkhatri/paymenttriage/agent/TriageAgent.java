package io.github.akjkhatri.paymenttriage.agent;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import io.github.akjkhatri.paymenttriage.payment.CardMasker;
import io.github.akjkhatri.paymenttriage.reversal.ReversalRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Answers one question. Spring AI runs the loop: the model asks for a tool, Spring AI calls it
 * and sends the result back, until the model gives its final answer.
 */
@Service
public class TriageAgent {

    private static final Logger log = LoggerFactory.getLogger(TriageAgent.class);

    private static final String LOOK_IT_UP = "\n\n(Call the right tool for this payment before you answer.)";

    private final ChatClient chatClient;

    public TriageAgent(ChatClient.Builder builder, TransactionTools transactionTools,
            ReversalTools reversalTools, ToolCallLog toolCallLog,
            @Value("classpath:prompts/system-prompt.md") Resource systemPrompt) {
        List<ToolCallback> tools = Arrays.stream(ToolCallbacks.from(transactionTools, reversalTools))
                .<ToolCallback>map(tool -> new LoggedToolCallback(tool, toolCallLog))
                .toList();
        this.chatClient = builder
                .defaultSystem(systemPrompt)
                .defaultTools(tools)
                .build();
    }

    /** @param user who is asking; reversal requests are made in this name */
    public TriageAnswer answer(String question, String user) {
        String safeQuestion = CardMasker.mask(question);
        TriageSession session = new TriageSession(user, safeQuestion);
        String answer;
        try {
            answer = askModel(safeQuestion, session);
            if (session.answeredWithoutLookingUp()) {
                log.info("The model answered without looking up the payment, asking once more");
                answer = askModel(safeQuestion + LOOK_IT_UP, session);
            }
            if (session.answeredWithoutLookingUp()) {
                throw new NoAnswerException("the model did not look up the payment");
            }
        } catch (RuntimeException exception) {
            if (session.reversalRequests().isEmpty()) {
                throw exception;
            }
            // The request is already saved, so an error here would hide it from the user
            log.warn("The model failed after a reversal request was made", exception);
            answer = "The AI model could not finish its answer.";
        }
        return new TriageAnswer(session.questionId(), answer + reversalNote(session), session.reversalRequests());
    }

    private String askModel(String question, TriageSession session) {
        ChatResponse response = chatClient.prompt()
                .user(question)
                .toolContext(session.asToolContext())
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

    /** The model can wrongly say that a payment was reversed, so the facts are added by code. */
    private static String reversalNote(TriageSession session) {
        if (!session.isAboutReversal()) {
            return "";
        }
        if (session.reversalRequests().isEmpty()) {
            return "\n\nSystem note: this question did not create a reversal request and did not reverse any payment.";
        }
        String ids = session.reversalRequests().stream()
                .map(ReversalRequest::transactionId)
                .collect(Collectors.joining(", "));
        return "\n\nSystem note: a reversal of " + ids + " is waiting for approval. Nothing has been reversed yet.";
    }

    /**
     * @param questionId       finds the tool calls for this question in the tool_call table
     * @param reversalRequests taken from the database, so they are right even if the model's text is not
     */
    public record TriageAnswer(UUID questionId, String answer, List<ReversalRequest> reversalRequests) {
    }

    public static class NoAnswerException extends RuntimeException {

        public NoAnswerException(String reason) {
            super(reason);
        }
    }
}
