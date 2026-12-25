package io.github.akjkhatri.paymenttriage.reversal;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import io.github.akjkhatri.paymenttriage.reversal.ReversalService.DecisionResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For people with the APPROVER role only. The AI model has no way to call this. */
@RestController
@RequestMapping("/api/reversals")
public class ReversalController {

    private final ReversalService reversals;

    public ReversalController(ReversalService reversals) {
        this.reversals = reversals;
    }

    @GetMapping
    public List<ReversalService.WaitingRequest> waiting() {
        return reversals.waiting();
    }

    @PostMapping("/{id}/decision")
    public ReversalRequest decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest body, Principal user) {
        DecisionResult result = switch (body.decision()) {
            case APPROVE -> reversals.approve(id, user.getName());
            case REJECT -> reversals.reject(id, user.getName());
        };
        return switch (result.outcome()) {
            case DONE -> result.request();
            case NOT_FOUND -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, result.message());
            case OWN_REQUEST -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, result.message());
            case NOT_ALLOWED -> throw new ResponseStatusException(HttpStatus.CONFLICT, result.message());
        };
    }

    public enum Decision {
        APPROVE, REJECT
    }

    public record DecisionRequest(@NotNull Decision decision) {
    }
}
