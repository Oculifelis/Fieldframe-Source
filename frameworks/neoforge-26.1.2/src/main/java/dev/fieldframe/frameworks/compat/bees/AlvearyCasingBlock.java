package dev.fieldframe.frameworks.compat.bees;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Alveary Casing: the plain wall block of the alveary. */
public final class AlvearyCasingBlock extends Block implements AlvearyPart {
    public AlvearyCasingBlock(Properties p) {
        super(p);
        registerDefaultState(AlvearyPart.withNoLinks(stateDefinition.any()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        AlvearyPart.addLinks(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return AlvearyPart.linked(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
                                     BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        return AlvearyPart.linkedTo(state, dir, neighbourState);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        // Placed without a placement context (commands, structures, other mods): work out the joins now.
        if (!old.is(this)) {
            BlockState fixed = AlvearyPart.linked(state, level, pos);
            if (fixed != state) {
                level.setBlock(pos, fixed, Block.UPDATE_CLIENTS);
            }
        }
    }
}
