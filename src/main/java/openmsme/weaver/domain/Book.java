package openmsme.weaver.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The whole cooperative: its members, its append-only ledger and the society's
 * default weaving rates. Every change goes through here so the rules — no edit,
 * no delete, a correction is a reversing entry, and the hash chain stays intact
 * — are enforced in exactly one place. Balances are never stored; they are
 * derived by {@link Passbook} replaying the entries.
 */
public final class Book {

    private final Map<String, Member> members = new LinkedHashMap<>();
    private final List<LedgerEntry> entries = new ArrayList<>();
    private final Map<String, Long> gradeRates = new LinkedHashMap<>(); // grade -> default paise per metre
    private int nextSeq = 1;
    private int memberSeq = 1;

    public List<Member> members() {
        return List.copyOf(members.values());
    }

    public List<LedgerEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    public Map<String, Long> gradeRates() {
        return Collections.unmodifiableMap(gradeRates);
    }

    public int nextSeq() {
        return nextSeq;
    }

    public int memberSeq() {
        return memberSeq;
    }

    public Member member(String id) {
        Member m = members.get(id == null ? "" : id.trim());
        if (m == null) {
            throw new IllegalArgumentException("no member " + id);
        }
        return m;
    }

    // ---------- member master ----------

    public Member addMember(String id, String name, LocalDate joinDate, String note) {
        String key = id == null || id.isBlank() ? "M" + memberSeq : id.trim();
        if (members.containsKey(key)) {
            throw new IllegalArgumentException("member " + key + " already exists");
        }
        Member m = new Member(key);
        m.set(name, joinDate, true, note);
        members.put(key, m);
        if (key.matches("M\\d+")) {
            memberSeq = Math.max(memberSeq, Integer.parseInt(key.substring(1)) + 1);
        } else {
            memberSeq++;
        }
        return m;
    }

    public Member updateMember(String id, String name, LocalDate joinDate, boolean active, String note) {
        Member m = member(id);
        m.set(name, joinDate, active, note);
        return m;
    }

    // ---------- ledger: one private gate for every append ----------

    private LedgerEntry append(String memberId, EntryKind kind, Instant now, LocalDate eventDate, long amountPaise,
                               BigDecimal quantity, String unit, String grade, long ratePaise, long shareBasePaise,
                               BigDecimal ratePercent, int supersedesSeq, EntryKind reversedKind, String note) {
        member(memberId); // refuse an entry for an unknown member, loudly
        if (eventDate == null) {
            throw new IllegalArgumentException("an entry needs the date the event happened");
        }
        if (amountPaise < 0) {
            throw new IllegalArgumentException("an amount cannot be negative");
        }
        LedgerEntry e = new LedgerEntry(nextSeq, member(memberId).id(), kind, now, eventDate, amountPaise,
                quantity, unit, grade, ratePaise, shareBasePaise, ratePercent, supersedesSeq, reversedKind, note);
        e.link(entries.isEmpty() ? HashChain.GENESIS : entries.get(entries.size() - 1).hash());
        entries.add(e);
        nextSeq++;
        return e;
    }

    public LedgerEntry shareIn(String memberId, long amountPaise, LocalDate on, Instant now, String note) {
        require(amountPaise > 0, "share capital paid in must be more than zero");
        return append(memberId, EntryKind.SHARE_IN, now, on, amountPaise, null, "", "", 0, 0, null, 0, null, note);
    }

    public LedgerEntry shareOut(String memberId, long amountPaise, LocalDate on, Instant now, String note) {
        require(amountPaise > 0, "a share refund must be more than zero");
        long have = Passbook.of(this, memberId).shareBalancePaise();
        if (amountPaise > have) {
            throw new IllegalStateException("refund " + Money.paise(amountPaise)
                    + " exceeds the member's share capital of " + Money.paise(have));
        }
        return append(memberId, EntryKind.SHARE_OUT, now, on, amountPaise, null, "", "", 0, 0, null, 0, null, note);
    }

    public LedgerEntry cloth(String memberId, BigDecimal metres, String grade, long ratePaise,
                             LocalDate on, Instant now, String note) {
        require(metres != null && metres.signum() > 0, "cloth length must be more than zero");
        require(grade != null && !grade.isBlank(), "cloth needs a grade");
        require(ratePaise > 0, "a weaving rate per metre is required (greater than zero)");
        long amount = Money.times(metres, ratePaise);
        require(amount > 0, "that length at that rate rounds to nothing — check the figures");
        LedgerEntry e = append(memberId, EntryKind.CLOTH_RECEIPT, now, on, amount, metres, "m", grade.trim(),
                ratePaise, 0, null, 0, null, note);
        gradeRates.put(grade.trim(), ratePaise); // a default for the next entry only; past entries keep their own rate
        return e;
    }

