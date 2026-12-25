package dev.fieldframe.transit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Transit Tubes, the item. Placed on a block it is a straight node. Right-click a free end of a node or mouth to start
 * a curve there (the stack glows and a preview follows your aim), then right-click another free end to join them, or
 * any block face to put a new node there with the curve running into it; laying carries on from the new node's far
 * end. A curve costs a tube per block of its length (plus the new node); sneak-right-click to stop.
 */
public final class TubeItem extends BlockItem {
    private static final String FROM = "transit_from";

    public TubeItem(Block block, Properties props) {
        super(block, props);
    }

    /** Where the curve being laid with this stack starts, or null. */
    public static TubeEnd from(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) {
            return null;
        }
        CompoundTag t = cd.copyTag();
        return t.contains(FROM, net.minecraft.nbt.Tag.TAG_COMPOUND) ? TubeEnd.load(t.getCompound(FROM)) : null;
    }

    /** Starts laying from {@code end} with this stack (as right-clicking that end does). */
    public static void startFrom(ItemStack stack, TubeEnd end) {
        setFrom(stack, end);
    }

    static void setFrom(ItemStack stack, TubeEnd end) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> {
            if (end == null) {
                t.remove(FROM);
            } else {
                t.put(FROM, end.save());
            }
        });
        if (end == null) {
            stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        } else {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player p = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        BlockPos pos = ctx.getClickedPos();
        TubeEnd from = from(stack);
        if (from == null) {
            TubePartEntity part = Tubes.part(level, pos);
            if (part == null || ctx.isSecondaryUseActive()) {
                return super.useOn(ctx);
            }
            TubeEnd end = new TubeEnd(pos, Tubes.endAt(level, pos, ctx.getClickedFace(), ctx.getClickLocation()));
            if (!part.free(end.dir())) {
                tell(p, "end_taken");
                return InteractionResult.FAIL;
            }
            if (!level.isClientSide) {
                setFrom(stack, end);
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.6f, 1.4f);
            }
            return InteractionResult.SUCCESS;
        }
        if (ctx.isSecondaryUseActive()) {
            if (!level.isClientSide) {
                setFrom(stack, null);
                tell(p, "stopped");
            }
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        TubePlan plan = TubePlan.toward(level, from, new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(), pos, ctx.isInside()));
        if (!plan.ok()) {
            tell(p, plan.problem());
            return InteractionResult.FAIL;
        }
        boolean free = p == null || p.getAbilities().instabuild;
        int cost = free ? 0 : plan.cost();
        if (count(p, stack) < cost) {
            if (p != null) {
                p.displayClientMessage(Component.translatable(Transit.MOD_ID + ".laying.needs", cost), true);
            }
            return InteractionResult.FAIL;
        }
        if (p != null && !allowed(level, p, stack, plan)) {
            tell(p, "protected");
            return InteractionResult.FAIL;
        }
        if (plan.newNode()) {
            level.setBlock(plan.to().pos(), TrContent.TUBE.get().defaultBlockState().setValue(TubeBlock.AXIS, plan.to().dir().getAxis()),
                    Block.UPDATE_ALL);
        }
        if (!Tubes.lay(level, from, plan.to(), free ? 0 : cost - (plan.newNode() ? 1 : 0))) {
            tell(p, "from_gone");
            return InteractionResult.FAIL;
        }
        take(p, stack, cost);
        setFrom(stack, plan.newNode() ? plan.to().across() : null);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (p.isSecondaryUseActive() && from(stack) != null) {
            if (!level.isClientSide) {
                setFrom(stack, null);
                tell(p, "stopped");
            }
            return InteractionResultHolder.success(stack);
        }
        return super.use(level, p, hand);
    }

    /**
     * Whether the player may build in every block the curve fills. A curve reaches far from the block clicked, so each
     * one is asked about on its own, with the block in place as a claim mod expects, and put back as it was.
     */
    private static boolean allowed(Level level, Player p, ItemStack stack, TubePlan plan) {
        BlockPos far = plan.to().pos();
        Set<BlockPos> cells = new LinkedHashSet<>(Tubes.bodies(plan.curve(), plan.from().pos(), far).keySet());
        if (plan.newNode()) {
            cells.add(far);
        } else if (!level.mayInteract(p, far)) {
            return false;
        }
        boolean capture = level.captureBlockSnapshots;
        level.captureBlockSnapshots = false;
        try {
            for (BlockPos cell : cells) {
                if (!level.mayInteract(p, cell) || !p.mayUseItemAt(cell, Direction.UP, stack)) {
                    return false;
                }
                BlockState put = (cell.equals(far) ? TrContent.TUBE : TrContent.BODY).get().defaultBlockState();
                var before = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, cell);
                level.setBlock(cell, put, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                boolean refused = net.neoforged.neoforge.event.EventHooks.onBlockPlace(p, before, Direction.UP);
                before.restore(Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (refused) {
                    return false;
                }
            }
            return true;
        } finally {
            level.captureBlockSnapshots = capture;
        }
    }

    private static void tell(Player p, String key) {
        if (p != null) {
            p.displayClientMessage(Component.translatable(Transit.MOD_ID + ".laying." + key), true);
        }
    }

    private static int count(Player p, ItemStack hand) {
        if (p == null) {
            return hand.getCount();
        }
        int n = 0;
        for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
            ItemStack s = p.getInventory().getItem(slot);
            if (s.getItem() instanceof TubeItem) {
                n += s.getCount();
            }
        }
        return n;
    }

    /** Takes tubes from the hand first, then the rest of the inventory. */
    private static void take(Player p, ItemStack hand, int n) {
        int t = Math.min(n, hand.getCount());
        hand.shrink(t);
        n -= t;
        if (p == null) {
            return;
        }
        for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
            if (n <= 0) {
                break;
            }
            ItemStack s = p.getInventory().getItem(slot);
            if (s.getItem() instanceof TubeItem) {
                t = Math.min(n, s.getCount());
                s.shrink(t);
                n -= t;
            }
        }
    }
}
