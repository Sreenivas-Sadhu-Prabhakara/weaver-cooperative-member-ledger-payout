package openmsme.weaver.domain;

import java.time.Instant;
import java.time.LocalDate;

/** Shared test helpers. No example figures leak into the shipped tool. */
final class Fixtures {
    static final Instant NOW = Instant.parse("2026-12-20T10:15:30Z");
    static final LocalDate ON = LocalDate.of(2026, 12, 18);

    private Fixtures() {
    }

    /** A book with one member "M1" who has ₹500 share capital paid in. */
    static Book withMember() {
        Book b = new Book();
        b.addMember("M1", "Asha Rao", LocalDate.of(2024, 4, 1), "");
        b.shareIn("M1", 50000, ON, NOW, "admission shares");
        return b;
    }
}
