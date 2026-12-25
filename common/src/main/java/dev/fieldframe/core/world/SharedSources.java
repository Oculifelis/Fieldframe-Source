package dev.fieldframe.core.world;

import dev.fieldframe.api.world.WorldPos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Shared world sources (wind, ground heat): generators of one kind near each other split what the world offers. Each
 * generator claims its position and side when it measures, so two on one machine count as two; {@link #claim} returns how many fresh claims of that kind lie within
 * {@code radius} blocks (Chebyshev distance, same dimension), itself included, so the caller divides its output by it.
 * Claims older than {@code ttl} ticks are ignored and pruned, so removed or unloaded generators stop counting.
 * Purely in memory: after a restart the counts settle within one measuring interval.
 */
public final class SharedSources {
    private SharedSources() {
    }

    /** {@code slot} tells generators in the same block apart (the side they are on). */
    private record Claim(long pos, int slot) {
    }

    private static final Map<String, Map<Claim, Long>> CLAIMS = new HashMap<>();

    /** For generators that only fit one side of a machine. */
    public static int claim(String kind, WorldPos pos, int radius, long now, long ttl) {
        return claim(kind, pos, 0, radius, now, ttl);
    }

    public static synchronized int claim(String kind, WorldPos pos, int slot, int radius, long now, long ttl) {
        Map<Claim, Long> m = CLAIMS.computeIfAbsent(kind + "@" + pos.dimension(), k -> new HashMap<>());
        m.put(new Claim(pack(pos.x(), pos.y(), pos.z()), slot), now);
        int n = 0;
        for (Iterator<Map.Entry<Claim, Long>> it = m.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Claim, Long> e = it.next();
            if (Math.abs(now - e.getValue()) > ttl) {
                it.remove();
                continue;
            }
            long p = e.getKey().pos();
            if (Math.abs(unpackX(p) - pos.x()) <= radius && Math.abs(unpackY(p) - pos.y()) <= radius && Math.abs(unpackZ(p) - pos.z()) <= radius) {
                n++;
            }
        }
        return Math.max(1, n);
    }

    /** Tests only. */
    public static synchronized void clear() {
        CLAIMS.clear();
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static int unpackX(long p) {
        return (int) (p >> 38) << 6 >> 6;
    }

    private static int unpackZ(long p) {
        return (int) ((p >> 12) & 0x3FFFFFF) << 6 >> 6;
    }

    private static int unpackY(long p) {
        return (int) (p & 0xFFF) << 20 >> 20;
    }
}
