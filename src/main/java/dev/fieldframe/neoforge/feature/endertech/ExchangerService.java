package dev.fieldframe.neoforge.feature.endertech;

import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.core.endertech.EnderTechRules;
import dev.fieldframe.core.endertech.ExchangeJob;
import dev.fieldframe.core.endertech.ExchangerMode;
import dev.fieldframe.core.endertech.ExchangerTuning;
import dev.fieldframe.neoforge.adapter.Dirs;
import dev.fieldframe.neoforge.feature.ItemEnergy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs queued Exchanger jobs on the server tick, one job per player. Each swap: protection (break and place events,
 * {@code mayInteract}), energy, a replacement block from the inventory and room for the drops are all checked before
 * anything changes; a cancelled place event restores the original block.
 */
public final class ExchangerService {
    private ExchangerService() {
    }

    /**
     * Per-use options from the tool.
     *
     * @param fuzzyPct chance in percent that each qualifying block is swapped (100 = every one)
     */
    public record Options(ExchangerMode mode, WorldDir facing, boolean directional, int fuzzyPct, boolean drop, boolean voidDrops) {
        public static final Options PLAIN = new Options(ExchangerMode.PLANE, WorldDir.NORTH, false, 100, false, false);
    }

    private record Running(ServerPlayer player, ServerLevel level, InteractionHand hand, BlockPos origin, WorldDir normal, BlockState match, BlockState replacement,
            Options opts, ExchangeJob job) {
    }

    private static final Map<UUID, Running> JOBS = new HashMap<>();

