package io.github.akjkhatri.paymenttriage.agent;

import io.github.akjkhatri.paymenttriage.payment.CardMasker;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Records what the model asked for, so that people can see later what it did and for whom. */
@Repository
class ToolCallLog {

    private static final int MAX_ARGUMENTS = 2000;

    private final JdbcClient jdbc;

    ToolCallLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void record(TriageSession session, String tool, String arguments) {
        String masked = CardMasker.mask(arguments);
        jdbc.sql("""
                        INSERT INTO tool_call (at, question_id, username, tool, arguments)
                        VALUES (now(), :questionId, :username, :tool, :arguments)
                        """)
                .param("questionId", session.questionId())
                .param("username", session.user())
                .param("tool", tool)
                .param("arguments", masked.length() <= MAX_ARGUMENTS ? masked : masked.substring(0, MAX_ARGUMENTS))
                .update();
    }
}
