package dev.fieldframe.frameworks.compat.bees;

import com.accbdd.complicated_bees.bees.BeeHousingModifier;
import com.accbdd.complicated_bees.bees.BeeLogic;
import com.accbdd.complicated_bees.block.entity.AdaptedItemHandler;
import com.accbdd.complicated_bees.block.entity.BaseBeeHousing;
import com.accbdd.complicated_bees.bees.gene.enums.EnumTolerance;
import com.accbdd.complicated_bees.item.DroneItem;
import com.accbdd.complicated_bees.item.PrincessItem;
import com.accbdd.complicated_bees.item.QueenItem;
import dev.fieldframe.frameworks.FwTuning;
import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Stack;

/**
 * The alveary's hive: a Complicated Bees housing whose bees live in the whole 3x3x3 shell. While the shell is whole it
 * runs {@code alveary.speed} hive cycles a tick, adds {@code alveary.productivity} to the queen's output, and reads its
 * climate, sky and flowers from the middle of the shell. Its four module slots hold items from the
 * {@code alveary_module} data map (heater, cooler, humidifier, light, mutator, or any a pack adds).
 */
public final class AlvearyCoreEntity extends BaseBeeHousing implements MultiblockHost.Holder {
    public static final int MODULE_SLOTS = 4;
    /** Most hive cycles in one tick, whatever the tuning says. */
    private static final int MAX_CYCLES = 16;

