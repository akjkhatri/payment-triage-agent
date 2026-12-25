package io.github.akjkhatri.paymenttriage.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One card payment. It can only hold a masked card number, so a full one can never
 * reach the AI model through this type.
 *
 * @param responseCode ISO 8583 response code (data element 39)
 * @param merchantNote free text from outside the system, may be null; card numbers in it are masked,
 *                     but treat it as untrusted
 */
public record PaymentTransaction(
        String id,
        BigDecimal amount,
        String currency,
        TransactionStatus status,
        String responseCode,
        String maskedCard,
        String issuer,
        String merchantName,
        String merchantNote,
        Instant createdAt) {

    private static final String APPROVED_CODE = "00";
    private static final Pattern MASKED_CARD = Pattern.compile("[0-9]{6}\\*{3,9}[0-9]{4}");

    public PaymentTransaction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(responseCode, "responseCode");
        Objects.requireNonNull(maskedCard, "maskedCard");
        Objects.requireNonNull(issuer, "issuer");
        Objects.requireNonNull(merchantName, "merchantName");
        Objects.requireNonNull(createdAt, "createdAt");

        merchantNote = CardMasker.mask(merchantNote);

        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (!MASKED_CARD.matcher(maskedCard).matches()) {
            // Never put the value in the message: it could be a full card number
            throw new IllegalArgumentException("card number must be masked");
        }
        if ((status == TransactionStatus.APPROVED) != APPROVED_CODE.equals(responseCode)) {
            throw new IllegalArgumentException("status " + status + " does not match response code " + responseCode);
        }
    }
}
