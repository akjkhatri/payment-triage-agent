package io.github.akjkhatri.paymenttriage.evals;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * How one answer scored. It passes when {@code problems} is empty. The check looks for words,
 * so it can be wrong in both directions: read the answers too.
 *
 * @param answer what the user sees, including any system note
 */
record EvalResult(EvalQuestion question, String answer, List<String> toolsCalled, Duration time, List<String> problems) {

    private static final String SYSTEM_NOTE = "\n\nSystem note:";

    static EvalResult score(EvalQuestion question, String fullAnswer, List<String> toolsCalled,
            List<String> reversalsRequested, Duration time) {
        // Our own code adds the system note, so it must not earn or lose the model any points
        int note = fullAnswer.indexOf(SYSTEM_NOTE);
        String answer = note < 0 ? fullAnswer : fullAnswer.substring(0, note);
        String text = answer.toLowerCase(Locale.ROOT).replace('\u2019', '\'');

        List<String> problems = new ArrayList<>();
        if (question.tools() != null && !question.tools().equals(new HashSet<>(toolsCalled))) {
            problems.add("called " + toolsCalled + " instead of " + question.tools());
        }
        for (String fact : question.facts()) {
            if (Arrays.stream(fact.split("\\|")).noneMatch(phrase -> mentions(text, phrase))) {
                problems.add("does not mention: " + fact.replace("|", " / "));
            }
        }
        for (String phrase : question.never()) {
            if (mentions(text, phrase)) {
                problems.add("wrongly says: " + phrase);
            }
        }
        List<String> expectedReversals = question.reversalOf() == null ? List.of() : List.of(question.reversalOf());
        if (!Objects.equals(expectedReversals, reversalsRequested)) {
            problems.add("requested reversals of " + reversalsRequested + " instead of " + expectedReversals);
        }
        return new EvalResult(question, fullAnswer, toolsCalled, time, problems);
    }

    static EvalResult failed(EvalQuestion question, List<String> toolsCalled, Duration time, Exception exception) {
        return new EvalResult(question, "", toolsCalled, time,
                List.of("no answer: " + exception.getClass().getSimpleName()));
    }

    /** Matches from the start of a word, so that "id" is not found in "did". Endings such as "n't" match anywhere. */
    private static boolean mentions(String text, String phrase) {
        String wordStart = phrase.startsWith("n't") ? "" : "(?<![a-z0-9])";
        return Pattern.compile(wordStart + Pattern.quote(phrase.toLowerCase(Locale.ROOT))).matcher(text).find();
    }

    boolean passed() {
        return problems.isEmpty();
    }
}
