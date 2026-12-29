package openmsme.weaver.domain;

import java.time.LocalDate;

/**
 * Renders a member's passbook as a printable HTML statement and as CSV. This is
 * <strong>this tool's own working layout</strong>, not a statutory register
 * prescribed under any Cooperative Societies Act — the heading says so, because
 * a clerk must check it against the register their auditor actually requires.
 * The layout lives only here.
 */
public final class PassbookRenderer {

    private PassbookRenderer() {
    }

    public static String particulars(LedgerEntry e) {
        return switch (e.kind()) {
            case CLOTH_RECEIPT -> Money.quantity(e.quantity()) + " m, grade " + e.grade()
                    + " @ " + Money.paise(e.ratePaise()) + "/m";
            case YARN_ISSUE -> Money.quantity(e.quantity()) + " " + e.unit()
                    + " @ " + Money.paise(e.ratePaise()) + "/" + e.unit();
            case DIVIDEND -> e.ratePercent().toPlainString() + "% on share capital of " + Money.paise(e.shareBasePaise());
            case REVERSAL -> "reverses entry #" + e.supersedesSeq()
                    + (e.reversedKind() == null ? "" : " (" + e.reversedKind().label() + ")");
            default -> "";
        };
    }

    private static String effect(LedgerEntry e) {
        long s = e.shareDelta();
        long p = e.payableDelta();
        if (s != 0) {
            return (s > 0 ? "+" : "\u2212") + " share " + Money.paise(Math.abs(s));
        }
        if (p != 0) {
            return (p > 0 ? "+" : "\u2212") + " payable " + Money.paise(Math.abs(p));
        }
        return "no money effect";
    }

    public static String html(Book book, Member m, Passbook pb, LocalDate today) {
        int broken = book.verify();
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
        b.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
        b.append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'self'; style-src 'self'; "
                + "script-src 'self'; img-src 'self' data:\">");
        b.append("<title>Passbook ").append(esc(m.id())).append(" \u00b7 Open MSME</title>");
        b.append("<link rel=\"stylesheet\" href=\"/assets/style.css\"><link rel=\"stylesheet\" href=\"/assets/accent.css\">");
        b.append("<link rel=\"stylesheet\" href=\"/assets/app.css\"></head><body class=\"sheet\"><main class=\"wrap\">");

        b.append("<h1>Member passbook</h1>");
        b.append("<p class=\"legend\">This tool's own passbook layout \u2014 not a statutory register. "
                + "Check it against the register your auditor requires under your Cooperative Societies Act.</p>");

        b.append("<table class=\"meta\">");
        row(b, "Society", "(enter on your letterhead)");
        row(b, "Member", esc(m.id()) + " \u2014 " + esc(m.name()));
        row(b, "Joined", m.joinDate() == null ? "\u2014" : m.joinDate().toString());
        row(b, "Status", m.active() ? "Active" : "Exited");
        row(b, "Statement date", today.toString());
        b.append("</table>");

        b.append("<table class=\"meta\">");
        row(b, "Share capital (paid-up)", "\u20b9 " + Money.paise(pb.shareBalancePaise()));
        row(b, "Cloth weaving wages", "\u20b9 " + Money.paise(pb.total(EntryKind.CLOTH_RECEIPT)));
        row(b, "Dividend credited", "\u20b9 " + Money.paise(pb.total(EntryKind.DIVIDEND)));
        row(b, "Less: yarn charged", "\u20b9 " + Money.paise(pb.total(EntryKind.YARN_ISSUE)));
        row(b, "Less: advances taken", "\u20b9 " + Money.paise(pb.total(EntryKind.ADVANCE)));
        row(b, "Less: payouts already made", "\u20b9 " + Money.paise(pb.total(EntryKind.PAYOUT)));
        b.append("</table>");
        boolean owed = pb.payableBalancePaise() >= 0;
        b.append("<p class=\"verdict ").append(owed ? "ok" : "bad").append("\">")
                .append(owed ? "Net payable to member: \u20b9 " : "Member owes the society: \u20b9 ")
                .append(Money.paise(Math.abs(pb.payableBalancePaise())))
                .append("</p>");

        if (!pb.hasEntries()) {
            b.append("<p class=\"legend\">No entries recorded for this member yet. "
                    + "An empty passbook is not a settled account.</p>");
        } else {
            b.append("<table class=\"index\"><thead><tr><th>#</th><th>Recorded</th><th>Event date</th>"
                    + "<th>Entry</th><th>Particulars</th><th>Amount</th><th>Effect</th>"
                    + "<th>Payable after</th><th>Share after</th></tr></thead><tbody>");
            for (Passbook.Line ln : pb.lines()) {
                LedgerEntry e = ln.entry();
                b.append(e.kind() == EntryKind.REVERSAL || ln.reversed() ? "<tr class=\"na\">" : "<tr>");
                cell(b, "#" + e.seq());
                cell(b, e.recordedAt().toString());
                cell(b, e.eventDate().toString());
                cell(b, e.kind().label() + (ln.reversed() ? " \u2014 later reversed" : ""));
                cell(b, particulars(e) + (e.note().isBlank() ? "" : (particulars(e).isBlank() ? "" : " \u00b7 ") + e.note()));
                cell(b, "\u20b9 " + Money.paise(e.amountPaise()));
                cell(b, effect(e));
                cell(b, "\u20b9 " + Money.paise(ln.runningPayablePaise()));
                cell(b, "\u20b9 " + Money.paise(ln.runningSharePaise()));
                b.append("</tr>");
            }
            b.append("</tbody></table>");
        }

        b.append("<p class=\"legend\">Tamper-evidence: ");
        if (broken < 0) {
            b.append("the ledger's hash chain verifies across all ").append(book.entries().size())
                    .append(" entries.");
        } else {
            b.append("<strong>the hash chain breaks at entry #").append(broken)
                    .append(" \u2014 the data file has been altered outside this tool.</strong>");
        }
        b.append("</p>");
        b.append("</main></body></html>");
        return b.toString();
    }

    public static String csv(Member m, Passbook pb) {
        StringBuilder b = new StringBuilder();
        b.append("seq,recorded_at,event_date,entry,particulars,note,amount_rupees,"
                + "share_delta_rupees,payable_delta_rupees,payable_after_rupees,share_after_rupees,reversed\r\n");
        for (Passbook.Line ln : pb.lines()) {
            LedgerEntry e = ln.entry();
            field(b, Integer.toString(e.seq()));
            field(b, e.recordedAt().toString());
            field(b, e.eventDate().toString());
            field(b, e.kind().name());
            field(b, particulars(e));
            field(b, e.note());
            field(b, Money.paise(e.amountPaise()));
            field(b, Money.paise(e.shareDelta()));
            field(b, Money.paise(e.payableDelta()));
            field(b, Money.paise(ln.runningPayablePaise()));
            field(b, Money.paise(ln.runningSharePaise()));
            b.append(ln.reversed() ? "yes" : "no").append("\r\n");
        }
        return b.toString();
    }

    private static void row(StringBuilder b, String k, String v) {
        b.append("<tr><th>").append(esc(k)).append("</th><td>").append(esc(v)).append("</td></tr>");
    }

    private static void cell(StringBuilder b, String v) {
        b.append("<td>").append(esc(v)).append("</td>");
    }

    private static void field(StringBuilder b, String v) {
        boolean quote = v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r");
        if (quote) {
            b.append('"').append(v.replace("\"", "\"\"")).append('"');
        } else {
            b.append(v);
        }
        b.append(',');
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
