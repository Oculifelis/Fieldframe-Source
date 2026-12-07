package dev.fieldframe.transit;

import com.fundamentum.curve.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/**
 * One open end of a tube part: the node or mouth at {@code pos}, on its side {@code dir}. A curve leaves the end from
 * the middle of that side, straight out along {@code dir}.
 */
public record TubeEnd(BlockPos pos, Direction dir) {
    public TubeEnd {
        pos = pos.immutable();
    }

    /** The middle of the end's side, where its curve starts. */
    public Curve.Vec face() {
        return new Curve.Vec(pos.getX() + 0.5 + dir.getStepX() * 0.5, pos.getY() + 0.5 + dir.getStepY() * 0.5,
                pos.getZ() + 0.5 + dir.getStepZ() * 0.5);
    }

    public Curve.Vec out() {
        return new Curve.Vec(dir.getStepX(), dir.getStepY(), dir.getStepZ());
    }

    /** The other end of the same straight node. */
    public TubeEnd across() {
        return new TubeEnd(pos, dir.getOpposite());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.putByte("dir", (byte) dir.get3DDataValue());
        return t;
    }

    public static TubeEnd load(CompoundTag t) {
        return new TubeEnd(BlockPos.of(t.getLongOr("pos", 0)), Direction.from3DDataValue(t.getByteOr("dir", (byte) 0)));
    }

    public static Vec3 vec(Curve.Vec v) {
        return new Vec3(v.x(), v.y(), v.z());
    }
}
