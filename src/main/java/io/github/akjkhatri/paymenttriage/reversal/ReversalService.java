package io.github.akjkhatri.paymenttriage.reversal;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.github.akjkhatri.paymenttriage.payment.CardMasker;
import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.ResponseCodes;
import io.github.akjkhatri.paymenttriage.payment.TransactionRepository;
import io.github.akjkhatri.paymenttriage.reversal.ReversalRepository.AuditAction;
import io.github.akjkhatri.paymenttriage.reversal.ReversalRequest.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asking for a reversal and carrying it out are separate. The model can only reach
 * {@link #request}; {@link #approve} and {@link #reject} are called by a person over HTTP.
 *
 * <p>Every method locks the payment first, so two people acting at once are handled one after
 * the other. Refusals are returned, not thrown, because an exception would roll back the audit record.
 */
@Service
public class ReversalService {

    private static final int MAX_TEXT = 500;

    private final TransactionRepository transactions;
    private final ReversalRepository reversals;
    private final ReversalPolicy policy;
    private final ReversalProperties properties;

    ReversalService(TransactionRepository transactions, ReversalRepository reversals, ReversalPolicy policy,
            ReversalProperties properties) {
        this.transactions = transactions;
        this.reversals = reversals;
        this.policy = policy;
        this.properties = properties;
    }

    /** Creates a request that waits for a person. It never changes the payment. */
    @Transactional
    public RequestResult request(String transactionId, String reason, String requestedBy) {
        Instant now = now();
        Optional<PaymentTransaction> payment = transactions.findByIdForUpdate(transactionId);
        if (payment.isEmpty()) {
            return refuse(now, requestedBy, transactionId, "There is no such payment.");
        }
        Optional<String> refusal = policy.refusalReason(payment.get());
        if (refusal.isPresent()) {
            return refuse(now, requestedBy, transactionId, refusal.get());
        }
        Optional<ReversalRequest> pending = reversals.findPending(transactionId);
        if (pending.isPresent()) {
            if (pending.get().expiresAt().isAfter(now)) {
                return new RequestResult(pending.get(), "A request for this payment is already waiting for approval.");
            }
            expire(pending.get(), now);
        }
        ReversalRequest request = new ReversalRequest(UUID.randomUUID(), transactionId, clean(reason), Status.PENDING,
                requestedBy, now, now.plus(properties.expiresAfter()), null, null);
        reversals.insert(request);
        reversals.audit(now, requestedBy, AuditAction.REVERSAL_REQUESTED, transactionId, request.id(), request.reason());
        return new RequestResult(request, "The request is waiting for a person to approve it.");
    }

    @Transactional(readOnly = true)
    public List<WaitingRequest> waiting() {
        return reversals.findWaiting(now()).stream()
                .map(request -> {
                    PaymentTransaction payment = transactions.findById(request.transactionId()).orElseThrow();
                    return new WaitingRequest(request, payment,
                            ResponseCodes.explain(payment.responseCode()).orElse(null));
                })
                .toList();
    }

    /** Reverses the payment. This demo only updates the database; it sends nothing to a card network. */
    @Transactional
    public DecisionResult approve(UUID requestId, String approver) {
        return decide(requestId, approver, (request, payment, now) -> {
            if (!policy.mayApprove(request, approver)) {
                return refuseApproval(request, approver, now, DecisionOutcome.OWN_REQUEST,
                        "You cannot approve your own request.");
            }
            // The payment may have changed since the request was made
            Optional<String> refusal = policy.refusalReason(payment);
            if (refusal.isPresent()) {
                return refuseApproval(request, approver, now, DecisionOutcome.NOT_ALLOWED, refusal.get());
            }
            transactions.markReversed(payment.id());
            return close(request, Status.APPROVED, AuditAction.REVERSAL_APPROVED, approver, now);
        });
    }

    /** Unlike approving, people may reject their own request, for example to withdraw it. */
    @Transactional
    public DecisionResult reject(UUID requestId, String approver) {
        return decide(requestId, approver, (request, payment, now) ->
                close(request, Status.REJECTED, AuditAction.REVERSAL_REJECTED, approver, now));
    }

    private DecisionResult decide(UUID requestId, String approver, Decision decision) {
        Optional<ReversalRequest> found = reversals.findById(requestId);
        if (found.isEmpty()) {
            return new DecisionResult(DecisionOutcome.NOT_FOUND, null, "There is no such request.");
        }
        PaymentTransaction payment = transactions.findByIdForUpdate(found.get().transactionId()).orElseThrow();
        // Read it again: someone may have decided while this call waited for the lock
        ReversalRequest request = reversals.findById(requestId).orElseThrow();
        Instant now = now();
        if (request.status() != Status.PENDING) {
            return new DecisionResult(DecisionOutcome.NOT_ALLOWED, request,
                    "This request is already " + request.status() + ".");
        }
        if (!request.expiresAt().isAfter(now)) {
            expire(request, now);
            return new DecisionResult(DecisionOutcome.NOT_ALLOWED, reversals.findById(requestId).orElseThrow(),
                    "This request has expired.");
        }
        return decision.apply(request, payment, now);
    }

    private DecisionResult close(ReversalRequest request, Status status, AuditAction action, String by, Instant now) {
        reversals.close(request.id(), status, by, now);
        reversals.audit(now, by, action, request.transactionId(), request.id(), null);
        return new DecisionResult(DecisionOutcome.DONE, reversals.findById(request.id()).orElseThrow(),
                "The request is now " + status + ".");
    }

    private RequestResult refuse(Instant now, String requestedBy, String transactionId, String why) {
        reversals.audit(now, requestedBy, AuditAction.REVERSAL_REFUSED, clean(transactionId, 100), null, why);
        return new RequestResult(null, why);
    }

    private DecisionResult refuseApproval(ReversalRequest request, String approver, Instant now,
            DecisionOutcome outcome, String why) {
        reversals.audit(now, approver, AuditAction.APPROVAL_REFUSED, request.transactionId(), request.id(), why);
        return new DecisionResult(outcome, request, why);
    }

    private void expire(ReversalRequest request, Instant now) {
        reversals.close(request.id(), Status.EXPIRED, null, now);
        reversals.audit(now, "system", AuditAction.REVERSAL_EXPIRED, request.transactionId(), request.id(), null);
    }

    private static String clean(String reason) {
        return reason == null || reason.isBlank() ? "No reason given" : clean(reason.strip(), MAX_TEXT);
    }

    private static String clean(String text, int maxLength) {
        // One line of plain text: control characters could hide or fake what an approver reads
        String masked = CardMasker.mask(text).replaceAll("\\p{C}+", " ");
        return masked.length() <= maxLength ? masked : masked.substring(0, maxLength);
    }

    /** Postgres keeps microseconds, so anything finer would not survive a round trip. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @FunctionalInterface
    private interface Decision {
        DecisionResult apply(ReversalRequest request, PaymentTransaction payment, Instant now);
    }

    /**
     * What an approver needs to decide. The payment comes from the database, so they do not
     * have to trust the reason, which the AI model wrote.
     *
     * @param responseCodeExplanation null when the code is not in our list
     */
    public record WaitingRequest(ReversalRequest request, PaymentTransaction payment,
            ResponseCodes.Explanation responseCodeExplanation) {
    }

    /** @param request null when it was refused */
    public record RequestResult(ReversalRequest request, String message) {
    }

    public enum DecisionOutcome {
        DONE, NOT_FOUND, OWN_REQUEST, NOT_ALLOWED
    }

    /** @param request null when it was not found */
    public record DecisionResult(DecisionOutcome outcome, ReversalRequest request, String message) {
    }
}
