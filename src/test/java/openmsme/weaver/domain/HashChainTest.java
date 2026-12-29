package openmsme.weaver.domain;

import static openmsme.weaver.domain.Fixtures.NOW;
import static openmsme.weaver.domain.Fixtures.ON;
import static openmsme.weaver.domain.Fixtures.withMember;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Trap 5/13: the tool claims the ledger is tamper-evident, so it must actually detect tampering. */
class HashChainTest {

    private static Book filled() {
        Book b = withMember();
        b.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "");
        b.yarn("M1", new BigDecimal("4"), "kg", 30000, ON, NOW, "");
        b.advance("M1", 50000, ON, NOW, "");
        return b;
    }

    @Test
    void intactChainVerifies() {
        assertEquals(-1, filled().verify());
    }

    @Test
    void anEditedFieldIsCaughtAtItsEntry() {
        Book b = filled();
        List<LedgerEntry> list = new ArrayList<>(b.entries());
        LedgerEntry orig = list.get(1); // the cloth entry, seq 2
        // Simulate someone opening the data file and changing the amount, without re-hashing.
        LedgerEntry forged = LedgerEntry.restore(orig.seq(), orig.memberId(), orig.kind(), orig.recordedAt(),
                orig.eventDate(), orig.amountPaise() + 10000, orig.quantity(), orig.unit(), orig.grade(),
                orig.ratePaise(), orig.shareBasePaise(), orig.ratePercent(), orig.supersedesSeq(),
                orig.reversedKind(), orig.note(), orig.prevHash(), orig.hash());
        list.set(1, forged);
        assertEquals(orig.seq(), HashChain.verify(list));
    }

    @Test
    void reorderingEntriesIsCaught() {
        Book b = filled();
        List<LedgerEntry> list = new ArrayList<>(b.entries());
        Collections.swap(list, 1, 2); // move two entries out of recorded order
        // The first entry whose stored prevHash no longer matches the walk is reported.
        assertEquals(list.get(1).seq(), HashChain.verify(list));
    }
}
