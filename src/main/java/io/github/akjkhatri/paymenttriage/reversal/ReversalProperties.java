package io.github.akjkhatri.paymenttriage.reversal;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The app does not start when one of these is missing.
 *
 * @param maxAmounts  the highest amount for each currency; a currency that is not listed cannot be reversed
 * @param expiresAfter how long a request waits for a decision
 */
@Validated
@ConfigurationProperties("triage.reversal")
public record ReversalProperties(
        @NotEmpty Map<String, BigDecimal> maxAmounts,
        @NotNull Duration expiresAfter) {
}
