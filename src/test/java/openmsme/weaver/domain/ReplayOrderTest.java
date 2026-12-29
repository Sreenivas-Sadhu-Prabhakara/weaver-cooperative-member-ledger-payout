package openmsme.weaver.domain;

import static openmsme.weaver.domain.Fixtures.NOW;
import static openmsme.weaver.domain.Fixtures.ON;
import static openmsme.weaver.domain.Fixtures.withMember;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Trap 16: a correction recorded late must give the same total as one recorded in order. */
class ReplayOrderTest {

    @Test
    void reversalRecordedEarlyOrLateGivesTheSameBalance() {
        // Correction recorded right after the mistake.
        Book early = withMember();
        int seqE = early.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "").seq();
        early.reverse(seqE, ON, NOW, "");
        early.advance("M1", 50000, ON, NOW, "");

        // Same facts, correction recorded after the advance.
        Book late = withMember();
        int seqL = late.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "").seq();
        late.advance("M1", 50000, ON, NOW, "");
        late.reverse(seqL, ON, NOW, "");

        assertEquals(-50000, Passbook.of(early, "M1").payableBalancePaise());
        assertEquals(Passbook.of(early, "M1").payableBalancePaise(),
                Passbook.of(late, "M1").payableBalancePaise());
        // Running columns differ in order, but the final figure does not.
        assertEquals(50000, Passbook.of(early, "M1").shareBalancePaise());
    }
}
