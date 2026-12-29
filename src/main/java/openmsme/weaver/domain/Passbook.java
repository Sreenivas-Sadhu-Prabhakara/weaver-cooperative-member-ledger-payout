package openmsme.weaver.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One member's account, derived — never stored. Replays that member's entries
 * in sequence order and carries two running balances: share capital, and what
 * the society owes (payable). Because a balance is the sum of the entries'
 * effects, the final figure is the same whichever order a correction was
 * recorded in; the running column simply follows the recorded order.
 */
public final class Passbook {

    /** One line of the statement: the entry and the two balances just after it. */
    public record Line(LedgerEntry entry, long runningSharePaise, long runningPayablePaise, boolean reversed) {
    }

    private final String memberId;
    private final List<Line> lines;
    private final long sharePaise;
    private final long payablePaise;
    private final Map<EntryKind, Long> totals;

    private Passbook(String memberId, List<Line> lines, long sharePaise, long payablePaise,
                     Map<EntryKind, Long> totals) {
        this.memberId = memberId;
        this.lines = lines;
        this.sharePaise = sharePaise;
        this.payablePaise = payablePaise;
        this.totals = totals;
    }

    public static Passbook of(Book book, String memberId) {
        String id = book.member(memberId).id();
        Set<Integer> reversed = Set.copyOf(book.reversedSeqs());
        List<Line> lines = new ArrayList<>();
        Map<EntryKind, Long> totals = new EnumMap<>(EntryKind.class);
        for (EntryKind k : EntryKind.values()) {
            totals.put(k, 0L);
        }
        long share = 0;
        long payable = 0;
        for (LedgerEntry e : book.entries()) {
            if (!e.memberId().equals(id)) {
                continue;
            }
            share += e.shareDelta();
            payable += e.payableDelta();
            if (e.kind() == EntryKind.REVERSAL) {
                EntryKind rk = e.reversedKind();
                if (rk != null) {
                    totals.merge(rk, -e.amountPaise(), Long::sum);
                }
            } else {
                totals.merge(e.kind(), e.amountPaise(), Long::sum);
            }
            lines.add(new Line(e, share, payable, reversed.contains(e.seq())));
        }
        return new Passbook(id, lines, share, payable, totals);
    }

    public String memberId() {
        return memberId;
    }

    public List<Line> lines() {
        return lines;
    }

    public long shareBalancePaise() {
        return sharePaise;
    }

    /** What the society owes the member right now. May be negative if advances and yarn exceed earnings. */
    public long payableBalancePaise() {
        return payablePaise;
    }

    /** Net total for a category across the member's entries, reversals already deducted. */
    public long total(EntryKind kind) {
        return totals.getOrDefault(kind, 0L);
    }

    public boolean hasEntries() {
        return !lines.isEmpty();
    }
}
