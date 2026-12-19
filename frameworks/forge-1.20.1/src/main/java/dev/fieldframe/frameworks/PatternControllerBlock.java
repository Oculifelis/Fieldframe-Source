package dev.fieldframe.frameworks;

import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** Pattern Controller: runs any pack-defined pattern machine built around it. */
public final class PatternControllerBlock extends Block implements EntityBlock {
    public PatternControllerBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(MultiblockHost.FORMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MultiblockHost.FORMED);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PatternControllerEntity(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != FwContent.PATTERN_BE.get()) {
            return null;
        }
        return (l, p, s, be) -> ((PatternControllerEntity) be).multiblockHost().tick();
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof PatternControllerEntity be) {
            be.multiblockHost().use(sp, player.isShiftKeyDown());
        }
        return InteractionResult.SUCCESS;
    }
    @Override
    public void onRemove(BlockState state,Level level,BlockPos pos,BlockState replacement,boolean moving){
        if(!state.is(replacement.getBlock())&&level.getBlockEntity(pos) instanceof PatternControllerEntity entity)entity.broken(pos,state);
        super.onRemove(state,level,pos,replacement,moving);
    }
}
