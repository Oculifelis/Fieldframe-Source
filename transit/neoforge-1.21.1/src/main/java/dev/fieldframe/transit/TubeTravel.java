package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moves travellers through tubes, server side. A traveller follows its route's points at the drive's speed with no
 * physics (its eyes stay in the tube, so walls never suffocate it); the client follows by teleports. A broken tube
 * ahead ends the trip where the traveller is; logging out or the server stopping ends it at the exit, so no one is
 * saved inside a wall. After a trip the traveller is not taken in again for the drive's {@code cooldown} ticks
 * ({@link #COOLDOWN} by default). Entity types in the tag {@code fieldframe_transit:no_tube_travel} never ride.
 * A traveller saved mid-trip (its chunk unloaded) carries its exit in its data; when it is loaded again it is let out
 * at that exit, or at the nearest free spot when the exit is gone, never left inside the tube.
 */
public final class TubeTravel {
    private TubeTravel() {
    }

    static final int COOLDOWN = 40;
    /** Entity types tubes never take in (shipped empty; packs add to it). */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> NO_TUBE_TRAVEL =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Transit.MOD_ID, "no_tube_travel"));
    private static final String COOLDOWN_KEY = Transit.MOD_ID + ":cooldown";
    /** Exit mouth of the trip under way, kept in the traveller's data in case it is saved mid-trip. */
    private static final String TRIP_EXIT = Transit.MOD_ID + ":trip_exit";
    private static final String TRIP_FACING = Transit.MOD_ID + ":trip_facing";
    /** Travellers loaded back mid-trip, let out on the next tick. */
    private static final List<Entity> RESCUE = new ArrayList<>();
    private static final Map<Entity, Trip> TRIPS = new IdentityHashMap<>();
    /** The pale air trail a traveller leaves in the glass. */
    private static final DustParticleOptions TRAIL = new DustParticleOptions(new org.joml.Vector3f(191 / 255f, 239 / 255f, 1f), 0.7f);

    private static final class Trip {
        final ServerLevel level;
        final TubeRoute route;
        final double speed;
        final double length;
        final int cooldown;
        double progress;
        boolean holding;

        Trip(ServerLevel level, TubeRoute route, double speed, int cooldown) {
            this.level = level;
            this.route = route;
            this.speed = speed;
            this.length = route.length();
            this.cooldown = cooldown;
        }
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (Map.Entry<Entity, Trip> t : List.copyOf(TRIPS.entrySet())) {
                arriveAnyway(t.getKey(), t.getValue());
            }
            TRIPS.clear();
            RESCUE.clear();
            TubeDrive.clear();
            StopPanel.clear();
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            Trip t = TRIPS.get(e.getEntity());
            if (t != null) {
                arriveAnyway(e.getEntity(), t);
            }
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel && e.getEntity().getPersistentData().contains(TRIP_EXIT) && !TRIPS.containsKey(e.getEntity())) {
                RESCUE.add(e.getEntity());
            }
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (TRIPS.containsKey(e.getEntity()) && (e.getSource().is(DamageTypes.IN_WALL) || e.getSource().is(DamageTypeTags.IS_FALL))) {
                e.setCanceled(true);
            }
        });
    }

    public static boolean travelling(Entity e) {
        return TRIPS.containsKey(e);
    }

    public static int count() {
        return TRIPS.size();
    }

    /** Living things only (never items, arrows or minecarts, nor the no_tube_travel tag), not riding or ridden, not just out of a tube. */
    static boolean canEnter(Entity e, long gameTime) {
        if (!(e instanceof LivingEntity) || e.getType().is(NO_TUBE_TRAVEL) || !e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle() || TRIPS.containsKey(e)) {
            return false;
        }
        return (e.getPersistentData().contains(COOLDOWN_KEY) ? e.getPersistentData().getLong(COOLDOWN_KEY) : Long.MIN_VALUE) <= gameTime;
    }

    static void start(ServerLevel level, Entity e, TubeRoute route, double speed) {
        start(level, e, route, speed, COOLDOWN);
    }

    static void start(ServerLevel level, Entity e, TubeRoute route, double speed, int cooldown) {
        Trip t = new Trip(level, route, speed, cooldown);
        TRIPS.put(e, t);
        e.getPersistentData().putLong(TRIP_EXIT, route.exit().asLong());
        e.getPersistentData().putInt(TRIP_FACING, route.exitFacing().get3DDataValue());
        if (e instanceof Mob m) {
            m.getNavigation().stop();
        }
        Vec3 in = route.points().get(0);
        place(e, in);
        level.playSound(null, route.guards().get(0), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.5f, 1.6f);
        level.playSound(null, route.guards().get(0), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 0.35f, 1.4f);
        level.sendParticles(ParticleTypes.POOF, in.x, in.y - 0.3, in.z, 10, 0.25, 0.25, 0.25, 0.04);
    }

    private static void tick() {
        if (!RESCUE.isEmpty()) {
            for (Entity e : List.copyOf(RESCUE)) {
                rescue(e);
            }
            RESCUE.clear();
        }
        if (TRIPS.isEmpty()) {
            return;
        }
        for (Map.Entry<Entity, Trip> en : new ArrayList<>(TRIPS.entrySet())) {
            Entity e = en.getKey();
            Trip t = en.getValue();
            if (e.isRemoved() || e.level() != t.level) {
                // An unloaded traveller keeps its trip in its data, to be let out when it loads again.
                TRIPS.remove(e);
                e.noPhysics = false;
                if (!e.isRemoved()) {
                    endTrip(e);
                }
                continue;
            }
            t.progress += t.speed;
            if (t.progress >= t.length) {
                if (!t.level.isLoaded(t.route.exit())) {
                    // The exit's chunk unloaded: wait in the tube rather than load it.
                    t.progress = t.length;
                    continue;
                }
                Vec3 spot = freeSpot(e, t);
                if (spot != null) {
                    arrive(e, t, spot);
                } else if (!(t.level.getBlockState(t.route.exit()).getBlock() instanceof TubeMouthBlock)) {
                    // The exit mouth was broken while the traveller waited: the trip ends where it is.
                    TRIPS.remove(e);
                    e.noPhysics = false;
                    endTrip(e);
                    cooldown(e, t.level, t.cooldown);
                } else {
                    // The exit was blocked during the trip: wait inside the exit mouth until it clears.
                    t.progress = t.length;
                    List<Vec3> pts = t.route.points();
                    place(e, pts.get(pts.size() - 2));
                    if (!t.holding && e instanceof Player p) {
                        p.displayClientMessage(net.minecraft.network.chat.Component.translatable(Transit.MOD_ID + ".mouth.route.exit_blocked"), true);
                    }
                    t.holding = true;
                }
                continue;
            }
            List<Vec3> pts = t.route.points();
            double left = t.progress;
            int i = 0;
            while (i < pts.size() - 2 && left > pts.get(i).distanceTo(pts.get(i + 1))) {
                left -= pts.get(i).distanceTo(pts.get(i + 1));
                i++;
            }
            // The block being entered must still be part of the line.
            BlockPos ahead = t.route.guards().get(Math.min(i + 1, t.route.guards().size() - 1));
            if (!t.level.isLoaded(ahead)) {
                // The chunk ahead unloaded: wait where the traveller is rather than load it.
                t.progress -= t.speed;
                continue;
            }
            Block b = t.level.getBlockState(ahead).getBlock();
            if (!(b instanceof TubeBlock) && !(b instanceof TubeMouthBlock) && !(b instanceof TubeBodyBlock)) {
                TRIPS.remove(e);
                e.noPhysics = false;
                endTrip(e);
                e.setDeltaMovement(Vec3.ZERO);
                cooldown(e, t.level, t.cooldown);
                continue;
            }
            Vec3 a = pts.get(i);
            Vec3 c = pts.get(i + 1);
            double seg = a.distanceTo(c);
            Vec3 was = e.position().add(0, e.getEyeHeight() - 0.35, 0);
            place(e, seg <= 0 ? c : a.lerp(c, Math.min(1, left / seg)));
            // A rush of air behind the traveller, inside the glass.
            t.level.sendParticles(TRAIL, was.x, was.y, was.z, 3, 0.12, 0.12, 0.12, 0);
        }
    }

    /** Puts the traveller's eyes on the point. */
    private static void place(Entity e, Vec3 p) {
        e.noPhysics = true;
        e.setDeltaMovement(Vec3.ZERO);
        e.resetFallDistance();
        e.teleportTo(p.x, p.y - e.getEyeHeight(), p.z);
    }

    /** Where the traveller stands after leaving the exit mouth. Out of a downward mouth it hangs from it (head just below) and drops. */
    private static Vec3 exitSpot(Entity e, TubeRoute r) {
        return exitSpot(e, r.exit(), r.exitFacing());
    }

    private static Vec3 exitSpot(Entity e, BlockPos exit, Direction f) {
        BlockPos out = exit.relative(f);
        return new Vec3(out.getX() + 0.5, out.getY() + (f == Direction.DOWN ? 1 - e.getBbHeight() : 0), out.getZ() + 0.5);
    }

    private static boolean fits(Entity e, ServerLevel level, Vec3 at) {
        return level.noCollision(e, e.getDimensions(e.getPose()).makeBoundingBox(at));
    }

    /** True when the whole of {@code e} fits outside the route's exit mouth. */
    static boolean exitFits(ServerLevel level, Entity e, TubeRoute route) {
        return fits(e, level, exitSpot(e, route));
    }

    /** The exit spot, or up to two blocks above it, where the traveller fits; null when none does. */
    private static Vec3 freeSpot(Entity e, Trip t) {
        return freeSpot(e, t.level, t.route.exit(), t.route.exitFacing());
    }

    private static Vec3 freeSpot(Entity e, ServerLevel level, BlockPos exit, Direction f) {
        Vec3 at = exitSpot(e, exit, f);
        for (int up = 0; up <= 2; up++) {
            Vec3 c = at.add(0, up, 0);
            if (fits(e, level, c)) {
                return c;
            }
        }
        return null;
    }

    /** Logging out or the server stopping: out at the exit, a free spot if there is one. */
    private static void arriveAnyway(Entity e, Trip t) {
        Vec3 spot = freeSpot(e, t);
        arrive(e, t, spot != null ? spot : exitSpot(e, t.route));
    }

    private static void arrive(Entity e, Trip t, Vec3 at) {
        TRIPS.remove(e);
        e.noPhysics = false;
        endTrip(e);
        Direction f = t.route.exitFacing();
        BlockPos out = t.route.exit().relative(f);
        float yaw = f.getAxis().isHorizontal() ? f.toYRot() : e.getYRot();
        e.teleportTo(t.level, at.x, at.y, at.z, Set.of(), yaw, e.getXRot());
        e.setDeltaMovement(new Vec3(f.getStepX(), Math.max(0, f.getStepY()), f.getStepZ()).scale(0.25));
        e.hurtMarked = true;
        e.resetFallDistance();
        cooldown(e, t.level, t.cooldown);
        t.level.playSound(null, out, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.5f, 1.6f);
        t.level.playSound(null, out, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 0.35f, 1.1f);
        t.level.sendParticles(ParticleTypes.POOF, at.x - f.getStepX() * 0.4, at.y + 0.6, at.z - f.getStepZ() * 0.4, 12, 0.25, 0.3, 0.25, 0.05);
        if (e instanceof Player) {
            e.setYHeadRot(yaw);
        }
    }

    private static void endTrip(Entity e) {
        e.getPersistentData().remove(TRIP_EXIT);
        e.getPersistentData().remove(TRIP_FACING);
    }

    /**
     * A traveller loaded back mid-trip: out at its exit when that mouth is still there and loaded, else to the nearest
     * spot within three blocks where it fits (or where it is, if it already fits there).
     */
    static void rescue(Entity e) {
        if (e.isRemoved() || TRIPS.containsKey(e) || !e.getPersistentData().contains(TRIP_EXIT) || !(e.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos exit = BlockPos.of(e.getPersistentData().getLong(TRIP_EXIT));
        Direction f = Direction.from3DDataValue(e.getPersistentData().getInt(TRIP_FACING));
        endTrip(e);
        e.noPhysics = false;
        cooldown(e, level, COOLDOWN);
        Vec3 spot = null;
        if (level.isLoaded(exit) && level.getBlockState(exit).getBlock() instanceof TubeMouthBlock
                && level.getBlockState(exit).getValue(TubeMouthBlock.FACING) == f) {
            spot = freeSpot(e, level, exit, f);
        }
        if (spot == null) {
            spot = nearFree(e, level);
        }
        if (spot != null) {
            e.teleportTo(spot.x, spot.y, spot.z);
            e.setDeltaMovement(Vec3.ZERO);
            e.resetFallDistance();
        }
    }

    /** Where the entity is if it fits there, else the nearest block-centred spot within three blocks where it fits. */
    private static Vec3 nearFree(Entity e, ServerLevel level) {
        if (fits(e, level, e.position())) {
            return e.position();
        }
        BlockPos at = e.blockPosition();
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;
        for (int dy = -1; dy <= 3; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = at.offset(dx, dy, dz);
                    if (!level.isLoaded(p)) {
                        continue;
                    }
                    Vec3 c = new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                    double d = c.distanceToSqr(e.position());
                    if (d < bestD && fits(e, level, c)) {
                        best = c;
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    /** True when the entity, where it stands, touches no block (for tests). */
    static boolean fitsWhereItIs(Entity e) {
        return e.level() instanceof ServerLevel level && fits(e, level, e.position());
    }

    static boolean midTripInData(Entity e) {
        return e.getPersistentData().contains(TRIP_EXIT);
    }

    /** Marks an entity as saved mid-trip towards this exit, the way a chunk unload leaves it (for tests). */
    static void markMidTrip(Entity e, BlockPos exit, Direction facing) {
        e.getPersistentData().putLong(TRIP_EXIT, exit.asLong());
        e.getPersistentData().putInt(TRIP_FACING, facing.get3DDataValue());
    }

    private static void cooldown(Entity e, ServerLevel level, int ticks) {
        e.getPersistentData().putLong(COOLDOWN_KEY, level.getGameTime() + ticks);
    }

    /** Game time until which this entity may not ride again. */
    static long cooldownUntil(Entity e) {
        return e.getPersistentData().contains(COOLDOWN_KEY) ? e.getPersistentData().getLong(COOLDOWN_KEY) : Long.MIN_VALUE;
    }
}