    public LedgerEntry yarn(String memberId, BigDecimal quantity, String unit, long ratePaise,
                            LocalDate on, Instant now, String note) {
        require(quantity != null && quantity.signum() > 0, "yarn quantity must be more than zero");
        require(unit != null && !unit.isBlank(), "yarn needs a unit (kg or hanks)");
        require(ratePaise > 0, "a yarn rate per unit is required (greater than zero)");
        long amount = Money.times(quantity, ratePaise);
        require(amount > 0, "that quantity at that rate rounds to nothing — check the figures");
        return append(memberId, EntryKind.YARN_ISSUE, now, on, amount, quantity, unit.trim(), "",
                ratePaise, 0, null, 0, null, note);
    }

    public LedgerEntry advance(String memberId, long amountPaise, LocalDate on, Instant now, String note) {
        require(amountPaise > 0, "an advance must be more than zero");
        return append(memberId, EntryKind.ADVANCE, now, on, amountPaise, null, "", "", 0, 0, null, 0, null, note);
    }

    public LedgerEntry payout(String memberId, long amountPaise, LocalDate on, Instant now, String note) {
        require(amountPaise > 0, "a payout must be more than zero");
        long due = Passbook.of(this, memberId).payableBalancePaise();
        if (amountPaise > due) {
            throw new IllegalStateException("payout " + Money.paise(amountPaise) + " is more than the "
                    + Money.paise(Math.max(0, due)) + " now due to the member");
        }
        return append(memberId, EntryKind.PAYOUT, now, on, amountPaise, null, "", "", 0, 0, null, 0, null, note);
    }

    /** Credits a dividend computed on the member's share capital as it stands now; the base is snapshotted. */
    public LedgerEntry dividend(String memberId, BigDecimal ratePercent, LocalDate on, Instant now, String note) {
        require(ratePercent != null && ratePercent.signum() > 0, "a dividend rate greater than zero is required");
        long base = Passbook.of(this, memberId).shareBalancePaise();
        if (base <= 0) {
            throw new IllegalStateException("member has no share capital, so there is no dividend to credit");
        }
        long amount = Money.percentOf(base, ratePercent);
        require(amount > 0, "that rate on that share capital rounds to nothing");
        return append(memberId, EntryKind.DIVIDEND, now, on, amount, null, "", "", 0, base, ratePercent, 0, null, note);
    }

    /** Corrects an earlier entry by appending a reversing entry; the original is never touched. */
    public LedgerEntry reverse(int supersedesSeq, LocalDate on, Instant now, String note) {
        LedgerEntry original = entryBySeq(supersedesSeq);
        if (original.kind() == EntryKind.REVERSAL) {
            throw new IllegalArgumentException("entry " + supersedesSeq + " is itself a reversal and cannot be reversed");
        }
        if (reversedSeqs().contains(supersedesSeq)) {
            throw new IllegalStateException("entry " + supersedesSeq + " has already been reversed");
        }
        return append(original.memberId(), EntryKind.REVERSAL, now, on, original.amountPaise(), null, "", "",
                0, 0, null, supersedesSeq, original.kind(), note);
    }

    public LedgerEntry entryBySeq(int seq) {
        for (LedgerEntry e : entries) {
            if (e.seq() == seq) {
                return e;
            }
        }
        throw new IllegalArgumentException("no entry " + seq);
    }

    /** The set of entry seqs that a reversal supersedes. */
    public List<Integer> reversedSeqs() {
        List<Integer> out = new ArrayList<>();
        for (LedgerEntry e : entries) {
            if (e.kind() == EntryKind.REVERSAL) {
                out.add(e.supersedesSeq());
            }
        }
        return out;
    }

    /** Re-walks the hash chain; returns the seq of the first broken entry, or -1 if intact. */
    public int verify() {
        return HashChain.verify(entries);
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }

    // ---------- loading a saved file only ----------

    public void restore(List<Member> loadedMembers, List<LedgerEntry> loadedEntries,
                        Map<String, Long> rates, int nextSeq, int memberSeq) {
        members.clear();
        for (Member m : loadedMembers) {
            members.put(m.id(), m);
        }
        entries.clear();
        entries.addAll(loadedEntries);
        gradeRates.clear();
        gradeRates.putAll(rates);
        int seqFloor = 1;
        for (LedgerEntry e : loadedEntries) {
            seqFloor = Math.max(seqFloor, e.seq() + 1);
        }
        int memFloor = 1;
        for (Member m : loadedMembers) {
            if (m.id().matches("M\\d+")) {
                memFloor = Math.max(memFloor, Integer.parseInt(m.id().substring(1)) + 1);
            }
        }
        this.nextSeq = Math.max(nextSeq, seqFloor);
        this.memberSeq = Math.max(memberSeq, memFloor);
    }
}
