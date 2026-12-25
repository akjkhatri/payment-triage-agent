package io.github.akjkhatri.paymenttriage.payment;

import java.time.Instant;
import java.util.List;

/**
 * Other failed payments with the same response code, close in time to one payment.
 *
 * @param total      how many there are
 * @param sameIssuer how many of them are from the same issuer
 * @param examples   the closest ones, same issuer first; there can be more than these
 */
public record SimilarFailures(int total, int sameIssuer, List<Example> examples) {

    /** Leaves out the merchant note, because the model does not need that untrusted text here. */
    public record Example(String id, String issuer, String merchantName, Instant createdAt) {
    }
}
