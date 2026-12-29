package openmsme.weaver.domain;

import java.time.LocalDate;

/**
 * A member of the cooperative — a weaver. The member master is reference data:
 * a name may be corrected, but the member <em>id</em> never changes, because
 * every ledger entry references it. Entries reference the id, never a typed
 * name, so "A. Rao" and "Asha Rao" can never become two accounts.
 */
public final class Member {

    private final String id;
    private String name;
    private LocalDate joinDate;
    private boolean active;
    private String note;

    public Member(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("a member id is required");
        }
        this.id = id.trim();
        this.active = true;
        this.name = "";
        this.note = "";
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public LocalDate joinDate() {
        return joinDate;
    }

    public boolean active() {
        return active;
    }

    public String note() {
        return note;
    }

    /** Rebuilds a member from a saved file. */
    public static Member restore(String id, String name, LocalDate joinDate, boolean active, String note) {
        Member m = new Member(id);
        m.name = name == null ? "" : name;
        m.joinDate = joinDate;
        m.active = active;
        m.note = note == null ? "" : note;
        return m;
    }

    void set(String name, LocalDate joinDate, boolean active, String note) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("a member needs a name");
        }
        this.name = name.trim();
        this.joinDate = joinDate;
        this.active = active;
        this.note = note == null ? "" : note.trim();
    }
}
