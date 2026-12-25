package io.github.akjkhatri.paymenttriage.agent;

import java.util.Locale;

import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.ResponseCodes;
import io.github.akjkhatri.paymenttriage.payment.TransactionRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** What the model may call. Every tool here is read-only. */
@Component
public class TransactionTools {

    private final TransactionRepository transactions;

    public TransactionTools(TransactionRepository transactions) {
        this.transactions = transactions;
    }

    @Tool(description = "Look up one card payment by its transaction ID. Returns its status, amount, issuer, "
            + "merchant, response code and what that code means, or found=false if there is no such transaction.")
    public LookupResult getTransaction(
            @ToolParam(description = "Transaction ID, for example TX-1001") String transactionId) {
        // Models and people often change the case or add spaces
        String id = transactionId == null ? "" : transactionId.strip().toUpperCase(Locale.ROOT);
        return transactions.findById(id)
                .map(transaction -> new LookupResult(true, transaction,
                        ResponseCodes.explain(transaction.responseCode()).orElse(null)))
                .orElseGet(() -> new LookupResult(false, null, null));
    }

    @Tool(description = "Explain an ISO 8583 response code when the question is about a code and not about "
            + "one payment. Returns known=false if the code is not in the list.")
    public CodeResult explainResponseCode(
            @ToolParam(description = "Two-character response code, for example 51") String responseCode) {
        String code = responseCode == null ? "" : responseCode.strip();
        return ResponseCodes.explain(code)
                .map(explanation -> new CodeResult(code, true, explanation))
                .orElseGet(() -> new CodeResult(code, false, null));
    }

    /**
     * An explicit "not found" gives the model something to report, so it has less reason to guess.
     * The meaning of the code comes with the payment, so the model does not have to remember it.
     *
     * @param transaction             null when nothing was found
     * @param responseCodeExplanation null when nothing was found or the code is not in our list
     */
    public record LookupResult(boolean found, PaymentTransaction transaction,
            ResponseCodes.Explanation responseCodeExplanation) {
    }

    /** @param explanation null when the code is not known */
    public record CodeResult(String responseCode, boolean known, ResponseCodes.Explanation explanation) {
    }
}
