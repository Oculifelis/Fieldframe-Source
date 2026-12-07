package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Which curve a Tube Body belongs to (the end that owns it) and the curve's boxes inside this block. */
public final class TubeBodyEntity extends BlockEntity {
    private TubeEnd owner;
    private float[] boxes = new float[0];
    private VoxelShape shape;

    public TubeBodyEntity(BlockPos pos, BlockState state) {
        super(TrContent.BODY_BE.get(), pos, state);
    }

    public TubeEnd owner() {
        return owner;
    }

    void set(TubeEnd owner, List<AABB> parts) {
        this.owner = owner;
        boxes = new float[parts.size() * 6];
        for (int i = 0; i < parts.size(); i++) {
            AABB b = parts.get(i);
            float[] v = {(float) b.minX, (float) b.minY, (float) b.minZ, (float) b.maxX, (float) b.maxY, (float) b.maxZ};
            System.arraycopy(v, 0, boxes, i * 6, 6);
        }
        shape = null;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    VoxelShape shape() {
        if (shape == null) {
            VoxelShape s = Shapes.empty();
            for (int i = 0; i + 5 < boxes.length; i += 6) {
                s = Shapes.or(s, Shapes.box(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]));
            }
            shape = s.isEmpty() ? Block.box(5, 5, 5, 11, 11, 11) : s.optimize();
        }
        return shape;
    }

    public void disconnectBeforeRemoval() {
        if (level != null && !level.isClientSide) {
            Tubes.bodyBroken(level, worldPosition, owner);
        }
    }

    private CompoundTag write() {
        CompoundTag t = new CompoundTag();
        if (owner != null) {
            t.put("owner", owner.save());
        }
        int[] bits = new int[boxes.length];
        for (int i = 0; i < boxes.length; i++) {
            bits[i] = Float.floatToIntBits(boxes[i]);
        }
        t.putIntArray("boxes", bits);
        return t;
    }

    private void read(CompoundTag t) {
        owner = t.contains("owner", Tag.TAG_COMPOUND) ? TubeEnd.load(t.getCompound("owner")) : null;
        int[] bits = t.getIntArray("boxes");
        boxes = new float[bits.length];
        for (int i = 0; i < bits.length; i++) {
            boxes[i] = Float.intBitsToFloat(bits[i]);
        }
        shape = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("body", write());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.read(tag.getCompound("body"));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        t.put("body", write());
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
