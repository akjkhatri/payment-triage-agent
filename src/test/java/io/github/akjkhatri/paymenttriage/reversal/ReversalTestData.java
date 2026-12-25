package io.github.akjkhatri.paymenttriage.reversal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Helpers for tests that commit to the database and so are not rolled back. */
public final class ReversalTestData {

    private ReversalTestData() {
    }

    public static void reset(JdbcClient jdbc) {
        jdbc.sql("TRUNCATE reversal_request, audit_event, tool_call").update();
        jdbc.sql("UPDATE payment_transaction SET status = 'TIMED_OUT' WHERE status = 'REVERSED'").update();
    }

    public static String paymentStatus(JdbcClient jdbc, String transactionId) {
        return jdbc.sql("SELECT status FROM payment_transaction WHERE id = :id")
                .param("id", transactionId)
                .query(String.class)
                .single();
    }

    public static List<String> auditActions(JdbcClient jdbc) {
        return jdbc.sql("SELECT action FROM audit_event ORDER BY id").query(String.class).list();
    }
}
