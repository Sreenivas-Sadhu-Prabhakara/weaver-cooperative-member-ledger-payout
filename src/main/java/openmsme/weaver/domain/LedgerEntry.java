package openmsme.weaver.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One line in a member's account — append-only. An entry is never edited or
 * deleted; a mistake is corrected by a {@link EntryKind#REVERSAL} that
 * references and negates it. Everything an amount was computed from (the
 * quantity, the grade, the rate, the share base) is <em>snapshotted into the
 * entry</em>, so changing a master rate later cannot restate a past wage, and so
 * the entry hashes to the same value forever.
 *
 * <p>{@code recordedAt} (when the clerk entered it) and {@code eventDate} (when
 * the weaver says it happened) are separate, deliberately.
 */
public final class LedgerEntry {

    /** Canonical-form version tag. Old entries keep hashing under the version they were written with. */
    static final String VERSION = "wcl-entry-v1";

    private final int seq;
    private final String memberId;
    private final EntryKind kind;
    private final Instant recordedAt;
    private final LocalDate eventDate;
    private final long amountPaise;
    private final BigDecimal quantity;   // cloth metres / yarn quantity; null otherwise
    private final String unit;           // "m", "kg", "hanks"; "" otherwise
    private final String grade;          // cloth grade; "" otherwise
    private final long ratePaise;        // snapshot paise per unit (cloth/yarn); 0 otherwise
    private final long shareBasePaise;   // snapshot share balance a dividend was computed on; 0 otherwise
    private final BigDecimal ratePercent; // snapshot dividend rate; null otherwise
    private final int supersedesSeq;     // the seq a reversal corrects; 0 otherwise
    private final EntryKind reversedKind; // the kind a reversal negates; null otherwise
    private final String note;

    // Assigned once, when the entry is appended to (or restored into) the book.
    private String hash;
    private String prevHash;

    LedgerEntry(int seq, String memberId, EntryKind kind, Instant recordedAt, LocalDate eventDate, long amountPaise,
                BigDecimal quantity, String unit, String grade, long ratePaise, long shareBasePaise,
                BigDecimal ratePercent, int supersedesSeq, EntryKind reversedKind, String note) {
        this.seq = seq;
        this.memberId = memberId;
        this.kind = kind;
        this.recordedAt = recordedAt;
        this.eventDate = eventDate;
        this.amountPaise = amountPaise;
        this.quantity = quantity;
        this.unit = unit == null ? "" : unit;
        this.grade = grade == null ? "" : grade;
        this.ratePaise = ratePaise;
        this.shareBasePaise = shareBasePaise;
        this.ratePercent = ratePercent;
        this.supersedesSeq = supersedesSeq;
        this.reversedKind = reversedKind;
        this.note = note == null ? "" : note;
    }

    public int seq() {
        return seq;
    }

    public String memberId() {
        return memberId;
    }

    public EntryKind kind() {
        return kind;
    }

    public Instant recordedAt() {
        return recordedAt;
    }

    public LocalDate eventDate() {
        return eventDate;
    }

    public long amountPaise() {
        return amountPaise;
    }

    public BigDecimal quantity() {
        return quantity;
    }

    public String unit() {
        return unit;
    }

    public String grade() {
        return grade;
    }

    public long ratePaise() {
        return ratePaise;
    }

    public long shareBasePaise() {
        return shareBasePaise;
    }

    public BigDecimal ratePercent() {
        return ratePercent;
    }

    public int supersedesSeq() {
        return supersedesSeq;
    }

    public EntryKind reversedKind() {
        return reversedKind;
    }

    public String note() {
        return note;
    }

    public String hash() {
        return hash;
    }

    public String prevHash() {
        return prevHash;
    }

    void link(String prevHash) {
        this.prevHash = prevHash;
        this.hash = HashChain.hash(prevHash, canonical());
    }

    /**
     * Rebuilds an entry from a saved file with its stored {@code prevHash} and
     * {@code hash} kept as-is, never recomputed — so {@link HashChain#verify} can
     * still detect a field edited directly in the data file.
     */
    public static LedgerEntry restore(int seq, String memberId, EntryKind kind, Instant recordedAt, LocalDate eventDate,
                                      long amountPaise, BigDecimal quantity, String unit, String grade, long ratePaise,
                                      long shareBasePaise, BigDecimal ratePercent, int supersedesSeq,
                                      EntryKind reversedKind, String note, String prevHash, String hash) {
        LedgerEntry e = new LedgerEntry(seq, memberId, kind, recordedAt, eventDate, amountPaise, quantity, unit, grade,
                ratePaise, shareBasePaise, ratePercent, supersedesSeq, reversedKind, note);
        e.prevHash = prevHash;
        e.hash = hash;
        return e;
    }

    /** The effect of this entry on the member's share-capital balance, in paise. */
    public long shareDelta() {
        if (kind == EntryKind.REVERSAL) {
            return reversedKind == null ? 0 : -(long) reversedKind.shareSign() * amountPaise;
        }
        return (long) kind.shareSign() * amountPaise;
    }

    /** The effect of this entry on what the society owes the member, in paise. */
    public long payableDelta() {
        if (kind == EntryKind.REVERSAL) {
            return reversedKind == null ? 0 : -(long) reversedKind.payableSign() * amountPaise;
        }
        return (long) kind.payableSign() * amountPaise;
    }

    /**
     * The exact bytes the hash covers. Pipe-separated, version-tagged, every
     * field included; a change to any field changes the hash.
     */
    String canonical() {
        return String.join("|",
                VERSION,
                Integer.toString(seq),
                memberId,
                kind.name(),
                recordedAt.toString(),
                eventDate.toString(),
                Long.toString(amountPaise),
                quantity == null ? "" : quantity.toPlainString(),
                unit,
                grade,
                Long.toString(ratePaise),
                Long.toString(shareBasePaise),
                ratePercent == null ? "" : ratePercent.toPlainString(),
                Integer.toString(supersedesSeq),
                reversedKind == null ? "" : reversedKind.name(),
                note.replace("\\", "\\\\").replace("|", "\\|").replace("\n", "\\n"));
    }
}
