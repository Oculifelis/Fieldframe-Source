package dev.fieldframe.frameworks.compat.bees;

import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Alveary Core: the one block of the alveary with a screen. It sits in the middle of a wall of the 3x3x3 shell and
 * shows its front face outward; the rest of it joins the casing around it.
 */
public final class AlvearyCoreBlock extends Block implements EntityBlock, AlvearyPart {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public AlvearyCoreBlock(Properties p) {
        super(p);
        registerDefaultState(AlvearyPart.withNoLinks(stateDefinition.any())
                .setValue(FACING, Direction.NORTH).setValue(MultiblockHost.FORMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        AlvearyPart.addLinks(builder);
        builder.add(FACING, MultiblockHost.FORMED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return AlvearyPart.linked(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos())
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbourState, LevelAccessor level, BlockPos pos,
                                     BlockPos neighbourPos) {
        return AlvearyPart.linkedTo(state, dir, neighbourState);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) {
            BlockState fixed = AlvearyPart.linked(state, level, pos);
            if (fixed != state) {
                level.setBlock(pos, fixed, Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof AlvearyCoreEntity be) {
            be.dropAndRelease();
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AlvearyCoreEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != Alveary.CORE_BE.get()) {
            return null;
        }
        return (l, p, s, be) -> ((AlvearyCoreEntity) be).serverTick();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof AlvearyCoreEntity be) {
            MultiblockHost host = be.multiblockHost();
            if (!host.formed() || player.isShiftKeyDown()) {
                // Not built yet: say what is missing (with ghost blocks). Sneaking clears the ghosts.
                host.use(sp, player.isShiftKeyDown());
            }
            if (host.formed() && !player.isShiftKeyDown()) {
                sp.openMenu(new SimpleMenuProvider((id, inv, pl) -> new AlvearyMenu(id, pl, pos, be.getData()),
                        Component.translatable("block.fieldframe_frameworks.alveary_core")), pos);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
