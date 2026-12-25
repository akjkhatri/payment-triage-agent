package io.github.akjkhatri.paymenttriage.payment;

import java.util.Map;
import java.util.Optional;

/**
 * Common ISO 8583 response codes (data element 39). Card networks and issuers can differ,
 * so check these against the specification you work with. The next steps are general advice.
 */
public final class ResponseCodes {

    private static final Map<String, Explanation> CODES = Map.ofEntries(
            code("00", "Approved", "No action needed."),
            code("05", "Do not honour: the issuer declined without giving a reason",
                    "Ask the customer to contact their bank or use another card."),
            code("12", "Invalid transaction", "Check the transaction type and the terminal or merchant setup."),
            code("13", "Invalid amount", "Check the amount and currency that were sent."),
            code("14", "Invalid card number", "Ask the customer to check the card number and enter it again."),
            code("30", "Format error in the message", "Send the message to technical support to check its fields."),
            code("41", "Card reported lost", "Do not retry. Follow your fraud procedure."),
            code("43", "Card reported stolen", "Do not retry. Follow your fraud procedure."),
            code("51", "Insufficient funds", "Ask the customer to use another card or try again once funds are available."),
            code("54", "Expired card", "Ask the customer to use a card that has not expired."),
            code("55", "Incorrect PIN", "Ask the customer to try again with the correct PIN."),
            code("57", "Transaction not permitted to the cardholder",
                    "Ask the customer to contact their bank or use another card."),
            code("61", "Exceeds the withdrawal or spending amount limit",
                    "Ask the customer to try a smaller amount or ask their bank about the limit."),
            code("65", "Exceeds the number of transactions allowed",
                    "Ask the customer to wait or contact their bank about the limit."),
            code("68", "Response received too late (timeout)",
                    "Check with the issuer whether the money was taken before retrying or reversing."),
            code("91", "Issuer or switch not available", "Try again later and check for an outage at the issuer."),
            code("94", "Duplicate transmission", "Find the original transaction before doing anything else."),
            code("96", "System malfunction", "Try again later. If it keeps failing, send it to technical support."));

    private ResponseCodes() {
    }

    public static Optional<Explanation> explain(String code) {
        return Optional.ofNullable(CODES.get(code));
    }

    private static Map.Entry<String, Explanation> code(String code, String meaning, String nextStep) {
        return Map.entry(code, new Explanation(meaning, nextStep));
    }

    public record Explanation(String meaning, String suggestedNextStep) {
    }
}
