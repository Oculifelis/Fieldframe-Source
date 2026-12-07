package dev.fieldframe.transit;

import com.fundamentum.curve.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A tube node or mouth: holds what each of its ends is joined to. Each join is stored on both ends; the end the curve
 * was laid from owns it (renders it, owns its collision bodies, remembers the tubes paid for it). Breaking the part
 * removes its curves and drops the tubes they cost.
 */
public abstract class TubePartEntity extends BlockEntity {
    /** What an end is joined to: the other end, whether this end owns the curve, tubes paid for it (owner only). */
    public record Link(TubeEnd other, boolean owner, int paid) {
    }

    private final Map<Direction, Link> links = new EnumMap<>(Direction.class);
    /** Client: owned curves' frames, relative to this block, and their render box. */
    private Map<Direction, List<Curve.Frame>> frames;
    private AABB renderBox;

    protected TubePartEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** True when this part has an end on side {@code d} (a node: both ends of its axis; a mouth: its back). */
    public abstract boolean hasEnd(Direction d);

    /** True when a part placed against side {@code d} joins it by itself (a node: only along its axis). */
    public boolean joinsTouching(Direction d) {
        return hasEnd(d);
    }

    public Link link(Direction end) {
        return links.get(end);
    }

    public Set<Direction> joinedEnds() {
        return Set.copyOf(links.keySet());
    }

    public boolean free(Direction end) {
        return hasEnd(end) && !links.containsKey(end);
    }

    void put(Direction end, Link l) {
        links.put(end, l);
        changed();
    }

    Link remove(Direction end) {
        Link l = links.remove(end);
        if (l != null) {
            changed();
        }
        return l;
    }

    private void changed() {
        frames = null;
        renderBox = null;
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide()) {
            for (Direction d : joinedEnds()) {
                Tubes.disconnect(level, new TubeEnd(pos, d), pos);
            }
        }
    }

    // ------------------------------------------------------------------ client rendering

    /** Owned curves with any length, as frames relative to this block (cached until the links change). */
    public Map<Direction, List<Curve.Frame>> ownedFrames() {
        if (frames == null) {
            Map<Direction, List<Curve.Frame>> out = new EnumMap<>(Direction.class);
            Curve.Vec origin = new Curve.Vec(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
            double x0 = 0, y0 = 0, z0 = 0, x1 = 1, y1 = 1, z1 = 1;
            for (Map.Entry<Direction, Link> e : links.entrySet()) {
                if (!e.getValue().owner()) {
                    continue;
                }
                Curve c = Tubes.curve(new TubeEnd(worldPosition, e.getKey()), e.getValue().other());
                if (c.length() < 1e-3) {
                    continue;
                }
                List<Curve.Frame> fs = c.frames(0.25).stream()
                        .map(f -> new Curve.Frame(f.pos().sub(origin), f.tangent(), f.normal(), f.binormal(), f.distance())).toList();
                out.put(e.getKey(), fs);
                for (Curve.Frame f : fs) {
                    x0 = Math.min(x0, f.pos().x());
                    y0 = Math.min(y0, f.pos().y());
                    z0 = Math.min(z0, f.pos().z());
                    x1 = Math.max(x1, f.pos().x());
                    y1 = Math.max(y1, f.pos().y());
                    z1 = Math.max(z1, f.pos().z());
                }
            }
            frames = out;
            renderBox = new AABB(x0, y0, z0, x1, y1, z1).inflate(0.5).move(worldPosition);
        }
        return frames;
    }

    /** Covers every curve this part draws. */
    public AABB renderBox() {
        ownedFrames();
        return renderBox;
    }

    // ------------------------------------------------------------------ persistence & sync

    private CompoundTag writeLinks() {
        CompoundTag t = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<Direction, Link> e : links.entrySet()) {
            CompoundTag l = e.getValue().other().save();
            l.putByte("end", (byte) e.getKey().get3DDataValue());
            l.putBoolean("owner", e.getValue().owner());
            l.putInt("paid", e.getValue().paid());
            list.add(l);
        }
        t.put("links", list);
        return t;
    }

    private void readLinks(CompoundTag t) {
        links.clear();
        for (Tag tag : t.getListOrEmpty("links")) {
            if (tag instanceof CompoundTag l) {
                links.put(Direction.from3DDataValue(l.getByteOr("end", (byte) 0)),
                        new Link(TubeEnd.load(l), l.getBooleanOr("owner", false), l.getIntOr("paid", 0)));
            }
        }
        frames = null;
        renderBox = null;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("tube", CompoundTag.CODEC, writeLinks());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.read("tube", CompoundTag.CODEC).ifPresent(this::readLinks);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        t.put("tube", writeLinks());
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
