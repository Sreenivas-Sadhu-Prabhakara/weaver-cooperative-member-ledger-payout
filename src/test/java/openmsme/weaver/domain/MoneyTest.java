package openmsme.weaver.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Trap: a mistyped comma, a lost paise, or a wrong rounding silently changes a weaver's money. */
class MoneyTest {

    @Test
    void acceptsIndianAndInternationalGrouping() {
        assertEquals(10000050L, Money.rupeesToPaise("1,00,000.50"));
        assertEquals(10000050L, Money.rupeesToPaise("100,000.50"));
        assertEquals(10000050L, Money.rupeesToPaise("100000.50"));
        assertEquals(100000L, Money.rupeesToPaise("1,000"));
        assertEquals(5000L, Money.rupeesToPaise("50"));
    }

    @Test
    void refusesMalformedCommasAndDecimals() {
        // "1,5" and "80,50" must NOT silently become 15 / 8050 / 80.50 (the 28-Dec trap).
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("1,5"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("80,50"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("1,00,00"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("12.5.0"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("10.005")); // 3 decimals = sub-paise
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("abc"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("-5"));
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise(""));
    }

    @Test
    void everyFormattedValueParsesBackToItself() {
        for (long paise : new long[]{0, 5, 100, 5000, 10000050, 123456789, 70}) {
            assertEquals(paise, Money.rupeesToPaise(Money.paise(paise)), "round-trip " + paise);
        }
        assertEquals("1,00,000.50", Money.paise(10000050L));
        assertEquals("612.50", Money.paise(61250L));
        assertEquals("0.05", Money.paise(5L));
    }

    @Test
    void multipliesExactlyAndRoundsHalfUp() {
        assertEquals(56875L, Money.times(new BigDecimal("12.5"), 4550)); // 45.50/m x 12.5m = 568.75
        assertEquals(500L, Money.times(new BigDecimal("1.5"), 333));     // 4.995 -> 5.00 (HALF_UP)
        assertEquals(3750L, Money.percentOf(50000, new BigDecimal("7.5"))); // 7.5% of 500.00 = 37.50
    }

    @Test
    void refusesFiguresTooLargeToHoldInsteadOfCrashing() {
        // A validly-typed but gigantic figure must surface as a refusal the API turns into a 400,
        // never an uncaught ArithmeticException that drops the request. (attack: very large)
        assertThrows(IllegalArgumentException.class, () -> Money.rupeesToPaise("100000000000000000"));
        assertThrows(IllegalArgumentException.class,
                () -> Money.times(new BigDecimal("99999999999999999"), 99999));
        assertThrows(IllegalArgumentException.class,
                () -> Money.percentOf(Long.MAX_VALUE, new BigDecimal("200")));
    }

    @Test
    void quantityMustBePositive() {
        assertEquals(new BigDecimal("12.5"), Money.quantity("12.5"));
        assertEquals(new BigDecimal("1000"), Money.quantity("1,000"));
        assertThrows(IllegalArgumentException.class, () -> Money.quantity("0"));
        assertThrows(IllegalArgumentException.class, () -> Money.quantity("-3"));
    }
}
