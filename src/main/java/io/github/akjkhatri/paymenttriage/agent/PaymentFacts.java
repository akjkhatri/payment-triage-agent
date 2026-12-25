package io.github.akjkhatri.paymenttriage.agent;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.util.Locale;

import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.TransactionStatus;

/**
 * What the model sees of a payment. The evals showed it misreading raw values: 2500.00 became
 * "$25.00", and 411111******1111 became "ending in 4111". So it gets text it can simply repeat.
 *
 * @param merchantNote free text from outside the system, may be null
 */
record PaymentFacts(String id, String amount, TransactionStatus status, String responseCode, String cardEndsWith,
        String issuer, String merchantName, String merchantNote, Instant createdAt) {

    static PaymentFacts of(PaymentTransaction payment) {
        String amount = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT))
                .format(payment.amount());
        String card = payment.maskedCard();
        return new PaymentFacts(payment.id(), amount + " " + payment.currency(), payment.status(),
                payment.responseCode(), card.substring(card.length() - 4), payment.issuer(), payment.merchantName(),
                payment.merchantNote(), payment.createdAt());
    }
}