    public static boolean selectable(Level level, BlockPos pos, BlockState s, EnderTechRules.Tier tier) {
        if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, pos) < 0 && !(tier.creative() && s.is(Blocks.BEDROCK))) {
            return false;
        }
        if (s.getBlock() instanceof RedstoneLampBlock || !s.getFluidState().isEmpty() || s.canBeReplaced()) {
            return false;
        }
        return s.getBlock().asItem() != Items.AIR && itemState(s) != null;
    }

    /**
     * What one item of this block places: how it faces and attaches is kept, while anything the item does not carry
     * (a second slab, more candles, a charge) goes back to a freshly placed block. Null for a block whose item is not
     * the whole block: a filled cauldron, a planted flower pot, lichen on several sides.
     */
    static BlockState itemState(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof AbstractCauldronBlock && b != Blocks.CAULDRON || b instanceof FlowerPotBlock && b != Blocks.FLOWER_POT
                || b instanceof MultifaceBlock) {
            return null;
        }
        BlockState out = b.defaultBlockState();
        for (Property<?> p : s.getProperties()) {
            if (placedByHand(p, s)) {
                out = copy(s, out, p);
            }
        }
        // Sea pickles and coral are wet by default; the item brings no water with it.
        if (out.hasProperty(BlockStateProperties.WATERLOGGED)) {
            out = out.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        // Leaves put down by hand never decay.
        return out.hasProperty(BlockStateProperties.PERSISTENT) ? out.setValue(BlockStateProperties.PERSISTENT, true) : out;
    }

    private static boolean placedByHand(Property<?> p, BlockState s) {
        Class<?> c = p.getValueClass();
        if (c == SlabType.class) {
            return s.getValue(p) != SlabType.DOUBLE;
        }
        return c == Direction.class || c == Direction.Axis.class || c == Half.class || c == DoubleBlockHalf.class || c == StairsShape.class
                || c == AttachFace.class || c == DoorHingeSide.class || c == FrontAndTop.class || c == RailShape.class
                || p == BlockStateProperties.ROTATION_16 || p == BlockStateProperties.OPEN || p == BlockStateProperties.HANGING;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> p) {
        return to.setValue(p, from.getValue(p));
    }

    /** Joins up with the blocks around it (fences, walls, panes); a block that would fall off there keeps its state. */
    private static BlockState joined(BlockState s, ServerLevel level, BlockPos pos) {
        BlockState n = Block.updateFromNeighbourShapes(s, level, pos);
        return n.is(s.getBlock()) ? n : s;
    }

    public static void queue(ServerPlayer p, InteractionHand hand, BlockPos origin, WorldDir normal, BlockState match, BlockState replacement, int radius) {
        queue(p, hand, origin, normal, match, replacement, radius, Options.PLAIN);
    }

    public static void queue(ServerPlayer p, InteractionHand hand, BlockPos origin, WorldDir normal, BlockState match, BlockState replacement, int radius,
            Options opts) {
        // Tools set up before 0.4.4 can still hold a state one item does not pay for.
        replacement = itemState(replacement);
        if (replacement == null || match.equals(replacement) && !opts.directional()) {
            return;
        }
        ExchangeJob job = new ExchangeJob(normal, radius, opts.mode(), ExchangerTuning.ticksPerRing(), opts.facing());
        JOBS.put(p.getUUID(), new Running(p, (ServerLevel) p.level(), hand, origin.immutable(), normal, match, replacement, opts, job));
    }

    public static int running() {
        return JOBS.size();
    }

    public static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Running>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Running> e = it.next();
            Running r = e.getValue();
            ServerPlayer p = r.player();
            ItemStack tool = p.getItemInHand(r.hand());
            if (p.isRemoved() || p.hasDisconnected() || p.level() != r.level() || !(tool.getItem() instanceof ExchangerItem ex)) {
                it.remove();
                continue;
            }
            r.job().tick((dx, dy, dz, ring) -> swap(p, ex, tool, r, r.origin().offset(dx, dy, dz), ring));
            if (r.job().finished()) {
                it.remove();
            }
        }
    }

    /** Fake-player safe: also callable directly by tests. */
    static ExchangeJob.Swap swap(ServerPlayer p, ExchangerItem ex, ItemStack tool, Running r, BlockPos pos, int ring) {
        ServerLevel level = r.level();
        if (!level.isLoaded(pos)) {
            return ExchangeJob.Swap.SKIP;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.equals(r.match()) || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0 && !ex.tier().creative()) {
            return ExchangeJob.Swap.SKIP;
        }
        if (ring > 1 && !exposed(level, pos)) {
            return ExchangeJob.Swap.SKIP;
        }
        if (r.opts().fuzzyPct() < 100 && level.getRandom().nextInt(100) >= r.opts().fuzzyPct()) {
            return ExchangeJob.Swap.PASS;
        }
        BlockState placed = joined(r.opts().directional() ? oriented(p, r, level, pos) : r.replacement(), level, pos);
        if (placed.equals(state)) {
            return ExchangeJob.Swap.PASS;
        }
        if (!level.mayInteract(p, pos) || net.neoforged.neoforge.common.CommonHooks.fireBlockBreak(level, net.minecraft.world.level.GameType.SURVIVAL, p, pos, state).isCanceled()) {
            return ExchangeJob.Swap.SKIP;
        }
        long cost = EnderTechRules.exchangeCost(ring, state.getDestroySpeed(level, pos));
        if (!ex.tier().creative() && ItemEnergy.get(tool) < cost) {
            return ExchangeJob.Swap.STOP;
        }
        Inventory inv = p.getInventory();
        int slot = -1;
        if (!ex.tier().creative() && !p.getAbilities().instabuild) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (inv.getItem(i).is(r.replacement().getBlock().asItem())) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) {
                return ExchangeJob.Swap.STOP;
            }
        }
        // Drops: silk-touch result when the block allows it (original default), otherwise normal loot.
        ItemStack silk = new ItemStack(Items.NETHERITE_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH), 1);
        List<ItemStack> drops = ex.tier().creative() ? List.of() : Block.getDrops(state, level, pos, null, p, silk);
        boolean keep = !r.opts().drop() && !r.opts().voidDrops();
        if (keep && !fits(inv, drops, slot)) {
            return ExchangeJob.Swap.STOP;
        }
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        level.setBlock(pos, placed, Block.UPDATE_ALL);
        if (EventHooks.onBlockPlace(p, snapshot, Direction.UP)) {
            snapshot.restore(Block.UPDATE_CLIENTS);
            return ExchangeJob.Swap.SKIP;
        }
        if (slot >= 0) {
            inv.removeItem(slot, 1);
        }
        for (ItemStack d : drops) {
            if (keep) {
                inv.add(d.copy());
            } else if (r.opts().drop()) {
                Block.popResource(level, pos, d.copy());
            }
        }
        ItemEnergy.consume(tool, cost, ex.capacity());
        level.levelEvent(2001, pos, Block.getId(state));
        return ExchangeJob.Swap.DONE;
    }

    /** The replacement as the player would place it by hand on this face (stairs, logs, slabs); the stored state otherwise. */
    private static BlockState oriented(ServerPlayer p, Running r, ServerLevel level, BlockPos pos) {
        try {
            Direction face = Dirs.toMc(r.normal());
            ItemStack item = new ItemStack(r.replacement().getBlock().asItem());
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
            BlockState s = r.replacement().getBlock().getStateForPlacement(new BlockPlaceContext(p, r.hand(), item, hit) {
                @Override
                public BlockPos getClickedPos() {
                    return pos;
                }

                @Override
                public boolean canPlace() {
                    return true;
                }

                @Override
                public boolean replacingClickedOnBlock() {
                    return true;
                }
            });
            if (s == null || !s.is(r.replacement().getBlock())) {
                return r.replacement();
            }
            s = itemState(s); // placing onto a slab or candle of its own kind would add to it
            return s == null ? r.replacement() : s;
        } catch (RuntimeException ex) {
            return r.replacement();
        }
    }

    /** Exposed: a neighbour is air or does not occlude, or is a fence / gate / torch (original exceptions). */
    public static boolean exposed(Level level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState n = level.getBlockState(pos.relative(d));
            if (n.isAir() || !n.canOcclude() || n.getBlock() instanceof FenceBlock || n.getBlock() instanceof FenceGateBlock
                    || n.getBlock() instanceof TorchBlock) {
                return true;
            }
        }
        return false;
    }

    /** Simulates inserting the drops (after the replacement leaves {@code freedSlot}) into a copy of the inventory. */
    private static boolean fits(Inventory inv, List<ItemStack> drops, int freedSlot) {
        List<ItemStack> copy = new ArrayList<>();
        for (int i = 0; i < inv.getNonEquipmentItems().size(); i++) {
            ItemStack s = inv.getNonEquipmentItems().get(i).copy();
            if (i == freedSlot) {
                s.shrink(1);
            }
            copy.add(s);
        }
        for (ItemStack d : drops) {
            int left = d.getCount();
            for (int i = 0; i < copy.size() && left > 0; i++) {
                ItemStack s = copy.get(i);
                if (s.isEmpty()) {
                    copy.set(i, d.copyWithCount(Math.min(left, d.getMaxStackSize())));
                    left -= Math.min(left, d.getMaxStackSize());
                } else if (ItemStack.isSameItemSameComponents(s, d)) {
                    int add = Math.min(left, s.getMaxStackSize() - s.getCount());
                    s.grow(add);
                    left -= add;
                }
            }
            if (left > 0) {
                return false;
            }
        }
        return true;
    }
}
