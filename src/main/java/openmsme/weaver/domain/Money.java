package openmsme.weaver.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money and measured quantities, kept exact. Rupee amounts are held as a whole
 * number of <strong>paise</strong> ({@code long}); cloth length and other
 * measured quantities as {@link BigDecimal}. Nothing here is a binary float.
 *
 * <p>Parsing accepts a comma only as a well-formed thousands grouping — either
 * Indian (1,00,000) or international (100,000) — and refuses anything else, so a
 * mistyped "80,50" is rejected rather than silently read as 8,050 or 80.50.
 * Every value the tool writes back into a form is produced by {@link
 * #paise(long)} / {@link #quantity(BigDecimal)} and reads back through the same
 * parser here, so a pre-filled figure can always be saved again.
 */
public final class Money {

    /** Rounding used wherever a product has to become whole paise. Stated here and tested. */
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private Money() {
    }

    /**
     * Rupees typed by a person into whole paise. Accepts grouping commas and up
     * to two decimal places; refuses a negative, a bad grouping or more than two
     * decimals.
     */
    public static long rupeesToPaise(String text) {
        BigDecimal rupees = decimal(text, "amount");
        if (rupees.scale() > 2) {
            throw new IllegalArgumentException("amount \"" + text.trim() + "\" has more than two decimal places (paise)");
        }
        return toPaise(rupees.movePointRight(2));
    }

    /** A whole-paise BigDecimal to long, refusing (not crashing on) a figure too large to hold. */
    private static long toPaise(BigDecimal wholePaise) {
        try {
            return wholePaise.longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("that figure is too large to record");
        }
    }

    /** A measured quantity (metres of cloth, kg or hanks of yarn) as an exact decimal. Must be &gt; 0. */
    public static BigDecimal quantity(String text) {
        BigDecimal q = decimal(text, "quantity");
        if (q.signum() <= 0) {
            throw new IllegalArgumentException("quantity \"" + text.trim() + "\" must be greater than zero");
        }
        return q.stripTrailingZeros().scale() < 0 ? q.stripTrailingZeros().setScale(0) : q.stripTrailingZeros();
    }

    /**
     * A non-negative decimal written with optional grouping commas. The only
     * place commas are interpreted, so every typed number goes through one gate.
     */
    static BigDecimal decimal(String text, String what) {
        if (text == null) {
            throw new IllegalArgumentException("the " + what + " is missing");
        }
        String s = text.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("the " + what + " is missing");
        }
        int dot = s.indexOf('.');
        String intPart = dot < 0 ? s : s.substring(0, dot);
        String fracPart = dot < 0 ? "" : s.substring(dot + 1);
        if (s.indexOf('.') != s.lastIndexOf('.')) {
            throw new IllegalArgumentException(what + " \"" + s + "\" has more than one decimal point");
        }
        if (fracPart.contains(",")) {
            throw new IllegalArgumentException(what + " \"" + s + "\" has a comma after the decimal point");
        }
        String digits;
        if (intPart.indexOf(',') < 0) {
            digits = intPart;
        } else if (intPart.matches("\\d{1,3}(,\\d{3})+") || intPart.matches("\\d{1,2}(,\\d{2})*,\\d{3}")) {
            digits = intPart.replace(",", "");
        } else {
            throw new IllegalArgumentException(what + " \"" + s + "\" is not a valid number"
                    + " (group thousands as 1,00,000 or 100,000)");
        }
        if (!digits.matches("\\d+") || (dot >= 0 && !fracPart.matches("\\d+"))) {
            throw new IllegalArgumentException(what + " \"" + s + "\" is not a valid number");
        }
        return new BigDecimal(dot < 0 ? digits : digits + "." + fracPart);
    }

    /** Multiplies a quantity by a paise-per-unit rate and rounds to whole paise (HALF_UP). */
    public static long times(BigDecimal quantity, long ratePaise) {
        return toPaise(quantity.multiply(BigDecimal.valueOf(ratePaise)).setScale(0, ROUNDING));
    }

    /** A percentage of a paise base, rounded to whole paise (HALF_UP). The rate may be fractional, e.g. 7.5. */
    public static long percentOf(long basePaise, BigDecimal ratePercent) {
        return toPaise(BigDecimal.valueOf(basePaise).multiply(ratePercent)
                .divide(BigDecimal.valueOf(100)).setScale(0, ROUNDING));
    }

    /** Paise as rupees with Indian digit grouping and two decimals, e.g. 10000050 to "1,00,000.50". */
    public static String paise(long paise) {
        boolean neg = paise < 0;
        long abs = Math.abs(paise);
        String rupees = group(Long.toString(abs / 100));
        String p = String.format("%02d", abs % 100);
        return (neg ? "-" : "") + rupees + "." + p;
    }

    /** A measured quantity for display, trailing zeros trimmed. */
    public static String quantity(BigDecimal q) {
        BigDecimal t = q.stripTrailingZeros();
        return (t.scale() < 0 ? t.setScale(0) : t).toPlainString();
    }

    private static String group(String digits) {
        if (digits.length() <= 3) {
            return digits;
        }
        String head = digits.substring(0, digits.length() - 3);
        String tail = digits.substring(digits.length() - 3);
        StringBuilder b = new StringBuilder();
        int count = 0;
        for (int i = head.length() - 1; i >= 0; i--) {
            b.append(head.charAt(i));
            if (++count % 2 == 0 && i > 0) {
                b.append(',');
            }
        }
        return b.reverse() + "," + tail;
    }
}
