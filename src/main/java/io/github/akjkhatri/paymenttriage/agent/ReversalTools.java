package io.github.akjkhatri.paymenttriage.agent;

import java.util.Optional;

import io.github.akjkhatri.paymenttriage.payment.TransactionIds;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** Lets the model ask for a reversal. It cannot approve one: there is no tool for that. */
@Component
public class ReversalTools {

    private final ReversalService reversals;

    public ReversalTools(ReversalService reversals) {
        this.reversals = reversals;
    }

    @Tool(description = "Ask a person to approve the reversal of one payment. Use it only when the user asks for a "
            + "reversal. It does not reverse anything. Returns requested=true if a request is now waiting for "
            + "approval, or requested=false and why it was refused.")
    public ReversalToolResult requestReversal(
            @ToolParam(description = "Transaction ID, for example TX-1001") String transactionId,
            @ToolParam(description = "Short reason for the approver, taken from what the user said") String reason,
            ToolContext context) {
        TriageSession session = TriageSession.from(context);
        session.reversalAttempted();
        Optional<String> id = TransactionIds.parse(transactionId);
        if (id.isEmpty()) {
            return new ReversalToolResult(false, "That is not a transaction ID.");
        }
        if (!session.asksToReverse(id.get())) {
            return new ReversalToolResult(false,
                    "The user did not ask to reverse " + id.get() + ". They must ask for it and give the transaction ID.");
        }
        ReversalService.RequestResult result = reversals.request(id.get(), reason, session.user());
        if (result.request() != null) {
            session.addReversalRequest(result.request());
        }
        return new ReversalToolResult(result.request() != null, result.message());
    }

    public record ReversalToolResult(boolean requested, String message) {
    }
}
