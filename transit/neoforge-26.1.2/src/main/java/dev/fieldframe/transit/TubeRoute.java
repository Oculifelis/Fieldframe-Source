package dev.fieldframe.transit;

import com.fundamentum.curve.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A route through a tube line, found from an entrance mouth: out of its back, along each curve and straight through
 * each node, into the back of another mouth and out of its front. A route is refused when the line ends without a
 * mouth, runs into an unloaded chunk, is longer than the drive allows, or the exit is blocked.
 *
 * @param points  path the traveller's eyes follow: the entrance, along every curve and node, the exit mouth, the space
 *                in front
 * @param guards  for each point but the last, the block it is in (checked while travelling: a broken tube ends the trip)
 * @param tubes   length of tube passed, in blocks rounded up (what the trip costs per block)
 * @param exit    the exit mouth, or null when refused
 * @param exitFacing which way the exit mouth opens
 * @param problem why the route is refused (a lang key suffix), or null
 */
public record TubeRoute(List<Vec3> points, List<BlockPos> guards, int tubes, BlockPos exit, Direction exitFacing, String problem) {

    static TubeRoute refused(String problem) {
        return new TubeRoute(List.of(), List.of(), 0, null, null, problem);
    }

    public boolean ok() {
        return problem == null;
    }

    /** Length of the path in blocks. */
    public double length() {
        double l = 0;
        for (int i = 1; i < points.size(); i++) {
            l += points.get(i).distanceTo(points.get(i - 1));
        }
        return l;
    }

    /** A mouth reachable from an entrance, with the length of the shortest way there. */
    public record Stop(BlockPos pos, Direction facing, double length) {
    }

    /** The route straight on: at each junction the traveller keeps to the node's axis (refused with {@code no_stop} if that ends nowhere). */
    public static TubeRoute find(Level level, BlockPos mouth, Direction facing, int maxLength) {
        return find(level, mouth, facing, maxLength, null);
    }

    /** Every mouth reachable from the entrance within {@code maxLength}, nearest first (never the entrance itself). */
    public static List<Stop> stops(Level level, BlockPos mouth, Direction facing, int maxLength) {
        return new Search(level, mouth, facing, maxLength, false).run().stops();
    }

    /**
     * The shortest route from the entrance to the mouth at {@code target}. With no target the line must reach exactly
     * one mouth, which keeps plain lines working as they always did.
     */
    public static TubeRoute find(Level level, BlockPos mouth, Direction facing, int maxLength, BlockPos target) {
        Search s = new Search(level, mouth, facing, maxLength, target == null).run();
        List<Stop> stops = s.stops();
        Stop goal = null;
        if (target == null) {
            if (stops.size() > 1) {
                return refused("no_stop");
            }
            goal = stops.isEmpty() ? null : stops.get(0);
            if (goal == null && s.blockedStraight) {
                return refused("no_stop");
            }
        } else {
            for (Stop st : stops) {
                if (st.pos().equals(target)) {
                    goal = st;
                }
            }
            if (goal == null) {
                return refused("stop_gone");
            }
        }
        if (goal == null) {
            return refused(s.noLink ? "no_tube" : s.unloaded ? "unloaded" : s.tooLong ? "too_long" : "dead_end");
        }
        BlockPos out = goal.pos().relative(goal.facing());
        if (!level.getBlockState(out).getCollisionShape(level, out).isEmpty()) {
            return refused("exit_blocked");
        }
        return s.build(goal);
    }

    /**
     * Shortest-path search over tube ends. A state is an end a traveller has just come in by; from it the traveller
     * may leave by any other joined end of that part (a node has one, a junction several). Lengths count each curve
     * plus half a block to a part's centre and half a block out of it, the same as the old line walk.
     */
    private static final class Search {
        final Level level;
        final BlockPos mouth;
        final TubeEnd start;
        final int maxLength;
        /** Straight on: at a junction leave only by the far end of the axis, and only when come in along it. */
        final boolean straight;
        /** Straight on was cut short at a junction (come in by a side end, or nothing joined straight ahead). */
        boolean blockedStraight;
        final Map<TubeEnd, Double> dist = new HashMap<>();
        /** For each end come in by: the end the traveller left the previous part by. */
        final Map<TubeEnd, TubeEnd> via = new HashMap<>();
        /** For each end left by: the end the traveller came into that part by (absent for the entrance). */
        final Map<TubeEnd, TubeEnd> from = new HashMap<>();
        final Map<BlockPos, TubeEnd> arrivedBy = new HashMap<>();
        final List<Stop> found = new ArrayList<>();
        boolean noLink;
        boolean unloaded;
        boolean tooLong;

        Search(Level level, BlockPos mouth, Direction facing, int maxLength, boolean straight) {
            this.level = level;
            this.mouth = mouth;
            this.start = new TubeEnd(mouth, facing.getOpposite());
            this.maxLength = maxLength;
            this.straight = straight;
        }

