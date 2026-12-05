package dev.fieldframe.core.modules.power;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.ModuleBehavior;
import dev.fieldframe.api.module.ModuleContext;
import dev.fieldframe.api.status.Status;
import dev.fieldframe.api.status.Statuses;
import dev.fieldframe.api.world.WorldPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Wireless power. Field Coils on a chassis open a cube-shaped field around it, {@code 2 * radius_per_coil * n + 1}
 * blocks wide for {@code n} coils on that chassis (9, 17, 25 ... 49 with the default radius of 4). Every coil moves up
 * to its {@code rf_per_tick} from the chassis buffer into the field's pool each tick. A Field Receiver on any other
 * chassis inside a field pulls up to its {@code rf_per_tick} from the pool into its own buffer.
 * <p>
 * Fields live in memory only ({@link #FIELDS}); a field nobody refreshed for {@link #TTL} ticks is dropped, so removed or
 * unloaded coils stop powering anything. A restart loses at most what sat in the pools (one tick's worth).
 */
public final class FieldCoil {
    private FieldCoil() {
    }

    public static final FfId FIELD_COIL = FfId.ff("field_coil");
    public static final FfId FIELD_RECEIVER = FfId.ff("field_receiver");
    /** Ticks a field outlives its last refresh. */
    public static final long TTL = 40;

    /** One coil chassis' field. */
    static final class Field {
        final int x, y, z;
        int radius;
        long pool;
        long cap;
        long seen;

        Field(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        boolean contains(WorldPos p) {
            return Math.abs(p.x() - x) <= radius && Math.abs(p.y() - y) <= radius && Math.abs(p.z() - z) <= radius;
        }
    }

    private static final Map<String, Map<Long, Field>> FIELDS = new HashMap<>();

    /** Field width in blocks for {@code coils} coils of the given radius each. */
    public static int width(int coils, int radiusPerCoil) {
        return 2 * radiusPerCoil * coils + 1;
    }

    /** Refreshes the field of the chassis at {@code pos}; returns how much RF its pool can still take. */
    static synchronized long refresh(WorldPos pos, int radius, long cap, long now) {
        Field f = FIELDS.computeIfAbsent(pos.dimension(), k -> new HashMap<>())
                .computeIfAbsent(pack(pos.x(), pos.y(), pos.z()), k -> new Field(pos.x(), pos.y(), pos.z()));
        f.radius = radius;
        f.cap = cap;
        f.seen = now;
        if (f.pool > cap) {
            f.pool = cap;
        }
        return Math.max(0, cap - f.pool);
    }

    static synchronized void deposit(WorldPos pos, long rf) {
        Map<Long, Field> m = FIELDS.get(pos.dimension());
        Field f = m == null ? null : m.get(pack(pos.x(), pos.y(), pos.z()));
        if (f != null) {
            f.pool = Math.min(f.cap, f.pool + rf);
        }
    }

    /** RF waiting in the field of the chassis at {@code pos}, or -1 when it has none. */
    public static synchronized long pool(WorldPos pos) {
        Map<Long, Field> m = FIELDS.get(pos.dimension());
        Field f = m == null ? null : m.get(pack(pos.x(), pos.y(), pos.z()));
        return f == null ? -1 : f.pool;
    }

    /**
     * Takes up to {@code want} RF for a receiver at {@code pos} from the fresh fields covering it (never its own
     * chassis' field), fullest first. Returns {@code {taken, fieldsInRange}}.
     */
    static synchronized long[] take(WorldPos pos, long want, long now) {
        Map<Long, Field> m = FIELDS.get(pos.dimension());
        if (m == null) {
            return new long[]{0, 0};
        }
        List<Field> covering = new ArrayList<>();
        for (Iterator<Field> it = m.values().iterator(); it.hasNext(); ) {
            Field f = it.next();
            if (Math.abs(now - f.seen) > TTL) {
                it.remove();
                continue;
            }
            if (f.x == pos.x() && f.y == pos.y() && f.z == pos.z()) {
                continue;
            }
            if (f.contains(pos)) {
                covering.add(f);
            }
        }
        covering.sort((a, b) -> Long.compare(b.pool, a.pool));
        long taken = 0;
        for (Field f : covering) {
            if (taken >= want) {
                break;
            }
            long t = Math.min(f.pool, want - taken);
            f.pool -= t;
            taken += t;
        }
        return new long[]{taken, covering.size()};
    }

    /** Tests only. */
    public static synchronized void clear() {
        FIELDS.clear();
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    /** Field radius for a chassis holding {@code coils} coils, using the current (possibly pack-tuned) radius. */
    public static int radiusFor(int coils) {
        dev.fieldframe.api.module.ModuleDefinition def = dev.fieldframe.api.FieldframeRegistry.module(FIELD_COIL);
        if (def == null || coils <= 0) {
            return 0;
        }
        return (int) Math.round(dev.fieldframe.api.FieldframeRegistry.tunable(def, "radius_per_coil")) * coils;
    }

    static int coilsOn(ModuleContext ctx) {
        int n = 0;
        for (ModuleContext.Peer p : ctx.chassis().peers()) {
            if (p.definition() != null && FIELD_COIL.equals(p.definition().id())) {
                n++;
            }
        }
        return Math.max(1, n);
    }

    // ------------------------------------------------------------------ coil

    /** Field Coil: feeds its chassis' field from the chassis buffer. {@code enable} (optional) switches it off. */
    public static final class Coil implements ModuleBehavior {
        private long lastMoved;

        @Override
        public void tick(ModuleContext ctx) {
            WorldPos pos = ctx.world().position();
            if (pos == null) {
                ctx.setStatus(Statuses.NO_WORLD_ACCESS);
                return;
            }
            int n = coilsOn(ctx);
            int radius = (int) Math.round(ctx.tunable("radius_per_coil")) * n;
            long rate = Math.round(ctx.tunable("rf_per_tick"));
            long room = refresh(pos, radius, rate * n, ctx.gameTime());
            int width = 2 * radius + 1;
            if (!ctx.enabledBy("enable")) {
                lastMoved = 0;
                ctx.setStatus(Statuses.signalDisabled("enable"));
                return;
            }
            long move = Math.min(Math.min(rate, room), ctx.energy().stored());
            lastMoved = 0;
            if (move > 0 && ctx.energy().consume(move)) {
                deposit(pos, move);
                lastMoved = move;
            }
            if (lastMoved > 0) {
                ctx.setStatus(Status.of("FIELD_ACTIVE", Status.Severity.WORKING, String.valueOf(width), String.valueOf(lastMoved)));
            } else if (room <= 0) {
                ctx.setStatus(Status.of("FIELD_FULL", Status.Severity.IDLE, String.valueOf(width)));
            } else {
                ctx.setStatus(Status.of("FIELD_UNPOWERED", Status.Severity.IDLE, String.valueOf(width)));
            }
        }

        @Override
        public String detail() {
            return lastMoved + " RF/t into the field";
        }
    }

    // ------------------------------------------------------------------ receiver

    /** Field Receiver: pulls power from any Field Coil field its chassis stands in. */
    public static final class Receiver implements ModuleBehavior {
        private long lastGot;

        @Override
        public void tick(ModuleContext ctx) {
            WorldPos pos = ctx.world().position();
            if (pos == null) {
                ctx.setStatus(Statuses.NO_WORLD_ACCESS);
                return;
            }
            long room = ctx.energy().capacity() - ctx.energy().stored();
            long want = Math.min(Math.round(ctx.tunable("rf_per_tick")), room);
            lastGot = 0;
            if (want <= 0) {
                ctx.setStatus(Statuses.BUFFER_FULL);
                return;
            }
            long[] r = take(pos, want, ctx.gameTime());
            if (r[0] > 0) {
                long got = ctx.energy().generate(r[0]);
                lastGot = got;
                ctx.setStatus(Status.of("RECEIVING_FIELD", Status.Severity.WORKING, String.valueOf(got)));
            } else if (r[1] > 0) {
                ctx.setStatus(Status.of("FIELD_EMPTY", Status.Severity.IDLE));
            } else {
                ctx.setStatus(Status.of("NO_FIELD", Status.Severity.IDLE));
            }
        }

        @Override
        public String detail() {
            return lastGot + " RF/t from a field";
        }
    }
}
