package io.github.akjkhatri.paymenttriage.payment;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Transaction IDs look like TX-1001. */
public final class TransactionIds {

    private static final Pattern FORMAT = Pattern.compile("TX-[0-9]{1,12}");

    private TransactionIds() {
    }

    /** Fixes case and outer spaces, which models and people often get wrong. Empty if it is not an ID. */
    public static Optional<String> parse(String text) {
        return Optional.ofNullable(text)
                .map(id -> id.strip().toUpperCase(Locale.ROOT))
                .filter(id -> FORMAT.matcher(id).matches());
    }
}
