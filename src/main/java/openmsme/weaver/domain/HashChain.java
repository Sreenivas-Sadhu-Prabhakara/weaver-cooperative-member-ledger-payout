package openmsme.weaver.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * The tamper-evident spine of the ledger. Every entry's hash is
 * {@code sha256(previousHash + "\n" + entry.canonical())}, so the hashes form a
 * chain: altering any stored field, re-ordering entries or dropping one makes
 * every later hash fail to recompute. {@link #verify(List)} re-walks the chain
 * and names the first entry that does not reconcile.
 */
public final class HashChain {

    /** The previous-hash of the very first entry. */
    public static final String GENESIS = "";

    private HashChain() {
    }

    static String hash(String prevHash, String canonical) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest((prevHash + "\n" + canonical).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder(out.length * 2);
            for (byte x : out) {
                b.append(Character.forDigit((x >> 4) & 0xf, 16)).append(Character.forDigit(x & 0xf, 16));
            }
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /**
     * Re-walks the chain in list order. Returns the {@code seq} of the first
     * entry whose stored {@code prevHash} or {@code hash} does not match a fresh
     * recomputation, or {@code -1} if the whole chain reconciles.
     */
    public static int verify(List<LedgerEntry> entries) {
        String prev = GENESIS;
        for (LedgerEntry e : entries) {
            if (!prev.equals(e.prevHash())) {
                return e.seq();
            }
            String expect = hash(prev, e.canonical());
            if (!expect.equals(e.hash())) {
                return e.seq();
            }
            prev = e.hash();
        }
        return -1;
    }
}
