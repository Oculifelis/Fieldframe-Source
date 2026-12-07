package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Tube Mouth's join (its one end is its back) and its intake: watches the space in front and sends what walks in
 * through the tube (see {@link TubeMouthBlock}).
 */
public final class TubeMouthEntity extends TubePartEntity {
    public TubeMouthEntity(BlockPos pos, BlockState state) {
        super(TrContent.MOUTH_BE.get(), pos, state);
    }

    @Override
    public boolean hasEnd(Direction d) {
        return getBlockState().getBlock() instanceof TubeMouthBlock && getBlockState().getValue(TubeMouthBlock.FACING) == d.getOpposite();
    }

    static void serverTick(ServerLevel level, BlockPos pos, BlockState state) {
        if ((level.getGameTime() + pos.asLong()) % 2 != 0) {
            return;
        }
        // Cheap check first: only an entrance (a drive is facing it) looks for travellers.
        TubeDrive drive = TubeMouthBlock.drive(level, pos);
        if (drive == null) {
            return;
        }
        Direction f = state.getValue(TubeMouthBlock.FACING);
        // A Stop Panel on the drive's chassis lists the stops this entrance reaches, locked or not.
        Stops.refresh(level, pos, f, drive, level.getGameTime());
        if (MouthLock.locked(level, pos)) {
            return;
        }
        AABB intake = new AABB(pos.relative(f)).deflate(0.05);
        Vec3 in = new Vec3(-f.getStepX(), -f.getStepY(), -f.getStepZ());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, intake, e -> TubeTravel.canEnter(e, level.getGameTime()))) {
            // Players go in on purpose: looking at the opening, not sneaking.
            if (e instanceof Player p && (p.isShiftKeyDown() || p.getLookAngle().dot(in) < 0.5)) {
                continue;
            }
            TubeMouthBlock.enter(level, pos, state, e);
        }
    }
}
