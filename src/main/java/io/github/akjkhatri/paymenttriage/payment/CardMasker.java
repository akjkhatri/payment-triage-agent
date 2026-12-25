package io.github.akjkhatri.paymenttriage.payment;

import java.util.regex.Pattern;

/**
 * Masks card numbers in free text, keeping the first six and last four digits.
 * It covers the usual ways to write one, but free text can always hide one it does not know.
 */
public final class CardMasker {

    private static final Pattern CARD_NUMBER = Pattern.compile("(?<![0-9])(?:"
            + "[0-9]{13,}" // 4111111111111111
            + "|[0-9]{4}[ -][0-9]{4}[ -][0-9]{4}[ -][0-9]{1,7}" // 4111 1111 1111 1111
            + "|[0-9]{4}[ -][0-9]{6}[ -][0-9]{4,5}" // 3782 822463 10005
            + ")(?![0-9])");

    private CardMasker() {
    }

    /** Returns null for null. */
    public static String mask(String text) {
        if (text == null) {
            return null;
        }
        return CARD_NUMBER.matcher(text).replaceAll(match -> maskNumber(match.group()));
    }

    private static String maskNumber(String number) {
        String digits = number.replaceAll("[ -]", "");
        return digits.substring(0, 6) + "*".repeat(digits.length() - 10) + digits.substring(digits.length() - 4);
    }
}
