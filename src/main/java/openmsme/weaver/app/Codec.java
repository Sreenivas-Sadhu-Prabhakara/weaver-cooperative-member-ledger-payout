package openmsme.weaver.app;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import openmsme.weaver.domain.Book;
import openmsme.weaver.domain.EntryKind;
import openmsme.weaver.domain.LedgerEntry;
import openmsme.weaver.domain.Member;
import openmsme.weaver.domain.Money;
import openmsme.weaver.domain.Passbook;
import openmsme.weaver.domain.PassbookRenderer;

/** Converts the domain to and from the plain maps and lists {@link Json} reads and writes. */
final class Codec {

    static final int FORMAT = 1;

    private Codec() {
    }

    // ---------- the data file ----------

    static Map<String, Object> book(Book book) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("nextSeq", book.nextSeq());
        m.put("memberSeq", book.memberSeq());
        List<Object> members = new ArrayList<>();
        for (Member mem : book.members()) {
            members.add(member(mem));
        }
        m.put("members", members);
        List<Object> entries = new ArrayList<>();
        for (LedgerEntry e : book.entries()) {
            entries.add(entry(e));
        }
        m.put("entries", entries);
        Map<String, Object> rates = new LinkedHashMap<>();
        book.gradeRates().forEach((g, p) -> rates.put(g, p));
        m.put("gradeRates", rates);
        return m;
    }

    static Book book(Map<String, Object> m) {
        int format = integer(m, "format", FORMAT);
        if (format != FORMAT) {
            throw new IllegalArgumentException("data file format " + format + " is newer than this tool understands");
        }
        List<Member> members = new ArrayList<>();
        for (Object o : list(m, "members")) {
            members.add(member(asMap(o)));
        }
        List<LedgerEntry> entries = new ArrayList<>();
        for (Object o : list(m, "entries")) {
            entries.add(entry(asMap(o)));
        }
        Map<String, Long> rates = new LinkedHashMap<>();
        Object r = m.get("gradeRates");
        if (r instanceof Map<?, ?> rm) {
            for (Map.Entry<?, ?> e : rm.entrySet()) {
                rates.put(String.valueOf(e.getKey()), ((BigDecimal) e.getValue()).longValueExact());
            }
        }
        Book book = new Book();
        book.restore(members, entries, rates, integer(m, "nextSeq", 1), integer(m, "memberSeq", 1));
        return book;
    }

    static Map<String, Object> member(Member mem) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", mem.id());
        m.put("name", mem.name());
        m.put("joinDate", mem.joinDate() == null ? "" : mem.joinDate().toString());
        m.put("active", mem.active());
        m.put("note", mem.note());
        return m;
    }

    static Member member(Map<String, Object> m) {
        return Member.restore(str(m, "id"), str(m, "name"), date(m, "joinDate"), m.containsKey("active")
                ? bool(m, "active") : true, str(m, "note"));
    }

    static Map<String, Object> entry(LedgerEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seq", e.seq());
        m.put("memberId", e.memberId());
        m.put("kind", e.kind().name());
        m.put("recordedAt", e.recordedAt().toString());
        m.put("eventDate", e.eventDate().toString());
        m.put("amountPaise", e.amountPaise());
        m.put("quantity", e.quantity() == null ? "" : e.quantity().toPlainString());
        m.put("unit", e.unit());
        m.put("grade", e.grade());
        m.put("ratePaise", e.ratePaise());
        m.put("shareBasePaise", e.shareBasePaise());
        m.put("ratePercent", e.ratePercent() == null ? "" : e.ratePercent().toPlainString());
        m.put("supersedesSeq", e.supersedesSeq());
        m.put("reversedKind", e.reversedKind() == null ? "" : e.reversedKind().name());
        m.put("note", e.note());
        m.put("prevHash", e.prevHash());
        m.put("hash", e.hash());
        return m;
    }

    static LedgerEntry entry(Map<String, Object> m) {
        String rk = str(m, "reversedKind");
        return LedgerEntry.restore(integer(m, "seq", 0), str(m, "memberId"), EntryKind.parse(str(m, "kind")),
                instant(m, "recordedAt"), date(m, "eventDate"), longv(m, "amountPaise"),
                decimal(m, "quantity"), str(m, "unit"), str(m, "grade"), longv(m, "ratePaise"),
                longv(m, "shareBasePaise"), decimal(m, "ratePercent"), integer(m, "supersedesSeq", 0),
                rk.isEmpty() ? null : EntryKind.parse(rk), str(m, "note"), str(m, "prevHash"), str(m, "hash"));
    }

    // ---------- API views ----------

    static Map<String, Object> state(Book book, LocalDate today, String dataFile) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("today", today.toString());
        m.put("dataFile", dataFile);
        m.put("entries", book.entries().size());
        int broken = book.verify();
        m.put("chainOk", broken < 0);
        m.put("chainBreakAt", broken);
        List<Object> members = new ArrayList<>();
        for (Member mem : book.members()) {
            Passbook pb = Passbook.of(book, mem.id());
            Map<String, Object> mm = member(mem);
            mm.put("sharePaise", pb.shareBalancePaise());
            mm.put("share", Money.paise(pb.shareBalancePaise()));
            mm.put("payablePaise", pb.payableBalancePaise());
            mm.put("payable", Money.paise(pb.payableBalancePaise()));
            mm.put("entries", pb.lines().size());
            members.add(mm);
        }
        m.put("members", members);
        List<Object> kinds = new ArrayList<>();
        for (EntryKind k : EntryKind.values()) {
            if (k == EntryKind.REVERSAL) {
                continue;
            }
            kinds.add(Map.of("code", k.name(), "label", k.label(), "computed", k.computed()));
        }
        m.put("kinds", kinds);
        Map<String, Object> rates = new LinkedHashMap<>();
        book.gradeRates().forEach((g, p) -> rates.put(g, Money.paise(p)));
        m.put("gradeRates", rates);
        return m;
    }

    static Map<String, Object> memberView(Book book, String id, LocalDate today) {
        Member mem = book.member(id);
        Passbook pb = Passbook.of(book, id);
        Map<String, Object> m = member(mem);
        m.put("today", today.toString());
        int broken = book.verify();
        m.put("chainOk", broken < 0);
        m.put("chainBreakAt", broken);
        m.put("sharePaise", pb.shareBalancePaise());
        m.put("share", Money.paise(pb.shareBalancePaise()));
        m.put("payablePaise", pb.payableBalancePaise());
        m.put("payable", Money.paise(pb.payableBalancePaise()));
        Map<String, Object> totals = new LinkedHashMap<>();
        for (EntryKind k : EntryKind.values()) {
            if (k != EntryKind.REVERSAL) {
                totals.put(k.name(), Money.paise(pb.total(k)));
            }
        }
        m.put("totals", totals);
        List<Object> lines = new ArrayList<>();
        for (Passbook.Line ln : pb.lines()) {
            LedgerEntry e = ln.entry();
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("seq", e.seq());
            lm.put("recordedAt", e.recordedAt().toString());
            lm.put("eventDate", e.eventDate().toString());
            lm.put("kind", e.kind().name());
            lm.put("kindLabel", e.kind().label());
            lm.put("particulars", PassbookRenderer.particulars(e));
            lm.put("note", e.note());
            lm.put("amount", Money.paise(e.amountPaise()));
            lm.put("shareDelta", Money.paise(e.shareDelta()));
            lm.put("payableDelta", Money.paise(e.payableDelta()));
            lm.put("runningPayable", Money.paise(ln.runningPayablePaise()));
            lm.put("runningShare", Money.paise(ln.runningSharePaise()));
            lm.put("reversed", ln.reversed());
            lm.put("supersedesSeq", e.supersedesSeq());
            lines.add(lm);
        }
        m.put("lines", lines);
        return m;
    }

    // ---------- field helpers ----------

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object o) {
        if (o instanceof Map) {
            return (Map<String, Object>) o;
        }
        throw new IllegalArgumentException("expected a JSON object");
    }

    static List<Object> list(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return List.of();
        }
        if (v instanceof List<?> l) {
            return new ArrayList<>(l);
        }
        throw new IllegalArgumentException(k + " must be a list");
    }

    static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return "";
        }
        if (v instanceof String s) {
            return s;
        }
        if (v instanceof BigDecimal || v instanceof Boolean) {
            return v.toString();
        }
        throw new IllegalArgumentException(k + " must be text");
    }

    static boolean bool(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        throw new IllegalArgumentException(k + " must be true or false");
    }

    static int integer(Map<String, Object> m, String k, int fallback) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return fallback;
        }
        try {
            if (v instanceof BigDecimal d) {
                return d.intValueExact();
            }
            if (v instanceof String s) {
                return Integer.parseInt(s.trim());
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // fall through
        }
        throw new IllegalArgumentException(k + " must be a whole number");
    }

    static long longv(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return 0;
        }
        try {
            if (v instanceof BigDecimal d) {
                return d.longValueExact();
            }
            if (v instanceof String s) {
                return Long.parseLong(s.trim());
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // fall through
        }
        throw new IllegalArgumentException(k + " must be a whole number");
    }

    static BigDecimal decimal(Map<String, Object> m, String k) {
        String s = str(m, k).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(k + " \"" + s + "\" is not a number");
        }
    }

    static LocalDate date(Map<String, Object> m, String k) {
        String s = str(m, k).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(k + " \"" + s + "\" is not a date (use YYYY-MM-DD)");
        }
    }

    static Instant instant(Map<String, Object> m, String k) {
        String s = str(m, k).trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException(k + " is missing");
        }
        try {
            return Instant.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(k + " \"" + s + "\" is not a timestamp");
        }
    }
}
