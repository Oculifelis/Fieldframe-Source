package dev.fieldframe.transit;

import dev.fieldframe.api.world.WorldPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Tube Mouth: the end of a tube line. It opens on its front (towards whoever placed it); a tube joins its back, the
 * mouth's one end. A
 * mouth with a Tube Drive facing it from a chassis is an entrance: mobs that step into the space in front are taken
 * in, players when they walk in looking at it or right-click it. Every mouth is an exit. A redstone signal locks it as
 * an entrance (arrivals still come out); redstone driving a Stop Panel beside it does not ({@link MouthLock}).
 */
public final class TubeMouthBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    public TubeMouthBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getNearestLookingDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) {
            Tubes.joinTouching(level, pos);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TubeMouthEntity(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != TrContent.MOUTH_BE.get()) {
            return null;
        }
        return (l, p, s, be) -> TubeMouthEntity.serverTick((ServerLevel) l, p, s);
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        // Tubes in hand lay a curve from this mouth instead of walking in.
        return stack.getItem() instanceof TubeItem ? net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl) {
            String problem = enter(sl, pos, state, player);
            if (problem != null) {
                tell(player, refusal(problem));
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** The block position as a Fieldframe world position. */
    static WorldPos at(ServerLevel level, BlockPos pos) {
        return new WorldPos(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    /** Shows {@code c} above the player's hotbar. */
    static void tell(Player player, Component c) {
        player.displayClientMessage(c, true);
    }

    /** The message for a refusal from {@link #enter}: a lang key suffix, with its argument after a {@code |}. */
    static Component refusal(String problem) {
        int bar = problem.indexOf('|');
        String key = Transit.MOD_ID + ".mouth." + (bar < 0 ? problem : problem.substring(0, bar));
        return bar < 0 ? Component.translatable(key) : Component.translatable(key, problem.substring(bar + 1));
    }

    /** The drive powering this mouth, or null. */
    public static TubeDrive drive(ServerLevel level, BlockPos pos) {
        return TubeDrive.at(at(level, pos), level.getGameTime());
    }

    /**
     * Sends {@code e} into the tube from the mouth at {@code pos}; returns null when it went, otherwise why not (a lang
     * key suffix). Nothing is paid unless the trip starts.
     */
    /** Sends {@code e} through the tube at this mouth; null when it left, else the reason it could not (a lang key suffix). */
    public static String enter(ServerLevel level, BlockPos pos, BlockState state, Entity e) {
        if (!TubeTravel.canEnter(e, level.getGameTime())) {
            return "cannot_enter";
        }
        if (MouthLock.locked(level, pos)) {
            return "locked";
        }
        TubeDrive drive = drive(level, pos);
        if (drive == null) {
            return "no_drive";
        }
        if (!drive.enabled()) {
            return "drive_off";
        }
        Direction facing = state.getValue(FACING);
        StopPanel.Stop target = null;
        Stops.refresh(level, pos, facing, drive, level.getGameTime());
        StopPanel panel = StopPanel.at(drive.chassis(), level.getGameTime());
        if (panel != null) {
            StopPanel.Choice c = panel.choose(at(level, pos));
            if (c.refusal() != null) {
                return c.refusal();
            }
            target = c.target();
        }
        BlockPos goal = target == null ? null : new BlockPos(target.x(), target.y(), target.z());
        TubeRoute route = TubeRoute.find(level, pos, facing, drive.maxLength(), goal);
        if (!route.ok()) {
            return "route." + route.problem() + ("stop_gone".equals(route.problem()) && target != null ? "|" + target.label() : "");
        }
        if (!TubeTravel.exitFits(level, e, route)) {
            return "route.exit_blocked";
        }
        if (!drive.pay(route.tubes())) {
            return "no_power";
        }
        TubeTravel.start(level, e, route, drive.speed(), drive.cooldown());
        if (target != null && e instanceof Player p) {
            tell(p, Stops.ridingTo(target));
        }
        return null;
    }
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof TubePartEntity be) {
            be.disconnectBeforeRemoval();
        }
        super.onRemove(state, level, pos, next, moving);
    }

}
