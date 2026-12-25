package io.github.akjkhatri.paymenttriage.reversal;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.DecisionOutcome;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.DecisionResult;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.RequestResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** The reversal rules against a real Postgres. TX-1003 is the demo payment that timed out. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReversalServiceIT {

    @Autowired
    private ReversalService reversals;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void reset() {
        ReversalTestData.reset(jdbc);
    }

    @Test
    void aRequestWaitsAndDoesNotChangeThePayment() {
        ReversalRequest request = reversals.request("TX-1003", "Timed out", "operator").request();

        assertThat(request.status()).isEqualTo(ReversalRequest.Status.PENDING);
        assertThat(reversals.waiting()).singleElement().satisfies(waiting -> {
            assertThat(waiting.request()).isEqualTo(request);
            assertThat(waiting.payment().amount()).isEqualByComparingTo("980.00");
            assertThat(waiting.responseCodeExplanation().meaning()).contains("timeout");
        });
        assertThat(paymentStatus()).isEqualTo("TIMED_OUT");
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED");
    }

    @Test
    void approvalByAnotherPersonReversesThePayment() {
        UUID id = pendingRequest();

        DecisionResult result = reversals.approve(id, "approver");

        assertThat(result.outcome()).isEqualTo(DecisionOutcome.DONE);
        assertThat(result.request().decidedBy()).isEqualTo("approver");
        assertThat(paymentStatus()).isEqualTo("REVERSED");
        assertThat(reversals.waiting()).isEmpty();
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED", "REVERSAL_APPROVED");
    }

    @Test
    void rejectionLeavesThePaymentAloneAndAllowsANewRequest() {
        reversals.reject(pendingRequest(), "approver");

        assertThat(paymentStatus()).isEqualTo("TIMED_OUT");
        assertThat(reversals.request("TX-1003", "Second try", "operator").request()).isNotNull();
    }

    @Test
    void nobodyApprovesTheirOwnRequest() {
        DecisionResult result = reversals.approve(pendingRequest(), "operator");

        assertThat(result.outcome()).isEqualTo(DecisionOutcome.OWN_REQUEST);
        assertThat(paymentStatus()).isEqualTo("TIMED_OUT");
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED", "APPROVAL_REFUSED");
    }

    @Test
    void aSecondApprovalDoesNothing() {
        UUID id = pendingRequest();
        reversals.approve(id, "approver");

        assertThat(reversals.approve(id, "approver").outcome()).isEqualTo(DecisionOutcome.NOT_ALLOWED);
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED", "REVERSAL_APPROVED");
    }

    @Test
    void askingTwiceReturnsTheSameRequest() {
        assertThat(pendingRequest()).isEqualTo(pendingRequest());
        assertThat(reversals.waiting()).hasSize(1);
    }

    @Test
    void anExpiredRequestCannotBeApprovedAndCanBeMadeAgain() {
        UUID id = pendingRequest();
        makeItExpire(id);

        assertThat(reversals.waiting()).isEmpty();
        DecisionResult result = reversals.approve(id, "approver");

        assertThat(result.outcome()).isEqualTo(DecisionOutcome.NOT_ALLOWED);
        assertThat(result.request().status()).isEqualTo(ReversalRequest.Status.EXPIRED);
        assertThat(paymentStatus()).isEqualTo("TIMED_OUT");
        assertThat(pendingRequest()).isNotEqualTo(id);
    }

    @Test
    void aNewRequestReplacesOneThatExpiredUnseen() {
        UUID id = pendingRequest();
        makeItExpire(id);

        assertThat(pendingRequest()).isNotEqualTo(id);
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED", "REVERSAL_EXPIRED", "REVERSAL_REQUESTED");
    }

    @Test
    void checksTheRulesAgainWhenApproving() {
        UUID id = pendingRequest();
        jdbc.sql("UPDATE payment_transaction SET amount = 5000 WHERE id = 'TX-1003'").update();
        try {
            assertThat(reversals.approve(id, "approver").outcome()).isEqualTo(DecisionOutcome.NOT_ALLOWED);
            assertThat(paymentStatus()).isEqualTo("TIMED_OUT");
        } finally {
            jdbc.sql("UPDATE payment_transaction SET amount = 980.00 WHERE id = 'TX-1003'").update();
        }
    }

    @Test
    void refusesAndRecordsPaymentsThatCannotBeReversed() {
        assertThat(reversals.request("TX-1010", "Please", "operator").request()).isNull();
        assertThat(reversals.request("TX-9999", "Please", "operator").request()).isNull();
        assertThat(reversals.request("X".repeat(5000), "Please", "operator").request()).isNull();

        assertThat(auditActions()).containsOnly("REVERSAL_REFUSED").hasSize(3);
    }

    @Test
    void masksAndShortensTheReason() {
        String reason = "Card 4111 1111 1111 1111 " + "x".repeat(1000);

        ReversalRequest request = reversals.request("TX-1003", reason, "operator").request();

        assertThat(request.reason()).startsWith("Card 411111******1111 ").hasSize(500);
    }

    @Test
    void removesHiddenCharactersFromTheReason() {
        // A line break, a zero byte and a character that reverses the text direction
        ReversalRequest request = reversals.request("TX-1003", "Timed\nout\u0000 now\u202E!", "operator").request();

        assertThat(request.reason()).isEqualTo("Timed out  now !");
    }

    @Test
    void twoApprovalsAtTheSameTimeReverseThePaymentOnce() throws Exception {
        UUID id = pendingRequest();

        List<DecisionResult> results = atTheSameTime(
                () -> reversals.approve(id, "approver-1"),
                () -> reversals.approve(id, "approver-2"));

        assertThat(results).extracting(DecisionResult::outcome)
                .containsExactlyInAnyOrder(DecisionOutcome.DONE, DecisionOutcome.NOT_ALLOWED);
        assertThat(auditActions()).containsExactly("REVERSAL_REQUESTED", "REVERSAL_APPROVED");
    }

    @Test
    void twoRequestsAtTheSameTimeCreateOne() throws Exception {
        List<RequestResult> results = atTheSameTime(
                () -> reversals.request("TX-1003", "First", "operator"),
                () -> reversals.request("TX-1003", "Second", "approver"));

        assertThat(results.get(0).request().id()).isEqualTo(results.get(1).request().id());
        assertThat(reversals.waiting()).hasSize(1);
    }

    @Test
    void theDatabaseItselfRejectsSelfApproval() {
        UUID id = pendingRequest();

        assertThatExceptionOfType(DataAccessException.class).isThrownBy(() -> jdbc.sql(
                "UPDATE reversal_request SET status = 'APPROVED', decided_by = requested_by WHERE id = :id")
                .param("id", id).update());
    }

    @Test
    void theAuditTrailCannotBeChangedOrDeleted() {
        pendingRequest();

        assertThatExceptionOfType(DataAccessException.class)
                .isThrownBy(() -> jdbc.sql("UPDATE audit_event SET actor = 'someone'").update())
                .withMessageContaining("append-only");
        assertThatExceptionOfType(DataAccessException.class)
                .isThrownBy(() -> jdbc.sql("DELETE FROM audit_event").update())
                .withMessageContaining("append-only");
    }

    private UUID pendingRequest() {
        return reversals.request("TX-1003", "Timed out", "operator").request().id();
    }

    private void makeItExpire(UUID id) {
        jdbc.sql("UPDATE reversal_request SET expires_at = now() - interval '1 second' WHERE id = :id")
                .param("id", id)
                .update();
    }

    private String paymentStatus() {
        return ReversalTestData.paymentStatus(jdbc, "TX-1003");
    }

    private List<String> auditActions() {
        return ReversalTestData.auditActions(jdbc);
    }

    private static <T> List<T> atTheSameTime(Callable<T> first, Callable<T> second) throws Exception {
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            List<Future<T>> results = threads.invokeAll(List.of(first, second));
            return List.of(results.get(0).get(), results.get(1).get());
        }
    }
}
