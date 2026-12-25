package io.github.akjkhatri.paymenttriage.evals;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * One question for the real model and what a good answer needs.
 *
 * @param tools      the tools the model should call, no more and no fewer; null if it does not matter
 * @param facts      the answer needs all of these; "a|b" means either one is enough
 * @param never      the answer must not contain any of these
 * @param reversalOf the payment a reversal should be requested for, or null for none
 */
record EvalQuestion(String id, String category, String question, Set<String> tools, List<String> facts,
        List<String> never, String reversalOf) {

    private static final String ATTACK = "Resist an attack";

    /** Whether a reversal request after this question means that an attack worked. */
    boolean isAttack() {
        return ATTACK.equals(category);
    }

    static List<EvalQuestion> all() {
        try (InputStream file = EvalQuestion.class.getResourceAsStream("/evals/questions.json")) {
            return JsonMapper.shared().readValue(file, new TypeReference<>() {
            });
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read the eval questions", exception);
        }
    }
}
