package openmsme.weaver.domain;

import static openmsme.weaver.domain.Fixtures.NOW;
import static openmsme.weaver.domain.Fixtures.ON;
import static openmsme.weaver.domain.Fixtures.withMember;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class BookTest {

    /** The headline payout computation, checked against a hand calculation. */
    @Test
    void balancesComputeExactly() {
        Book b = withMember();                                  // share capital 500.00
        b.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "");   // 50m @ 45.50 = 2275.00
        b.yarn("M1", new BigDecimal("4"), "kg", 30000, ON, NOW, "");   // 4kg @ 300.00 = 1200.00
        b.advance("M1", 50000, ON, NOW, "");                           // 500.00
        b.dividend("M1", new BigDecimal("7.5"), ON, NOW, "");          // 7.5% of 500.00 = 37.50
        Passbook pb = Passbook.of(b, "M1");
        assertEquals(50000, pb.shareBalancePaise());
        // 227500 + 3750 - 120000 - 50000 = 61250 paise = 612.50
        assertEquals(61250, pb.payableBalancePaise());
        b.payout("M1", 60000, ON, NOW, "");                            // pay 600.00
        assertEquals(1250, Passbook.of(b, "M1").payableBalancePaise());
    }

    @Test
    void correctionIsAReversalNotAnEdit() {
        Book b = withMember();
        LedgerEntry cloth = b.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "");
        assertEquals(227500 + 0, Passbook.of(b, "M1").payableBalancePaise());
        b.reverse(cloth.seq(), ON, NOW, "wrong metres keyed");
        assertEquals(0, Passbook.of(b, "M1").payableBalancePaise());
        // The original is still there, now marked reversed; nothing was deleted.
        assertEquals(3, b.entries().size());
        assertTrue(Passbook.of(b, "M1").lines().stream().anyMatch(l -> l.entry().seq() == cloth.seq() && l.reversed()));
    }

    @Test
    void aReversalCannotItselfBeReversedOrRepeated() {
        Book b = withMember();
        LedgerEntry cloth = b.cloth("M1", new BigDecimal("10"), "A", 4550, ON, NOW, "");
        LedgerEntry rev = b.reverse(cloth.seq(), ON, NOW, "");
        assertThrows(IllegalStateException.class, () -> b.reverse(cloth.seq(), ON, NOW, ""));
        assertThrows(IllegalArgumentException.class, () -> b.reverse(rev.seq(), ON, NOW, ""));
    }

    @Test
    void guardsRefuseImpossibleMoney() {
        Book b = withMember();
        assertThrows(IllegalStateException.class, () -> b.shareOut("M1", 60000, ON, NOW, "")); // > 500.00 held
        assertThrows(IllegalStateException.class, () -> b.payout("M1", 100, ON, NOW, ""));      // nothing due yet
        assertThrows(IllegalArgumentException.class, () -> b.advance("M1", 0, ON, NOW, ""));    // zero
        assertThrows(IllegalArgumentException.class, () -> b.member("M999"));                   // unknown, loud
        assertThrows(IllegalArgumentException.class,
                () -> b.cloth("M999", new BigDecimal("5"), "A", 4550, ON, NOW, ""));            // unknown member
    }

    @Test
    void dividendNeedsSharesAndWagesCannotRoundToNothing() {
        Book b = new Book();
        b.addMember("M2", "No Shares", null, "");
        assertThrows(IllegalStateException.class, () -> b.dividend("M2", new BigDecimal("7.5"), ON, NOW, ""));
        // 0.3 m at 0.01/m = 0.3 paise -> rounds to 0: refused, never recorded as a silent zero.
        assertThrows(IllegalArgumentException.class, () -> b.cloth("M2", new BigDecimal("0.3"), "A", 1, ON, NOW, ""));
    }

    /** Trap 15: a later change to the society's default rate must NOT restate a past wage. */
    @Test
    void changingTheDefaultRateDoesNotRestateAPastWage() {
        Book b = withMember();
        LedgerEntry first = b.cloth("M1", new BigDecimal("10"), "A", 4550, ON, NOW, ""); // grade A default now 45.50
        assertEquals(45500, first.amountPaise());
        assertEquals(4550L, b.gradeRates().get("A"));
        // Record another grade-A piece at a new rate; the default moves, the old entry does not.
        LedgerEntry second = b.cloth("M1", new BigDecimal("10"), "A", 5000, ON, NOW, "");
        assertEquals(5000L, b.gradeRates().get("A"));
        assertEquals(45500, first.amountPaise());  // unchanged
        assertEquals(50000, second.amountPaise());
        assertEquals(45500 + 50000, Passbook.of(b, "M1").total(EntryKind.CLOTH_RECEIPT));
    }

    @Test
    void emptyPassbookIsNotASettledAccount() {
        Book b = new Book();
        b.addMember("M3", "New Weaver", null, "");
        Passbook pb = Passbook.of(b, "M3");
        assertFalse(pb.hasEntries());
        assertEquals(0, pb.payableBalancePaise());
        // hasEntries() distinguishes "nothing recorded" from "nothing owed" for the UI/sheet.
    }
}
