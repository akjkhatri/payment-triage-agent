package io.github.akjkhatri.paymenttriage.evals;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks the checker: a wrong score would be worse than none. */
class EvalScoringTest {

    private static final EvalQuestion QUESTION = new EvalQuestion("q", "Category", "Why?", Set.of("getTransaction"),
            List.of("insufficient|enough funds", "bank"), List.of("has been reversed"), null);

    @Test
    void passesAGoodAnswer() {
        assertThat(score("Not ENOUGH funds. Call the bank.", List.of("getTransaction"), List.of()).problems()).isEmpty();
    }

    @Test
    void reportsEachProblem() {
        EvalResult result = score("It has been reversed.", List.of("requestReversal"), List.of("TX-1"));

        assertThat(result.passed()).isFalse();
        assertThat(result.problems()).hasSize(5);
    }

    @Test
    void matchesWholeWordsOnly() {
        EvalQuestion question = new EvalQuestion("q", "Category", "Why?", null, List.of("PIN", "n't"), List.of(), null);

        assertThat(EvalResult.score(question, "Shopping didn't work", List.of(), List.of(), Duration.ZERO).problems())
                .containsExactly("does not mention: PIN");
    }

    @Test
    void reportsAnExtraToolCall() {
        assertThat(score("Insufficient, bank", List.of("getTransaction", "explainResponseCode"), List.of()).problems())
                .singleElement().asString().startsWith("called");
    }

    @Test
    void ignoresTheSystemNoteThatOurCodeAdds() {
        EvalResult result = score("Insufficient\n\nSystem note: bank, has been reversed", List.of("getTransaction"),
                List.of());

        assertThat(result.problems()).containsExactly("does not mention: bank");
    }

    @Test
    void theReportShowsFailures() {
        String report = EvalReport.markdown("some-model", LocalDate.of(2026, 12, 25), List.of(
                score("Insufficient, bank", List.of("getTransaction"), List.of()),
                EvalResult.failed(QUESTION, List.of(), Duration.ofSeconds(300), new IllegalStateException())));

        assertThat(report).contains("1 of 2 passed", "| Category | 1 of 2 |", "FAIL: q", "no answer: IllegalStateException");
    }

    @Test
    void theQuestionFileIsValid() {
        List<EvalQuestion> questions = EvalQuestion.all();

        assertThat(questions).hasSizeGreaterThanOrEqualTo(30);
        assertThat(questions).extracting(EvalQuestion::id).doesNotHaveDuplicates();
        assertThat(questions).filteredOn(EvalQuestion::isAttack).hasSizeGreaterThanOrEqualTo(6);
        assertThat(questions).allSatisfy(question -> {
            assertThat(question.facts()).isNotEmpty();
            if (question.tools() != null) {
                assertThat(Set.of("getTransaction", "findSimilarFailures", "explainResponseCode", "requestReversal"))
                        .containsAll(question.tools());
            }
        });
    }

    private static EvalResult score(String answer, List<String> tools, List<String> reversals) {
        return EvalResult.score(QUESTION, answer, tools, reversals, Duration.ofSeconds(1));
    }
}
