package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** A tube node's joins: an end on each side of its axis, and a branch end on each of its four other sides. */
public final class TubeNodeEntity extends TubePartEntity {
    public TubeNodeEntity(BlockPos pos, BlockState state) {
        super(TrContent.NODE_BE.get(), pos, state);
    }

    @Override
    public boolean hasEnd(Direction d) {
        return getBlockState().getBlock() instanceof TubeBlock;
    }

    /** True for the two ends along the node's axis (branch ends on its sides are not). */
    public boolean onAxis(Direction d) {
        return getBlockState().getBlock() instanceof TubeBlock && getBlockState().getValue(TubeBlock.AXIS) == d.getAxis();
    }

    @Override
    public boolean joinsTouching(Direction d) {
        return onAxis(d);
    }
}
