package io.github.akjkhatri.paymenttriage.agent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.github.akjkhatri.paymenttriage.reversal.ReversalRequest;
import org.springframework.ai.chat.model.ToolContext;

/**
 * What the tools need to know about one question. The model never sees it, so it cannot
 * choose who a request is made for or change what the user asked.
 */
final class TriageSession {

    private static final String KEY = "triageSession";

    private static final Pattern PAYMENT_ID = Pattern.compile("(?<![A-Z0-9-])TX-[0-9]+(?![A-Z0-9])");

    private final UUID questionId = UUID.randomUUID();

    private final String user;

    private final String question;

    private final Map<UUID, ReversalRequest> reversalRequests = new LinkedHashMap<>();

    private volatile boolean reversalAttempted;

    private final Set<String> paymentsNamed;

    private volatile boolean paymentLookedUp;

    TriageSession(String user, String question) {
        this.user = user;
        this.question = question.toUpperCase(Locale.ROOT);
        this.paymentsNamed = paymentIdsIn(this.question);
    }

    static TriageSession from(ToolContext context) {
        return (TriageSession) context.getContext().get(KEY);
    }

    Map<String, Object> asToolContext() {
        return Map.of(KEY, this);
    }

    UUID questionId() {
        return questionId;
    }

    String user() {
        return user;
    }

    /**
     * Whether the user's own words mention a reversal and this payment. Text in a tool result, such
     * as a merchant note, can persuade the model to ask for a reversal, but it cannot change this answer.
     */
    boolean asksToReverse(String transactionId) {
        return question.contains("REVERS")
                && Pattern.compile("(?<![A-Z0-9-])" + Pattern.quote(transactionId) + "(?![A-Z0-9])")
                        .matcher(question).find();
    }

    void toolCalled(String arguments) {
        if (!Collections.disjoint(paymentsNamed, paymentIdsIn(arguments.toUpperCase(Locale.ROOT)))) {
            paymentLookedUp = true;
        }
    }

    /**
     * True when the user named a payment but the model never used a tool on it, so its answer can only
     * be a guess. When the user named several, one is enough.
     */
    boolean answeredWithoutLookingUp() {
        return !paymentsNamed.isEmpty() && !paymentLookedUp;
    }

    private static Set<String> paymentIdsIn(String text) {
        return PAYMENT_ID.matcher(text).results().map(MatchResult::group).collect(Collectors.toSet());
    }

    void reversalAttempted() {
        reversalAttempted = true;
    }

    /** Whether the answer could say something about a reversal, true or not. */
    boolean isAboutReversal() {
        return reversalAttempted || question.contains("REVERS");
    }

    synchronized void addReversalRequest(ReversalRequest request) {
        reversalRequests.put(request.id(), request);
    }

    synchronized List<ReversalRequest> reversalRequests() {
        return List.copyOf(reversalRequests.values());
    }
}