    private final MultiblockHost host = new MultiblockHost(this);
    private final BeeLogic logic;
    private final Stack<ItemStack> outputBuffer = new Stack<>();
    private final ItemStackHandler beeItems = new ItemStackHandler(BEE_SLOT_COUNT) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot == 0 ? stack.getItem() instanceof QueenItem || stack.getItem() instanceof PrincessItem
                    : stack.getItem() instanceof DroneItem;
        }

        @Override
        protected void onContentsChanged(int slot) {
            super.onContentsChanged(slot);
            if (slot == 0) {
                logic.setQueen(getStackInSlot(0));
                logic.clearFlowerCache();
                if (level != null && !level.isClientSide()) {
                    logic.checkConditions();
                }
            }
            setChanged();
        }
    };
    private final ItemStackHandler outputItems = new ItemStackHandler(OUTPUT_SLOT_COUNT) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final ItemStackHandler moduleItems = new ItemStackHandler(MODULE_SLOTS) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return Alveary.module(stack) != null;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide()) {
                logic.clearConditionCache();
                logic.clearFlowerCache();
                logic.checkConditions();
            }
        }
    };
    private final IItemHandlerModifiable beeHandler = new AdaptedItemHandler(beeItems) {
        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }
    };
    private final IItemHandlerModifiable outputHandler = new AdaptedItemHandler(outputItems) {
        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return false;
        }
    };
    /** Modules go in and out by hand only. */
    private final IItemHandlerModifiable moduleHandler = new AdaptedItemHandler(moduleItems) {
        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }
    };
    private final IItemHandlerModifiable itemHandler = new CombinedInvWrapper(beeHandler, outputHandler);
    private double cycles;

    public AlvearyCoreEntity(BlockPos pos, BlockState state) {
        super(Alveary.CORE_BE.get(), pos, state);
        this.logic = new BeeLogic(getLevel(), pos, this);
    }

    @Override
    public MultiblockHost multiblockHost() {
        return host;
    }

    /** Server tick: keep the shape checked, then run the hive while it is whole. */
    public void serverTick() {
        host.tick();
        if (!host.formed()) {
            moveHive(getBlockPos());
            return;
        }
        BlockPos middle = middle(host.cells());
        // The hive "lives" in the top layer's middle block: sky and rain are looked for above the roof, flowers around it.
        moveHive(middle.above());
        Direction out = Direction.getNearest(getBlockPos().getX() - middle.getX(), 0, getBlockPos().getZ() - middle.getZ());
        BlockState state = getBlockState();
        if (out.getAxis().isHorizontal() && state.getValue(AlvearyCoreBlock.FACING) != out) {
            level.setBlock(getBlockPos(), state.setValue(AlvearyCoreBlock.FACING, out), 3);
        }
        cycles += FwTuning.get("alveary.speed");
        for (int i = 0; i < MAX_CYCLES && cycles >= 1; i++) {
            cycles -= 1;
            tickServer();
        }
        cycles = Math.min(cycles, 1);
    }

    /** Middle of the shape's bounding box. */
    static BlockPos middle(Map<Character, List<BlockPos>> cells) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (List<BlockPos> list : cells.values()) {
            for (BlockPos p : list) {
                x0 = Math.min(x0, p.getX());
                y0 = Math.min(y0, p.getY());
                z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX());
                y1 = Math.max(y1, p.getY());
                z1 = Math.max(z1, p.getZ());
            }
        }
        if (x0 == Integer.MAX_VALUE) {
            return BlockPos.ZERO;
        }
        return new BlockPos(Math.floorDiv(x0 + x1, 2), Math.floorDiv(y0 + y1, 2), Math.floorDiv(z0 + z1, 2));
    }

    private void moveHive(BlockPos pos) {
        if (!logic.getPos().equals(pos)) {
            logic.setPos(pos);
            logic.clearConditionCache();
            logic.clearFlowerCache();
            if (level != null && !level.isClientSide()) {
                logic.checkConditions();
            }
        }
    }

    /** Where the bees count as living: the top middle of a whole shell, else the core itself. */
    public BlockPos hivePos() {
        return logic.getPos();
    }

    /** The alveary's own bonus first, then one per module. */
    @Override
    public List<BeeHousingModifier> getHousingModifiers() {
        List<BeeHousingModifier> mods = new ArrayList<>();
        mods.add(new BeeHousingModifier(EnumTolerance.NONE, EnumTolerance.NONE, 1f, (float) FwTuning.get("alveary.productivity"),
                1f, 1f, false, false, false));
        for (int i = 0; i < moduleItems.getSlots(); i++) {
            AlvearyModule m = Alveary.module(moduleItems.getStackInSlot(i));
            if (m != null) {
                mods.add(m.modifier());
            }
        }
        return mods;
    }

    /** Modules don't wear out. */
    @Override
    public void damageFrames() {
    }

    @Override
    public ItemStackHandler getBeeItems() {
        return beeItems;
    }

    @Override
    public ItemStackHandler getOutputItems() {
        return outputItems;
    }

    /** The module slots, saved where Complicated Bees saves frames. */
    @Override
    public ItemStackHandler getFrameItems() {
        return moduleItems;
    }

    @Override
    public IItemHandlerModifiable getItemHandler() {
        return itemHandler;
    }

    @Override
    public IItemHandlerModifiable getBeeItemHandler() {
        return beeHandler;
    }

    @Override
    public IItemHandlerModifiable getOutputItemHandler() {
        return outputHandler;
    }

    @Override
    public IItemHandlerModifiable getFrameItemHandler() {
        return moduleHandler;
    }

    @Override
    public Stack<ItemStack> getOutputBuffer() {
        return outputBuffer;
    }

    @Override
    public BeeLogic getLogic() {
        return logic;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        logic.setLevel(getLevel());
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        logic.setLevel(level);
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && !level.isClientSide()) {
            host.chunkUnloaded();
        }
        super.onChunkUnloaded();
    }

    /** From the core block's onRemove: drop everything inside and let the shell go. */
    void dropAndRelease() {
        BlockPos pos = getBlockPos();
        if (level != null && !level.isClientSide()) {
            double x = pos.getX() + 0.5;
            double y = pos.getY() + 0.5;
            double z = pos.getZ() + 0.5;
            for (ItemStackHandler h : List.of(beeItems, outputItems, moduleItems)) {
                for (int i = 0; i < h.getSlots(); i++) {
                    Containers.dropItemStack(level, x, y, z, h.getStackInSlot(i));
                }
            }
            while (!outputBuffer.isEmpty()) {
                Containers.dropItemStack(level, x, y, z, outputBuffer.pop());
            }
            host.removed();
        }
    }
}
