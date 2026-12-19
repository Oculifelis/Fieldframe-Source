package dev.fieldframe.frameworks.compat.bees;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * A block of the alveary's shell. Shell blocks join their faces to each other: each one keeps six booleans saying which
 * neighbours are shell too, and the models pick one of 16 connected tiles per face from them.
 */
public interface AlvearyPart {
    static BlockState withNoLinks(BlockState s) {
        for (BooleanProperty prop : PipeBlock.PROPERTY_BY_DIRECTION.values()) {
            s = s.setValue(prop, false);
        }
        return s;
    }

    static boolean joins(BlockState neighbour) {
        return neighbour.getBlock() instanceof AlvearyPart;
    }

    /** Connection state for a position, read from all six neighbours. */
    static BlockState linked(BlockState state, BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), joins(level.getBlockState(pos.relative(d))));
        }
        return state;
    }

    static BlockState linkedTo(BlockState state, Direction dir, BlockState neighbour) {
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir), joins(neighbour));
    }

    static void addLinks(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, PipeBlock.UP, PipeBlock.DOWN);
    }
}
