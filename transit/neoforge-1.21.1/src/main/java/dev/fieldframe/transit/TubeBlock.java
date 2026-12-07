package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * A Transit Tube node: one block of straight glass tube along its {@link #AXIS}, with an end on each side of that
 * axis. Placed on its own it lies along the face it is placed against and joins any free end it touches in line.
 * Curves between nodes are laid with the item (see {@link TubeItem}); the node's block entity holds them.
 */
public final class TubeBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    private static final Map<Direction.Axis, VoxelShape> SHAPE = new EnumMap<>(Map.of(
            Direction.Axis.X, Shapes.or(Block.box(0, 2, 2, 16, 14, 14), Block.box(0, 0, 0, 3, 16, 16), Block.box(13, 0, 0, 16, 16, 16)),
            Direction.Axis.Y, Shapes.or(Block.box(2, 0, 2, 14, 16, 14), Block.box(0, 0, 0, 16, 3, 16), Block.box(0, 13, 0, 16, 16, 16)),
            Direction.Axis.Z, Shapes.or(Block.box(2, 2, 0, 14, 14, 16), Block.box(0, 0, 0, 16, 16, 3), Block.box(0, 0, 13, 16, 16, 16))));

    public TubeBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(AXIS, ctx.getClickedFace().getAxis());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) {
            Tubes.joinTouching(level, pos);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TubeNodeEntity(pos, state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE.get(state.getValue(AXIS));
    }
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof TubePartEntity be) {
            be.disconnectBeforeRemoval();
        }
        super.onRemove(state, level, pos, next, moving);
    }

}
