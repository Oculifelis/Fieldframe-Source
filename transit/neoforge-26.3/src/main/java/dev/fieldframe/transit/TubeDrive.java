package dev.fieldframe.transit;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.BindingSpec;
import dev.fieldframe.api.module.ModuleBehavior;
import dev.fieldframe.api.module.ModuleCategory;
import dev.fieldframe.api.module.ModuleContext;
import dev.fieldframe.api.module.ModuleDefinition;
import dev.fieldframe.api.module.TickPhase;
import dev.fieldframe.api.module.TunableSpec;
import dev.fieldframe.api.status.Status;
import dev.fieldframe.api.world.WorldPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tube Drive: a module on a chassis side that powers the Tube Mouth in front of it. It fills its own charge from the
 * chassis's RF ({@code charge_rf_per_tick} times the chassis speed, up to {@code charge_capacity}); a trip from that mouth takes
 * {@code rf_per_trip} plus {@code rf_per_block} for every tube block, all at the start. Travel speed is {@code speed}
 * blocks a tick times the chassis speed (Speed upgrades). Each chassis tier above Basic adds {@code capacity_per_tier}
 * to the charge and {@code length_per_tier} to {@code max_length}, so a tier kit makes the drive hold more and push
 * farther. Its optional {@code enable} signal (unbound: on) lets a
 * control circuit close the entrance.
 * <p>
 * Each drive announces itself every tick under the position of the block it faces ({@link #at}), the way the
 * Starcore's modules find their plasma; a mouth with no drive announced in the last {@link #STALE} ticks has no power.
 */
public final class TubeDrive implements ModuleBehavior {
    public static final FfId ID = FfId.of(Transit.MOD_ID, "tube_drive");
    public static final FfId MANUAL = FfId.of(Transit.MOD_ID, "tubes");
    static final int STALE = 10;
    static final long MAX_CAPACITY = 100_000_000;
    static final int MAX_LENGTH = 16_384;

    private static final Map<WorldPos, TubeDrive> DRIVES = new ConcurrentHashMap<>();

    private long charge;
    private long capacity = 20_000;
    private long lastSeen = Long.MIN_VALUE;
    private boolean enabled = true;
    private double speed = 0.8;
    private double perTrip;
    private double perBlock;
    private int maxLength = 160;
    private int trips;
    private int cooldown = TubeTravel.COOLDOWN;
    private WorldPos chassis;

    /** Ticks a traveller this drive sent waits before a tube takes it in again ({@code cooldown} tunable). */
    public int cooldown() {
        return cooldown;
    }

    static void register() {
        FieldframeRegistry.registerModule(ModuleDefinition.builder(ID)
                .category(ModuleCategory.WORLD)
                .phase(TickPhase.CONTROL)
                .binding(BindingSpec.signalIn("enable"))
                .tunable(TunableSpec.of("charge_capacity", 0, 10_000_000, 20_000, "RF"))
                .tunable(TunableSpec.of("capacity_per_tier", 0, 10_000_000, 20_000, "RF"))
                .tunable(TunableSpec.of("charge_rf_per_tick", 0, 100_000, 200, "RF/t"))
                .tunable(TunableSpec.of("rf_per_trip", 0, 1_000_000, 200, "RF"))
                .tunable(TunableSpec.of("rf_per_block", 0, 100_000, 20, "RF"))
                .tunable(TunableSpec.of("speed", 0.05, 4, 0.8, "blocks/t"))
                .tunable(TunableSpec.of("max_length", 2, 4_096, 160, "blocks"))
                .tunable(TunableSpec.of("length_per_tier", 0, 4_096, 128, "blocks"))
                .tunable(TunableSpec.of("cooldown", 0, 1_200, TubeTravel.COOLDOWN, "ticks"))
                .behavior(def -> new TubeDrive())
                .manualEntry(MANUAL)
                .presentation(new FfData().putString("face_texture", Transit.MOD_ID + ":block/module/tube_drive"))
                .build(), Transit.MOD_ID);
    }

    /** The drive facing the block at {@code mouth}, if it ticked within the last {@link #STALE} ticks. */
    public static TubeDrive at(WorldPos mouth, long gameTime) {
        TubeDrive d = DRIVES.get(mouth);
        return d != null && gameTime - d.lastSeen <= STALE ? d : null;
    }

    static void clear() {
        DRIVES.clear();
    }

    @Override
    public void tick(ModuleContext ctx) {
        WorldPos pos = ctx.world().position();
        if (pos == null) {
            return;
        }
        WorldDir dir = ctx.worldDirection();
        WorldPos front = new WorldPos(pos.dimension(), pos.x() + dir.dx, pos.y() + dir.dy, pos.z() + dir.dz);
        DRIVES.put(front, this);
        chassis = pos;
        lastSeen = ctx.gameTime();
        int tier = ctx.chassisTier();
        capacity = Math.min(MAX_CAPACITY, Math.round(TripCost.atTier(ctx.tunable("charge_capacity"), ctx.tunable("capacity_per_tier"), tier)));
        speed = TripCost.speed(ctx.tunable("speed"), ctx.chassisSpeed());
        perTrip = ctx.tunable("rf_per_trip");
        perBlock = ctx.tunable("rf_per_block");
        maxLength = (int) Math.min(MAX_LENGTH, Math.round(TripCost.atTier(ctx.tunable("max_length"), ctx.tunable("length_per_tier"), tier)));
        cooldown = (int) Math.round(ctx.tunable("cooldown"));
        enabled = ctx.enabledBy("enable");
        charge = Math.min(charge, capacity);
        long want = Math.min(Math.round(ctx.tunable("charge_rf_per_tick") * Math.max(0, ctx.chassisSpeed())), capacity - charge);
        long take = Math.min(want, ctx.energy().stored());
        if (take > 0 && ctx.energy().consume(take)) {
            charge += take;
        }
        if (!enabled) {
            ctx.setStatus(Status.of("TUBE_DRIVE_OFF", Status.Severity.IDLE));
        } else if (charge < cost(1)) {
            ctx.setStatus(Status.of("TUBE_DRIVE_CHARGING", Status.Severity.BLOCKED, String.valueOf(charge), String.valueOf(capacity)));
        } else {
            ctx.setStatus(Status.of("TUBE_DRIVE_READY", Status.Severity.WORKING, String.valueOf(charge), String.valueOf(capacity),
                    String.valueOf(trips)));
        }
    }

    @Override
    public void onRemoved(ModuleContext ctx) {
        DRIVES.values().removeIf(d -> d == this);
    }

    /** RF a trip through {@code tubes} tube blocks costs from this drive. */
    public long cost(int tubes) {
        return TripCost.rf(tubes, perTrip, perBlock);
    }

    /** Takes the trip's RF if the drive is on and has it. */
    boolean pay(int tubes) {
        long c = cost(tubes);
        if (!enabled || charge < c) {
            return false;
        }
        charge -= c;
        trips++;
        return true;
    }

    public long charge() {
        return charge;
    }

    /** Trips paid since the module was installed. */
    public int trips() {
        return trips;
    }

    public boolean enabled() {
        return enabled;
    }

    public double speed() {
        return speed;
    }

    /** Most RF the drive holds, with its chassis tier counted. */
    public long capacity() {
        return capacity;
    }

    /** Where the drive's chassis is (null before its first tick); a Stop Panel on it picks the riders' stops. */
    public WorldPos chassis() {
        return chassis;
    }

    public int maxLength() {
        return maxLength;
    }

    @Override
    public FfData save() {
        return new FfData().putLong("charge", charge).putInt("trips", trips);
    }

    @Override
    public void load(FfData data) {
        charge = Math.max(0, data.getLong("charge", 0));
        trips = (int) data.getLong("trips", 0);
    }

    @Override
    public String detail() {
        return charge + " / " + capacity + " RF";
    }
}
