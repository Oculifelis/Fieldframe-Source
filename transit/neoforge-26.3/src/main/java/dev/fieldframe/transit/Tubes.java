package dev.fieldframe.transit;

import com.fundamentum.curve.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Laying and removing tube curves. A curve joins two free ends; it leaves each end straight (a Fundamentum
 * {@link Curve}). The blocks it passes through hold invisible Tube Body blocks, so it can be walked on, bumped into
 * and broken anywhere; breaking any part of it (a body, or the node or mouth at either end) removes the whole curve
 * and drops the tubes it cost. Ends that touch are joined with no curve at all.
 */
public final class Tubes {
    private Tubes() {
    }

    /** Collision radius of a curve (its glass is drawn a little wider). */
    public static final double BODY_RADIUS = 0.34;
    /** Server thread: set while a curve's bodies are removed, so breaking them does not remove it again. */
    private static boolean removing;

    public static TubePartEntity part(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TubePartEntity p ? p : null;
    }

    /** The curve from end {@code a} to end {@code b} (the same both ways round). */
    public static Curve curve(TubeEnd a, TubeEnd b) {
        return Curve.between(a.face(), a.out(), b.face(), b.out());
    }

    /**
     * The blocks a curve passes through (not the two parts it joins), each with the boxes of the curve inside it, in
     * that block's own coordinates.
     */
    public static Map<BlockPos, List<AABB>> bodies(Curve c, BlockPos a, BlockPos b) {
        Map<BlockPos, List<AABB>> out = new LinkedHashMap<>();
        if (c.length() < 1e-3) {
            return out;
        }
        double r = BODY_RADIUS;
        for (Curve.Vec p : c.points(0.2)) {
            AABB box = new AABB(p.x() - r, p.y() - r, p.z() - r, p.x() + r, p.y() + r, p.z() + r);
            BlockPos.betweenClosedStream(BlockPos.containing(box.minX, box.minY, box.minZ),
                    BlockPos.containing(box.maxX - 1e-6, box.maxY - 1e-6, box.maxZ - 1e-6)).forEach(cell -> {
                if (cell.equals(a) || cell.equals(b)) {
                    return;
                }
                AABB inCell = box.intersect(new AABB(cell)).move(-cell.getX(), -cell.getY(), -cell.getZ());
                if (inCell.getXsize() > 1e-3 && inCell.getYsize() > 1e-3 && inCell.getZsize() > 1e-3) {
                    out.computeIfAbsent(cell.immutable(), k -> new ArrayList<>()).add(inCell);
                }
            });
        }
        return out;
    }

    /**
     * Joins two free ends with a curve (no checks: see {@link TubePlan#check}). {@code paid} tubes come back when the
     * curve is broken. Returns false when either end is gone or taken.
     */
    public static boolean lay(Level level, TubeEnd from, TubeEnd to, int paid) {
        TubePartEntity a = part(level, from.pos());
        TubePartEntity b = part(level, to.pos());
        if (a == null || b == null || a == b || !a.free(from.dir()) || !b.free(to.dir())) {
            return false;
        }
        BlockState body = TrContent.BODY.get().defaultBlockState();
        for (Map.Entry<BlockPos, List<AABB>> e : bodies(curve(from, to), from.pos(), to.pos()).entrySet()) {
            level.setBlock(e.getKey(), body, Block.UPDATE_ALL);
            if (level.getBlockEntity(e.getKey()) instanceof TubeBodyEntity be) {
                be.set(from, e.getValue());
            }
        }
        a.put(from.dir(), new TubePartEntity.Link(to, true, paid));
        b.put(to.dir(), new TubePartEntity.Link(from, false, 0));
        level.playSound(null, to.pos(), SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 0.8f, 1.2f);
        return true;
    }

    /**
     * Removes the curve at {@code end} (and its bodies) from both ends, dropping the tubes it cost at {@code dropAt}.
     */
    public static void disconnect(Level level, TubeEnd end, BlockPos dropAt) {
        TubePartEntity p = part(level, end.pos());
        TubePartEntity.Link l = p == null ? null : p.link(end.dir());
        if (l == null) {
            return;
        }
        p.remove(end.dir());
        TubePartEntity q = part(level, l.other().pos());
        TubePartEntity.Link back = q == null ? null : q.remove(l.other().dir());
        TubeEnd owner = l.owner() ? end : l.other();
        int paid = l.owner() ? l.paid() : back == null ? 0 : back.paid();
        boolean was = removing;
        removing = true;
        try {
            for (BlockPos cell : bodies(curve(end, l.other()), end.pos(), l.other().pos()).keySet()) {
                if (level.getBlockEntity(cell) instanceof TubeBodyEntity be && owner.equals(be.owner())) {
                    level.setBlock(cell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        } finally {
            removing = was;
        }
        Vec3 at = Vec3.atCenterOf(dropAt);
        while (paid > 0) {
            int n = Math.min(64, paid);
            Block.popResource(level, BlockPos.containing(at), new ItemStack(TrContent.TUBE_ITEM.get(), n));
            paid -= n;
        }
    }

    /** A body was broken: remove its whole curve (unless that is what is happening already). */
    static void bodyBroken(Level level, BlockPos pos, TubeEnd owner) {
        if (!removing && owner != null) {
            disconnect(level, owner, pos);
        }
    }

    /**
     * The end of the part at {@code pos} nearest where it was clicked, or null when it has no end there. On a node, a
     * click on a side face picks the nearer free end of its axis; with both axis ends taken it picks that side, a branch.
     */
    public static Direction endAt(BlockGetter level, BlockPos pos, Direction face, Vec3 hit) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof TubeMouthBlock) {
            return s.getValue(TubeMouthBlock.FACING).getOpposite();
        }
        if (s.getBlock() instanceof TubeBlock) {
            Direction.Axis axis = s.getValue(TubeBlock.AXIS);
            if (face.getAxis() == axis) {
                return face;
            }
            double along = hit.get(axis) - (pos.get(axis) + 0.5);
            Direction near = Direction.fromAxisAndDirection(axis, along >= 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            TubePartEntity p = part(level, pos);
            if (p == null || p.free(near)) {
                return near;
            }
            return p.free(near.getOpposite()) ? near.getOpposite() : face;
        }
        return null;
    }

    /** A part placed by hand joins any part whose free end touches one of its free ends, in line. */
    static void joinTouching(Level level, BlockPos pos) {
        TubePartEntity p = part(level, pos);
        if (p == null) {
            return;
        }
        for (Direction d : Direction.values()) {
            if (p.free(d) && p.joinsTouching(d)) {
                TubePartEntity n = part(level, pos.relative(d));
                if (n != null && n.free(d.getOpposite()) && n.joinsTouching(d.getOpposite())) {
                    lay(level, new TubeEnd(pos, d), new TubeEnd(pos.relative(d), d.getOpposite()), 0);
                }
            }
        }
    }
}
