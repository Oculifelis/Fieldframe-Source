package dev.fieldframe.transit;

import dev.fieldframe.api.world.WorldPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Whether redstone locks a Tube Mouth's entrance. Any signal into the mouth locks it, except the wiring of a Stop Panel
 * next to it: a chassis whose Stop Panel is in charge counts only with its own output, not power led through it (dust
 * or a comparator driving the panel), and redstone dust in the line that reaches the panel's face never counts, whether
 * it touches the mouth or a block beside it.
 */
final class MouthLock {
    /** Most dust blocks followed from a panel's face. */
    private static final int MAX_DUST = 256;

    private MouthLock() {
    }

    static boolean locked(ServerLevel level, BlockPos pos) {
        if (!level.hasNeighborSignal(pos)) {
            return false;
        }
        long now = level.getGameTime();
        Set<BlockPos> panels = new HashSet<>();
        Set<BlockPos> dust = new HashSet<>();
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            StopPanel p = StopPanel.at(TubeMouthBlock.at(level, n), now);
            if (p != null) {
                panels.add(n);
                WorldPos f = p.front();
                if (f != null) {
                    dustLine(level, new BlockPos(f.x(), f.y(), f.z()), dust);
                }
            }
        }
        if (panels.isEmpty()) {
            return true;
        }
        for (Direction d : Direction.values()) {
            if (signal(level, pos.relative(d), d, panels, dust) > 0) {
                return true;
            }
        }
        return false;
    }

    /** What the block at {@code n} gives the mouth ({@code d} points from the mouth to it), leaving out panel wiring. */
    private static int signal(ServerLevel level, BlockPos n, Direction d, Set<BlockPos> panels, Set<BlockPos> dust) {
        if (dust.contains(n)) {
            return 0;
        }
        BlockState s = level.getBlockState(n);
        int own = s.getSignal(level, n, d);
        if (panels.contains(n) || own >= 15 || !s.isRedstoneConductor(level, n)) {
            return own;
        }
        // A solid block passes on what is wired straight into it, unless that is the panel's own wiring.
        int led = 0;
        for (Direction e : Direction.values()) {
            BlockPos q = n.relative(e);
            if (!panels.contains(q) && !dust.contains(q)) {
                led = Math.max(led, level.getBlockState(q).getDirectSignal(level, q, e));
            }
        }
        return Math.max(own, led);
    }

    /** Adds the redstone dust joined to the dust at {@code start} (level, one up or one down) to {@code out}. */
    private static void dustLine(ServerLevel level, BlockPos start, Set<BlockPos> out) {
        if (out.contains(start) || !level.getBlockState(start).is(Blocks.REDSTONE_WIRE)) {
            return;
        }
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        out.add(start);
        todo.add(start);
        int left = MAX_DUST;
        while (!todo.isEmpty() && left-- > 0) {
            BlockPos at = todo.poll();
            for (Direction h : Direction.values()) {
                if (h.getAxis().isVertical()) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos q = at.relative(h).offset(0, dy, 0);
                    if (level.isLoaded(q) && level.getBlockState(q).is(Blocks.REDSTONE_WIRE) && out.add(q)) {
                        todo.add(q);
                    }
                }
            }
        }
    }
}
