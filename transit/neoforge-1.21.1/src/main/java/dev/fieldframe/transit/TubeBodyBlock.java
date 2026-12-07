package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The invisible part of a tube curve in one block: its shape is the curve's, so the curve can be stood on and broken
 * anywhere. Breaking one removes the whole curve (see {@link Tubes}); it is never placed by hand and drops nothing
 * itself. The curve is drawn by the part at its start.
 */
public final class TubeBodyBlock extends Block implements EntityBlock {
    private static final VoxelShape UNKNOWN = Block.box(5, 5, 5, 11, 11, 11);

    public TubeBodyBlock(Properties props) {
        super(props);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TubeBodyEntity(pos, state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return level.getBlockEntity(pos) instanceof TubeBodyEntity b ? b.shape() : UNKNOWN;
    }
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof TubeBodyEntity be) {
            be.disconnectBeforeRemoval();
        }
        super.onRemove(state, level, pos, next, moving);
    }

}
