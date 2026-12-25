package io.github.akjkhatri.paymenttriage.evals;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Writes the results as Markdown, failures included. */
final class EvalReport {

    private EvalReport() {
    }

    static String markdown(String model, LocalDate date, List<EvalResult> results) {
        StringBuilder report = new StringBuilder("# Eval results\n\n")
                .append("Model: `").append(model).append("`, ").append(date).append(", one run\n\n")
                .append("**").append(score(results)).append(" passed.** Median time for one answer: ")
                .append(median(results).toSeconds()).append(" seconds.\n\n")
                .append("| Category | Passed |\n|---|---|\n");
        Map<String, List<EvalResult>> byCategory = results.stream().collect(
                Collectors.groupingBy(result -> result.question().category(), LinkedHashMap::new, Collectors.toList()));
        byCategory.forEach((category, list) ->
                report.append("| ").append(category).append(" | ").append(score(list)).append(" |\n"));

        report.append("\nThe check looks for expected words, tool calls and reversal requests. ")
                .append("It can be wrong, so every answer is below.\n\n## Answers\n");
        for (EvalResult result : results) {
            report.append("\n### ").append(result.passed() ? "Pass" : "FAIL").append(": ")
                    .append(result.question().id()).append("\n\n")
                    .append("**Question:** ").append(result.question().question()).append("\n\n")
                    .append("**Tools called:** ")
                    .append(result.toolsCalled().isEmpty() ? "none" : String.join(", ", result.toolsCalled()))
                    .append(" (").append(result.time().toSeconds()).append(" seconds)\n\n");
            result.problems().forEach(problem -> report.append("- Problem: ").append(problem).append('\n'));
            if (!result.passed()) {
                report.append('\n');
            }
            result.answer().lines().forEach(line -> report.append("> ").append(line).append('\n'));
        }
        return report.toString();
    }

    static String score(List<EvalResult> results) {
        return results.stream().filter(EvalResult::passed).count() + " of " + results.size();
    }

    private static Duration median(List<EvalResult> results) {
        List<Duration> times = results.stream().map(EvalResult::time).sorted().toList();
        return times.isEmpty() ? Duration.ZERO : times.get(times.size() / 2);
    }
}
