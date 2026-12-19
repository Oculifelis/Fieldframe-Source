package dev.fieldframe.frameworks.api.multiblock;

import dev.fieldframe.api.frame.FrameComponents;
import dev.fieldframe.api.frame.MachineHub;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.multiblock.ProcessRunner;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import dev.fieldframe.neoforge.api.frame.ModuleSocketBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Forming, sockets and shared storage of a pattern machine, for a controller block entity to hold (the Pattern
 * Controller does; a mod's own named controller can too). The block entity forwards its tick, use, removal, chunk unload
 * and save/load here. Shapes are checked by Fundamentum; without it the host stays unformed and says so on use.
 */
public final class MultiblockHost implements MultiblockContext {
    private static final Logger LOG = LoggerFactory.getLogger("fieldframe_frameworks");
    /** A controller block state property the host keeps in step with forming, when the block has it. */
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");

    /** A controller block entity that holds a host. */
    public interface Holder {
        MultiblockHost multiblockHost();
    }

    /** The Fundamentum side, set by Frameworks when Fundamentum is installed. */
    public interface Bridge {
        /** Asks Fundamentum to look at the controller now (forming or unforming through its events). */
        void check(ServerLevel level, BlockPos controller);

        /** Drops Fundamentum's record of a structure at the controller without any event. */
        void forget(ServerLevel level, BlockPos controller);

        /** The first problem with the nearest machine this controller could run, shown as ghost blocks too. */
        Component diagnose(ServerPlayer player, MultiblockHost host);

        void clearPreview(ServerPlayer player);
    }

    private static volatile Bridge bridge;

    public static void bridge(Bridge b) {
        bridge = b;
    }

    public static boolean available() {
        return bridge != null;
    }

    private final BlockEntity owner;
    private final MachineHub hub = FieldframeForgeApi.newMachineHub();
    private final ProcessRunner runner = new ProcessRunner();
    private final List<BlockPos> sockets = new ArrayList<>();
    private Map<Character, List<BlockPos>> cells = Map.of();
    private Map<String, Integer> roles = Map.of();
    private FfId id;
    private MultiblockDefinition definition;
    private Direction facing = Direction.NORTH;
    private boolean mirrored;
    private double componentSpeed;
    private boolean recheck = true;
    private int revision = -1;
    private long signature = Long.MIN_VALUE;
    private boolean removing;

    public MultiblockHost(BlockEntity owner) {
        this.owner = owner;
    }

    /** This controller's block id. */
    public FfId controllerBlock() {
        Identifier rl = BuiltInRegistries.BLOCK.getKey(owner.getBlockState().getBlock());
        return FfId.of(rl.getNamespace(), rl.getPath());
    }

    public boolean formed() {
        return definition != null;
    }

    public void requestCheck() {
        recheck = true;
    }

    /** From the block entity's server tick. */
    public void tick() {
        Level level = owner.getLevel();
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (revision != Multiblocks.revision()) {
            // Machines changed on a data reload: drop the old forming and look again with the new definitions.
            revision = Multiblocks.revision();
            if (formed()) {
                unform();
                if (bridge != null) {
                    bridge.forget(sl, owner.getBlockPos());
                }
            }
            recheck = true;
        }
        if (recheck) {
            recheck = false;
            if (bridge != null) {
                bridge.check(sl, owner.getBlockPos());
            }
        }
        if (formed()) {
            if (definition.behaviour() instanceof ProcessBehaviour p) {
                if (runner.tick(sl, hub, p, p.speed() * (1 + componentSpeed))) {
                    owner.setChanged();
                }
            } else if (definition.behaviour() instanceof MultiblockLogic logic) {
                logic.tick(this);
            }
        }
        if (hub.consumeDirty()) {
            // Only item or fluid changes can start an operation; RF going in and out alone doesn't.
            long sig = hub.itemCount(0) * 31 + hub.itemCount(1) * 961 + hub.fluidAmount(0) * 29791 + hub.fluidAmount(1) * 923521
                    + java.util.Objects.hashCode(hub.fluid(0)) * 7L + java.util.Objects.hashCode(hub.fluid(1)) * 13L;
            if (sig != signature) {
                signature = sig;
                runner.inputsChanged();
            }
            owner.setChanged();
        }
    }

    /**
     * Forms this machine (Frameworks calls it from Fundamentum's formed event). Returns false, and stays unformed, when
     * the controller block or the role counts don't fit the definition.
     */
    public boolean form(FfId id, MultiblockDefinition def, Direction facing, boolean mirrored, Map<Character, List<BlockPos>> cells) {
        Level level = owner.getLevel();
        if (!(level instanceof ServerLevel) || !def.controller().equals(controllerBlock())) {
            return false;
        }
        long slots = def.storage().slots();
        long mb = def.storage().mb();
        long rf = def.storage().rf();
        double speed = 0;
        Map<String, Integer> roleCount = new HashMap<>();
        for (List<BlockPos> list : cells.values()) {
            for (BlockPos p : list) {
                if (p.equals(owner.getBlockPos())) {
                    continue;
                }
                BlockState s = level.getBlockState(p);
                if (s.isAir()) {
                    continue;
                }
                Identifier rl = BuiltInRegistries.BLOCK.getKey(s.getBlock());
                FrameComponents.Component c = FrameComponents.get(FfId.of(rl.getNamespace(), rl.getPath()));
                if (c != null) {
                    slots += c.slotsPerLane();
                    mb += c.mbPerTank();
                    rf += c.rfCapacity();
                    speed += c.speed();
                    roleCount.merge(c.role(), 1, Integer::sum);
                }
            }
        }
        for (Map.Entry<String, Integer> need : def.roles().entrySet()) {
            if (roleCount.getOrDefault(need.getKey(), 0) < need.getValue()) {
                return false;
            }
        }
        if (formed()) {
            unform();
        }
        slots = Math.min(27, slots);
        if (slots != hub.slotsPerLane() || mb != hub.mbPerTank() || rf != hub.rfCapacity()) {
            drop(hub.resize((int) slots, mb, rf));
        }
        Map<Character, List<BlockPos>> copy = new LinkedHashMap<>();
        cells.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        this.cells = Collections.unmodifiableMap(copy);
        this.roles = Map.copyOf(roleCount);
        this.componentSpeed = speed;
        this.id = id;
        this.definition = def;
        this.facing = facing;
        this.mirrored = mirrored;
        linkSockets();
        setFormedState(true);
        runner.inputsChanged();
        if (def.behaviour() instanceof MultiblockLogic logic) {
            logic.onFormed(this);
        }
        owner.setChanged();
        return true;
    }

    /** Socket letters become module sockets facing away from the middle of the shape. */
    private void linkSockets() {
        Level level = owner.getLevel();
        double cx = 0;
        double cy = 0;
        double cz = 0;
        int n = 0;
        for (List<BlockPos> list : cells.values()) {
            for (BlockPos p : list) {
                cx += p.getX();
                cy += p.getY();
                cz += p.getZ();
                n++;
            }
        }
        if (n > 0) {
            cx /= n;
            cy /= n;
            cz /= n;
        }
        for (char letter : definition.sockets()) {
            for (BlockPos p : cells.getOrDefault(letter, List.of())) {
                if (level.getBlockEntity(p) instanceof ModuleSocketBlockEntity socket) {
                    double dx = p.getX() - cx;
                    double dy = p.getY() - cy;
                    double dz = p.getZ() - cz;
                    Direction out = dx == 0 && dy == 0 && dz == 0 ? Direction.UP : Direction.getApproximateNearest(dx, dy, dz);
                    socket.link(hub, out);
                    sockets.add(p);
                }
            }
        }
    }

    /** Takes the machine apart: sockets go dormant, the contents stay here and a running operation pauses. */
    public void unform() {
        if (!formed()) {
            return;
        }
        if (definition.behaviour() instanceof MultiblockLogic logic) {
            logic.onUnformed(this);
        }
        Level level = owner.getLevel();
        for (BlockPos s : sockets) {
            if (level != null && level.isLoaded(s) && level.getBlockEntity(s) instanceof ModuleSocketBlockEntity socket) {
                socket.clearSocket();
            }
        }
        sockets.clear();
        cells = Map.of();
        roles = Map.of();
        componentSpeed = 0;
        definition = null;
        id = null;
        setFormedState(false);
        owner.setChanged();
    }

    private void setFormedState(boolean on) {
        Level level = owner.getLevel();
        BlockState state = owner.getBlockState();
        if (level != null && state.hasProperty(FORMED) && state.getValue(FORMED) != on && !removing && !owner.isRemoved()) {
            level.setBlock(owner.getBlockPos(), state.setValue(FORMED, on), 3);
        }
    }

    /** Using the controller: what it is running, or what is missing (with ghost blocks); sneaking clears the ghosts. */
    public void use(ServerPlayer player, boolean sneaking) {
        if (bridge == null) {
            player.sendSystemMessage(Component.translatable("fieldframe_frameworks.pattern.needs_fundamentum"));
            return;
        }
        if (sneaking) {
            bridge.clearPreview(player);
            return;
        }
        recheck = false;
        bridge.check((ServerLevel) owner.getLevel(), owner.getBlockPos());
        if (formed()) {
            bridge.clearPreview(player);
            describe(player);
            return;
        }
        player.sendOverlayMessage(bridge.diagnose(player, this));
    }

    /** Chat lines describing a formed machine. */
    public void describe(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("fieldframe_frameworks.pattern.formed", id.toString(), sockets.size()));
        player.sendSystemMessage(Component.translatable("fieldframe_frameworks.frame.storage", hub.slotsPerLane(),
                String.format("%,d", hub.mbPerTank()), String.format("%,d", hub.rfCapacity()), String.format("%,d", hub.rfStored())));
        if (definition.behaviour() instanceof ProcessBehaviour p) {
            player.sendSystemMessage(Component.translatable("fieldframe_frameworks.pattern.process", p.family().toString(),
                    String.format("%.2f", p.speed() * (1 + componentSpeed)), p.parallel(), runner.running()));
        }
    }

    /** The block entity is being removed: forget the structure, take it apart and drop the stored items. */
    public void removed() {
        Level level = owner.getLevel();
        if (level instanceof ServerLevel sl) {
            removing = true;
            if (bridge != null) {
                bridge.forget(sl, owner.getBlockPos());
            }
            unform();
            drop(runner.drainPending());
            drop(hub.drainAll());
        }
    }

    /** The controller's chunk unloads: sockets go dormant and the shape is looked at again when it loads. */
    public void chunkUnloaded() {
        Level level = owner.getLevel();
        if (level instanceof ServerLevel sl) {
            if (bridge != null) {
                bridge.forget(sl, owner.getBlockPos());
            }
            for (BlockPos s : sockets) {
                if (level.isLoaded(s) && level.getBlockEntity(s) instanceof ModuleSocketBlockEntity socket) {
                    socket.unlink();
                }
            }
            sockets.clear();
            definition = null;
            id = null;
            recheck = true;
        }
    }

    private void drop(List<MachineHub.Spill> spill) {
        Level level = owner.getLevel();
        BlockPos p = owner.getBlockPos();
        for (MachineHub.Spill s : spill) {
            ItemStack st = FieldframeForgeApi.toStack(s.item(), s.count());
            if (!st.isEmpty()) {
                Containers.dropItemStack(level, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, st);
            }
        }
    }

    public void save(ValueOutput output) {
        Level level = owner.getLevel();
        if (level != null) {
            output.store("hub", CompoundTag.CODEC, FieldframeForgeApi.hubToTag(hub, level.registryAccess()));
            output.store("process", CompoundTag.CODEC, runner.save());
        }
    }

    public void load(ValueInput input) {
        input.read("hub", CompoundTag.CODEC).ifPresent(tag -> {
            for (String problem : FieldframeForgeApi.hubFromTag(hub, tag, input.lookup())) {
                LOG.warn("Pattern controller at {}: {}", owner.getBlockPos(), problem);
            }
        });
        input.read("process", CompoundTag.CODEC).ifPresent(runner::load);
        recheck = true;
    }

    // ---- MultiblockContext

    @Override
    public ServerLevel level() {
        return (ServerLevel) owner.getLevel();
    }

    @Override
    public BlockPos controller() {
        return owner.getBlockPos();
    }

    @Override
    public FfId id() {
        return id;
    }

    @Override
    public MultiblockDefinition definition() {
        return definition;
    }

    @Override
    public Direction facing() {
        return facing;
    }

    @Override
    public boolean mirrored() {
        return mirrored;
    }

    @Override
    public MachineHub hub() {
        return hub;
    }

    @Override
    public Map<Character, List<BlockPos>> cells() {
        return cells;
    }

    @Override
    public List<BlockPos> sockets() {
        return Collections.unmodifiableList(sockets);
    }

    @Override
    public Map<String, Integer> roles() {
        return roles;
    }

    @Override
    public double componentSpeed() {
        return componentSpeed;
    }

    /** Operations of a process machine running right now (for tests and readouts). */
    public int running() {
        return runner.running();
    }
}
