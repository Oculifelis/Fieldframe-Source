package dev.fieldframe.transit;

import com.fundamentum.curve.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

/**
 * A curve about to be laid with Transit Tubes in hand, from the end picked first towards what the player points at:
 * another free end, or a new straight node on the face pointed at (turned so the curve comes in straight). The same
 * plan runs on the client for the preview and on the server to lay it, so what is shown is what is built.
 *
 * @param curve   the curve, or null when there is nothing to show
 * @param to      the end it reaches
 * @param newNode a new node goes at {@code to.pos()}
 * @param cost    tubes it takes (its length rounded up, plus one for a new node)
 * @param problem why it cannot be laid (a lang key suffix), or null
 */
public record TubePlan(TubeEnd from, Curve curve, TubeEnd to, boolean newNode, int cost, String problem) {

    static TubePlan refused(TubeEnd from, Curve curve, TubeEnd to, String problem) {
        return new TubePlan(from, curve, to, false, 0, problem);
    }

    public boolean ok() {
        return problem == null;
    }

    /** From {@code from} towards the block face the player points at. */
    public static TubePlan toward(Level level, TubeEnd from, BlockHitResult hit) {
        TubePartEntity start = Tubes.part(level, from.pos());
        if (start == null || !start.free(from.dir())) {
            return refused(from, null, null, "from_gone");
        }
        BlockPos pos = hit.getBlockPos();
        if (Tubes.part(level, pos) != null) {
            if (pos.equals(from.pos())) {
                return refused(from, null, null, "same_part");
            }
            Direction end = Tubes.endAt(level, pos, hit.getDirection(), hit.getLocation());
            TubeEnd to = new TubeEnd(pos, end);
            if (!Tubes.part(level, pos).free(end)) {
                return refused(from, null, to, "end_taken");
            }
            return check(level, from, to, false);
        }
        if (!level.getBlockState(pos).canBeReplaced()) {
            pos = pos.relative(hit.getDirection());
        }
        if (!level.getBlockState(pos).canBeReplaced() || !level.isInWorldBounds(pos)) {
            return refused(from, null, null, "blocked");
        }
        // The new node's end that takes the curve faces back towards where it comes from.
        Curve.Vec toFrom = from.face().sub(new Curve.Vec(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)).normalize();
        Direction best = Direction.UP;
        double bestDot = -2;
        for (Direction d : Direction.values()) {
            double dot = toFrom.dot(new Curve.Vec(d.getStepX(), d.getStepY(), d.getStepZ()));
            if (dot > bestDot) {
                bestDot = dot;
                best = d;
            }
        }
        return check(level, from, new TubeEnd(pos, best), true);
    }

    /**
     * Whether a curve from {@code from} to {@code to} can be laid: short enough, bent gently enough, and through free
     * space. With {@code newNode}, {@code to.pos()} is empty now and gets a node.
     */
    public static TubePlan check(Level level, TubeEnd from, TubeEnd to, boolean newNode) {
        Curve c = Tubes.curve(from, to);
        if (c.length() > TransitConfig.maxCurveLength()) {
            return refused(from, c, to, "too_long");
        }
        if (c.length() > 1e-3 && (c.minRadius() < TransitConfig.minBendRadius() || turnsBack(c))) {
            return refused(from, c, to, "too_sharp");
        }
        Map<BlockPos, List<AABB>> cells = Tubes.bodies(c, from.pos(), to.pos());
        for (BlockPos cell : cells.keySet()) {
            if (!level.isLoaded(cell)) {
                return refused(from, c, to, "unloaded");
            }
            BlockState s = level.getBlockState(cell);
            if (!s.canBeReplaced() || !level.isInWorldBounds(cell)) {
                return refused(from, c, to, "blocked");
            }
        }
        int cost = (int) Math.ceil(c.length() - 1e-6) + (newNode ? 1 : 0);
        return new TubePlan(from, c, to, newNode, cost, null);
    }

    /** A curve that doubles back on itself (an end pointing away from the other) bends through a point. */
    private static boolean turnsBack(Curve c) {
        List<Curve.Frame> fs = c.frames(0.25);
        for (int i = 1; i < fs.size(); i++) {
            if (fs.get(i).tangent().dot(fs.get(i - 1).tangent()) < 0.5) {
                return true;
            }
        }
        return false;
    }

    /** Points along the curve, for the preview. */
    public List<Vec3> preview(double step) {
        return curve == null ? List.of() : curve.points(step).stream().map(TubeEnd::vec).toList();
    }
}