        private record Step(TubeEnd in, double d) {
        }

        Search run() {
            TubePartEntity first = Tubes.part(level, mouth);
            if (first == null || first.link(start.dir()) == null) {
                noLink = true;
                return this;
            }
            PriorityQueue<Step> open = new PriorityQueue<>(Comparator.comparingDouble(Step::d));
            leave(start, 0, open);
            Set<TubeEnd> done = new HashSet<>();
            while (!open.isEmpty()) {
                Step st = open.poll();
                if (!done.add(st.in())) {
                    continue;
                }
                BlockState s = level.getBlockState(st.in().pos());
                if (s.getBlock() instanceof TubeMouthBlock) {
                    if (!st.in().pos().equals(mouth) && !arrivedBy.containsKey(st.in().pos())) {
                        arrivedBy.put(st.in().pos(), st.in());
                        found.add(new Stop(st.in().pos(), s.getValue(TubeMouthBlock.FACING), st.d()));
                    }
                    continue;
                }
                TubePartEntity part = Tubes.part(level, st.in().pos());
                if (part == null) {
                    continue;
                }
                Direction only = null;
                if (straight && part instanceof TubeNodeEntity node && part.joinedEnds().size() >= 3) {
                    only = node.onAxis(st.in().dir()) ? st.in().dir().getOpposite() : null;
                    if (only == null || part.link(only) == null) {
                        blockedStraight = true;
                        continue;
                    }
                }
                for (Direction d : Direction.values()) {
                    if ((only == null || d == only) && d != st.in().dir() && part.hasEnd(d) && part.link(d) != null) {
                        TubeEnd o = new TubeEnd(st.in().pos(), d);
                        double out = st.d() + 0.5;
                        if (out > maxLength) {
                            tooLong = true;
                            continue;
                        }
                        if (leave(o, out, open)) {
                            from.put(o, st.in());
                        }
                    }
                }
            }
            return this;
        }

        /** Follows the curve from end {@code o} into the next part; true when that found a shorter way in. */
        private boolean leave(TubeEnd o, double d, PriorityQueue<Step> open) {
            TubePartEntity part = Tubes.part(level, o.pos());
            TubePartEntity.Link link = part == null ? null : part.link(o.dir());
            if (link == null) {
                return false;
            }
            TubeEnd next = link.other();
            if (!level.isLoaded(next.pos())) {
                unloaded = true;
                return false;
            }
            double nd = d + Tubes.curve(o, next).length();
            if (nd > maxLength) {
                tooLong = true;
                return false;
            }
            nd += 0.5;
            if (nd < dist.getOrDefault(next, Double.MAX_VALUE)) {
                dist.put(next, nd);
                via.put(next, o);
                open.add(new Step(next, nd));
                return true;
            }
            return false;
        }

        List<Stop> stops() {
            List<Stop> s = new ArrayList<>(found);
            // Equal lengths fall back to position (y, x, z) so the order never changes between calls.
            s.sort(Comparator.comparingDouble(Stop::length).thenComparingInt(t -> t.pos().getY())
                    .thenComparingInt(t -> t.pos().getX()).thenComparingInt(t -> t.pos().getZ()));
            return s;
        }

        /** The points of the shortest way to {@code goal}: entrance, each curve, through each part, out of the exit. */
        TubeRoute build(Stop goal) {
            TubeEnd in = arrivedBy.get(goal.pos());
            // The ends left by, entrance first.
            List<TubeEnd> outs = new ArrayList<>();
            for (TubeEnd e = in; e != null; ) {
                TubeEnd o = via.get(e);
                outs.add(0, o);
                e = from.get(o);
            }
            List<Vec3> points = new ArrayList<>();
            List<BlockPos> guards = new ArrayList<>();
            points.add(Vec3.atCenterOf(mouth));
            guards.add(mouth);
            for (int i = 0; i < outs.size(); i++) {
                TubeEnd o = outs.get(i);
                if (i > 0) {
                    points.add(TubeEnd.vec(o.face()));
                    guards.add(o.pos());
                }
                TubeEnd next = i + 1 < outs.size() ? from.get(outs.get(i + 1)) : in;
                for (Curve.Vec p : Tubes.curve(o, next).points(0.5)) {
                    Vec3 v = TubeEnd.vec(p);
                    points.add(v);
                    guards.add(BlockPos.containing(v));
                }
                points.add(Vec3.atCenterOf(next.pos()));
                guards.add(next.pos());
            }
            points.add(Vec3.atCenterOf(goal.pos().relative(goal.facing())));
            return new TubeRoute(List.copyOf(points), List.copyOf(guards), (int) Math.ceil(goal.length() - 1e-6), goal.pos(), goal.facing(), null);
        }
    }
}
