package io.github.akjkhatri.paymenttriage.agent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;

@RestController
@RequestMapping("/api/triage")
public class TriageController {

    private static final Logger log = LoggerFactory.getLogger(TriageController.class);

    private final TriageAgent agent;

    public TriageController(TriageAgent agent) {
        this.agent = agent;
    }

    @PostMapping
    public TriageResponse triage(@Valid @RequestBody TriageRequest request) {
        return new TriageResponse(agent.answer(request.question()));
    }

    @ExceptionHandler
    ProblemDetail noUsableAnswer(TriageAgent.NoAnswerException exception) {
        log.warn("The agent gave no usable answer: {}", exception.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "The agent could not reach an answer. Try a more specific question.");
    }

    /** Covers a model that is not running, not downloaded, or slower than the time limit. */
    @ExceptionHandler({ResourceAccessException.class, TransientAiException.class, NonTransientAiException.class})
    ProblemDetail modelUnavailable(RuntimeException exception) {
        log.error("The AI model is not available", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The AI model is not available. Try again later.");
    }

    public record TriageRequest(@NotBlank @Size(max = 1000) String question) {
    }

    public record TriageResponse(String answer) {
    }
}
