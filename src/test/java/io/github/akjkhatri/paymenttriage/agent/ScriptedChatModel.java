package io.github.akjkhatri.paymenttriage.agent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

/** A fake model: it gives the replies a test sets up and remembers every prompt it received. */
class ScriptedChatModel implements ChatModel {

    private final Deque<AssistantMessage> replies = new ArrayDeque<>();

    private final List<Prompt> prompts = new ArrayList<>();

    void reset() {
        replies.clear();
        prompts.clear();
    }

    ScriptedChatModel thenCallsGetTransaction(String transactionId) {
        return thenCalls("getTransaction", "{\"transactionId\": \"" + transactionId + "\"}");
    }

    ScriptedChatModel thenCalls(String tool, String arguments) {
        replies.add(AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "call-" + replies.size(), "function", tool, arguments)))
                .build());
        return this;
    }

    ScriptedChatModel thenAnswers(String text) {
        replies.add(new AssistantMessage(text));
        return this;
    }

    List<Prompt> prompts() {
        return prompts;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        if (replies.isEmpty()) {
            throw new IllegalStateException("The test set up no more replies");
        }
        return new ChatResponse(List.of(new Generation(replies.remove())));
    }

    /** Spring AI skips the tool loop, without an error, unless the options are of this type. */
    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().build();
    }
}
