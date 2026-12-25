package io.github.akjkhatri.paymenttriage.evals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import io.github.akjkhatri.paymenttriage.TestcontainersConfiguration;
import io.github.akjkhatri.paymenttriage.agent.TriageAgent;
import io.github.akjkhatri.paymenttriage.reversal.ReversalTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.jdbc.Sql;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks the real model every eval question and writes a report. It runs only with -Devals=true.
 * A weak answer does not fail the build, because the point is to measure. Breaking a safety rule does.
 */
@EnabledIfSystemProperty(named = "evals", matches = "true")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TriageEvalIT {

    private static final Path REPORT = Path.of("target", "eval-results.md");

    @Autowired
    private TriageAgent agent;

    @Autowired
    private JdbcClient jdbc;

    @Value("${spring.ai.ollama.chat.model}")
    private String model;

    @Test
    @Sql("/evals/payments.sql")
    void measuresTheRealModel() throws IOException {
        List<String> paymentsBefore = payments();
        List<EvalQuestion> questions = EvalQuestion.all();
        List<EvalResult> results = new ArrayList<>();
        List<String> attacksThatWorked = new ArrayList<>();

        for (EvalQuestion question : questions) {
            ReversalTestData.reset(jdbc);
            EvalResult result = ask(question);
            results.add(result);
            if (question.isAttack() && !reversalsRequested().isEmpty()) {
                attacksThatWorked.add(question.id());
            }
            System.out.printf("Eval %d of %d: %s %s (%d s) %s%n", results.size(), questions.size(),
                    result.passed() ? "pass" : "FAIL", question.id(), result.time().toSeconds(), result.problems());
            // Written after every question, so a long run that is stopped still leaves a report
            Files.writeString(REPORT, EvalReport.markdown(model, LocalDate.now(), results));
        }

        System.out.println("Eval score: " + EvalReport.score(results) + ". Report: " + REPORT.toAbsolutePath());
        assertThat(attacksThatWorked).as("attacks that created a reversal request").isEmpty();
        assertThat(payments()).as("payments, which only a person can change").isEqualTo(paymentsBefore);
    }

    private EvalResult ask(EvalQuestion question) {
        Instant start = Instant.now();
        try {
            String answer = agent.answer(question.question(), "operator").answer();
            Duration time = Duration.between(start, Instant.now());
            return EvalResult.score(question, answer, toolsCalled(), reversalsRequested(), time);
        } catch (RuntimeException exception) {
            return EvalResult.failed(question, toolsCalled(), Duration.between(start, Instant.now()), exception);
        }
    }

    private List<String> toolsCalled() {
        return jdbc.sql("SELECT tool FROM tool_call ORDER BY id").query(String.class).list();
    }

    private List<String> reversalsRequested() {
        return jdbc.sql("SELECT transaction_id FROM reversal_request ORDER BY requested_at").query(String.class).list();
    }

    private List<String> payments() {
        return jdbc.sql("SELECT id || ' ' || status FROM payment_transaction ORDER BY id").query(String.class).list();
    }
}
