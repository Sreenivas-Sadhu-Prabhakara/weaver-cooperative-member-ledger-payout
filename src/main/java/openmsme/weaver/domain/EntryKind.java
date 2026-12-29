package openmsme.weaver.domain;

/**
 * The kinds of entry a member's account can hold, and how each moves the two
 * balances the tool derives by replay:
 *
 * <ul>
 *   <li><b>share</b> — the member's paid-up share capital in the society.</li>
 *   <li><b>payable</b> — what the society currently owes the member: weaving
 *       wages and dividend earned, less yarn charged, advances taken and
 *       payouts already made. A positive payable is money due to the weaver.</li>
 * </ul>
 *
 * The sign of an entry comes from its kind; a stored amount is always &ge; 0.
 * {@link #REVERSAL} carries no effect of its own — a reversal negates the entry
 * it supersedes (see {@link LedgerEntry#shareDelta()} / {@link LedgerEntry#payableDelta()}).
 */
public enum EntryKind {
    SHARE_IN("Share capital paid in", +1, 0),
    SHARE_OUT("Share capital refunded", -1, 0),
    YARN_ISSUE("Yarn issued (charged)", 0, -1),
    CLOTH_RECEIPT("Cloth collected (weaving wage)", 0, +1),
    ADVANCE("Cash advance to member", 0, -1),
    PAYOUT("Payout / settlement paid", 0, -1),
    DIVIDEND("Dividend on share capital", 0, +1),
    REVERSAL("Correction reversing an earlier entry", 0, 0);

    private final String label;
    private final int shareSign;
    private final int payableSign;

    EntryKind(String label, int shareSign, int payableSign) {
        this.label = label;
        this.shareSign = shareSign;
        this.payableSign = payableSign;
    }

    public String label() {
        return label;
    }

    int shareSign() {
        return shareSign;
    }

    int payableSign() {
        return payableSign;
    }

    /** True for the kinds whose amount is computed from a quantity and a snapshotted rate. */
    public boolean computed() {
        return this == YARN_ISSUE || this == CLOTH_RECEIPT || this == DIVIDEND;
    }

    public static EntryKind parse(String s) {
        if (s == null) {
            throw new IllegalArgumentException("an entry kind is required");
        }
        try {
            return valueOf(s.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown entry kind \"" + s + "\"");
        }
    }
}
