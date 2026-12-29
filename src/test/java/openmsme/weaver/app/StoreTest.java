package openmsme.weaver.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import openmsme.weaver.domain.Book;

class StoreTest {

    @TempDir
    Path dir;

    private static final Instant NOW = Instant.parse("2026-12-20T10:15:30Z");
    private static final LocalDate ON = LocalDate.of(2026, 12, 18);

    private static void seed(Book b) {
        b.addMember("M1", "Asha Rao", LocalDate.of(2024, 4, 1), "");
        b.shareIn("M1", 50000, ON, NOW, "admission");
        b.cloth("M1", new BigDecimal("50"), "A", 4550, ON, NOW, "lot 12");
        b.yarn("M1", new BigDecimal("4"), "kg", 30000, ON, NOW, "");
        b.advance("M1", 50000, ON, NOW, "");
    }

    @Test
    void openingAMissingFileCreatesNothing() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        assertEquals(0, (int) s.read(b -> b.members().size()));
        assertFalse(Files.exists(f));
    }

    @Test
    void everythingSurvivesASaveAndReload() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        s.update(StoreTest::seed);

        Store again = Store.open(f);
        String before = s.read(b -> Json.write(Codec.book(b)));
        String after = again.read(b -> Json.write(Codec.book(b)));
        assertEquals(before, after);
        // seed() records no dividend: 227500 (cloth) - 120000 (yarn) - 50000 (advance) = 57500.
        assertEquals(57500L, (long) again.read(b -> openmsme.weaver.domain.Passbook.of(b, "M1").payableBalancePaise()));
        assertEquals(-1, (int) again.read(Book::verify)); // chain intact after a round-trip
    }

    @Test
    void aRefusedChangeLeavesMemoryAndDiskUntouched() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        s.update(b -> b.addMember("M1", "Asha", null, ""));
        String disk = Files.readString(f);
        assertThrows(IllegalArgumentException.class, () -> s.update(b -> {
            b.addMember("M2", "Bimala", null, "");
            b.addMember("M2", "again", null, ""); // duplicate id: whole change rolls back
        }));
        assertEquals(1, (int) s.read(b -> b.members().size()));
        assertEquals(disk, Files.readString(f));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "no temporary file left behind");
        }
    }

    @Test
    void aCorruptFileIsReportedNotOverwritten() throws IOException {
        Path f = dir.resolve("data.json");
        Files.writeString(f, "{ not json");
        IOException e = assertThrows(IOException.class, () -> Store.open(f));
        assertTrue(e.getMessage().contains("could not be read"));
        assertEquals("{ not json", Files.readString(f));
    }

    /** A field edited directly in the saved file reloads, but the hash chain then flags the break. */
    @Test
    void aFieldEditedOnDiskIsFlaggedOnReload() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        s.update(StoreTest::seed);
        String raw = Files.readString(f);
        // Change the cloth wage amount (227500 paise) in place, without touching its hash.
        assertTrue(raw.contains("\"amountPaise\": 227500"));
        Files.writeString(f, raw.replace("\"amountPaise\": 227500", "\"amountPaise\": 327500"));
        Store reopened = Store.open(f);
        int broken = reopened.read(Book::verify);
        assertTrue(broken > 0, "verify should name the tampered entry, got " + broken);
    }
}
