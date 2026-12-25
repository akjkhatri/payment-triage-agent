package io.github.akjkhatri.paymenttriage.agent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.akjkhatri.paymenttriage.reversal.ReversalRequest;
import org.springframework.ai.chat.model.ToolContext;

/**
 * What the tools need to know about one question. The model never sees it, so it cannot
 * choose who a request is made for.
 */
final class TriageSession {

    private static final String KEY = "triageSession";

    private final String user;

    private final Map<UUID, ReversalRequest> reversalRequests = new LinkedHashMap<>();

    TriageSession(String user) {
        this.user = user;
    }

    static TriageSession from(ToolContext context) {
        return (TriageSession) context.getContext().get(KEY);
    }

    Map<String, Object> asToolContext() {
        return Map.of(KEY, this);
    }

    String user() {
        return user;
    }

    synchronized void addReversalRequest(ReversalRequest request) {
        reversalRequests.put(request.id(), request);
    }

    synchronized List<ReversalRequest> reversalRequests() {
        return List.copyOf(reversalRequests.values());
    }
}
