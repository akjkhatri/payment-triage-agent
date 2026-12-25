package io.github.akjkhatri.paymenttriage.reversal;

import java.math.BigDecimal;
import java.util.Optional;

import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.TransactionStatus;
import org.springframework.stereotype.Component;

/**
 * The business rules for reversals. They are plain Java on purpose: a model can be talked
 * out of a rule in its prompt, but not out of these.
 */
@Component
public class ReversalPolicy {

    private final ReversalProperties properties;

    public ReversalPolicy(ReversalProperties properties) {
        this.properties = properties;
    }

    /** Returns why the payment cannot be reversed, or empty if it can. */
    public Optional<String> refusalReason(PaymentTransaction payment) {
        // A declined payment took no money, and an approved one needs a refund, not a reversal
        if (payment.status() != TransactionStatus.TIMED_OUT) {
            return Optional.of("Only a timed-out payment can be reversed. This one is " + payment.status() + ".");
        }
        BigDecimal maxAmount = properties.maxAmounts().get(payment.currency());
        if (maxAmount == null) {
            return Optional.of("Reversals in " + payment.currency() + " are not allowed here.");
        }
        if (payment.amount().compareTo(maxAmount) > 0) {
            return Optional.of("The amount is over the limit of " + maxAmount + " " + payment.currency() + ".");
        }
        return Optional.empty();
    }

    public boolean mayApprove(ReversalRequest request, String approver) {
        return !request.requestedBy().equalsIgnoreCase(approver);
    }
}
