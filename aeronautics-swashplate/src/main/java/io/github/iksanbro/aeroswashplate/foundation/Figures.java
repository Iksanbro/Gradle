package io.github.iksanbro.aeroswashplate.foundation;

import java.util.Locale;

/**
 * The numbers in the goggles. What stands still has tiny values of either sign, and nobody wants to read "-0".
 */
public final class Figures {
    private Figures() {
    }

    /**
     * @param places how many places after the point
     */
    public static String figure(final double value, final int places) {
        return withoutSignOfZero(String.format(Locale.ROOT, "%." + places + "f", value));
    }

    public static String degrees(final double angle) {
        return figure(angle, 1) + "°";
    }

    /**
     * A whole number with its sign, plus as well: which way something turns
     */
    public static String signed(final double value) {
        return withoutSignOfZero(String.format(Locale.ROOT, "%+.0f", value));
    }

    private static String withoutSignOfZero(final String text) {
        final boolean sign = text.startsWith("-") || text.startsWith("+");
        return sign && text.chars().skip(1).allMatch(c -> c == '0' || c == '.') ? text.substring(1) : text;
    }
}
