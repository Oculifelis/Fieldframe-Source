package dev.fieldframe.neoforge.chassis;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * Remembers for up to a second whether an owner may act at a position, so a machine that looks every tick does not
 * raise an event every tick. A new or lifted claim counts within that second.
 */
final class ClaimChecks {
    private static final int KEEP_TICKS = 20;
    private static final Map<ServerLevel, Answers> ANSWERS = new WeakHashMap<>();

    private ClaimChecks() {
    }

    private static final class Answers {
        private long since;
        private final Map<UUID, Map<Long, Boolean>> byOwner = new HashMap<>();
    }

    static synchronized boolean allowed(ServerLevel level, UUID owner, BlockPos p, BooleanSupplier ask) {
        long now = level.getGameTime();
        Answers a = ANSWERS.computeIfAbsent(level, l -> new Answers());
        if (now < a.since || now - a.since >= KEEP_TICKS) {
            a.byOwner.clear();
            a.since = now;
        }
        long at = p.asLong();
        Map<Long, Boolean> mine = a.byOwner.computeIfAbsent(owner, o -> new HashMap<>());
        Boolean known = mine.get(at);
        if (known == null) {
            known = ask.getAsBoolean();
            mine.put(at, known);
        }
        return known;
    }

    /** The level is closing. */
    static synchronized void forget(net.minecraft.world.level.LevelAccessor level) {
        ANSWERS.remove(level);
    }
}
