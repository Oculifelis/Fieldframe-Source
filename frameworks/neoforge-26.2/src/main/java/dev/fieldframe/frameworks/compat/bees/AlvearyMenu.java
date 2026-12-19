package dev.fieldframe.frameworks.compat.bees;

import com.accbdd.complicated_bees.bees.gene.enums.EnumHumidity;
import com.accbdd.complicated_bees.bees.gene.enums.EnumTemperature;
import com.accbdd.complicated_bees.datagen.ItemTagGenerator;
import com.accbdd.complicated_bees.item.QueenItem;
import com.accbdd.complicated_bees.registry.ItemsRegistration;
import com.accbdd.complicated_bees.screen.AbstractBaseInventoryMenu;
import com.accbdd.complicated_bees.screen.slot.ItemSlot;
import com.accbdd.complicated_bees.screen.slot.OutputSlot;
import com.accbdd.complicated_bees.screen.slot.TagSlot;
import com.accbdd.complicated_bees.util.enums.EnumErrorCodes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/** The alveary core's screen: queen and drone, four module slots, seven comb slots, then the player's inventory. */
public final class AlvearyMenu extends AbstractBaseInventoryMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 187;
    static final int INV_X = 8;
    static final int INV_Y = 105;
    static final int QUEEN_X = 26, QUEEN_Y = 22, DRONE_X = 26, DRONE_Y = 58;
    static final int MODULE_X = 56;
    static final int[] MODULE_Y = {16, 34, 52, 70};
    static final int[][] OUTPUT = {{98, 26}, {116, 26}, {134, 26}, {152, 26}, {107, 50}, {125, 50}, {143, 50}};
    /** Queen, drone, four modules, seven outputs. */
    static final int SLOTS = 2 + AlvearyCoreEntity.MODULE_SLOTS + 7;

    private final BlockPos pos;
    private final ContainerData data;

    public AlvearyMenu(int windowId, Player player, BlockPos pos) {
        this(windowId, player, pos, new SimpleContainerData(5));
    }

    public AlvearyMenu(int windowId, Player player, BlockPos pos, ContainerData data) {
        super(Alveary.MENU.get(), windowId, player, SLOTS, INV_X, INV_Y);
        this.pos = pos;
        this.data = data;
        if (player.level().getBlockEntity(pos) instanceof AlvearyCoreEntity core) {
            addSlot(new TagSlot(core.getBeeItems(), 0, QUEEN_X, QUEEN_Y, ItemTagGenerator.ROYAL));
            addSlot(new ItemSlot(core.getBeeItems(), 1, DRONE_X, DRONE_Y, ItemsRegistration.DRONE.get()));
            for (int i = 0; i < AlvearyCoreEntity.MODULE_SLOTS; i++) {
                addSlot(new ModuleSlot(core.getFrameItems(), i, MODULE_X, MODULE_Y[i]));
            }
            for (int i = 0; i < OUTPUT.length; i++) {
                addSlot(new OutputSlot(core.getOutputItems(), i, OUTPUT[i][0], OUTPUT[i][1]));
            }
        }
        layoutPlayerInventorySlots(player.getInventory());
        addDataSlots(data);
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(ContainerLevelAccess.create(player.level(), pos), player, Alveary.CORE.get());
    }

    public boolean hasQueen() {
        return getSlot(0).getItem().getItem() instanceof QueenItem;
    }

    public ItemStack getQueen() {
        return getSlot(0).getItem();
    }

    public ContainerData getData() {
        return data;
    }

    public boolean isBreeding() {
        return data.get(0) > 0;
    }

    public boolean hasQueue() {
        return data.get(2) == EnumErrorCodes.OUTPUT_FULL.value;
    }

    public EnumErrorCodes.Conditions getConditions() {
        int t = Math.max(0, Math.min(EnumTemperature.values().length - 1, data.get(3)));
        int h = Math.max(0, Math.min(EnumHumidity.values().length - 1, data.get(4)));
        return new EnumErrorCodes.Conditions(EnumTemperature.values()[t], EnumHumidity.values()[h]);
    }

    /** Takes only items the module data map knows, one at a time. */
    static final class ModuleSlot extends SlotItemHandler {
        ModuleSlot(IItemHandler handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return Alveary.module(stack) != null;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
