package dev.fieldframe.neoforge.test;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.neoforge.adapter.McItemVariant;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Which lane a shift-clicked item goes to: fuel to the fuel lane, the rest to input, and nothing that fits nowhere. */
@GameTestHolder(dev.fieldframe.neoforge.Fieldframe.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShiftClickGameTests {
    private static final String T = "empty7";

    private ShiftClickGameTests() {
    }

    private static ChassisBlockEntity chassis(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 2, 3);
        h.setBlock(c, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        return (ChassisBlockEntity) h.getBlockEntity(c);
    }

    private static void install(ChassisBlockEntity be, LocalFace f, FfId id) {
        var r = be.core().install(f, FieldframeRegistry.module(id), null);
        if (!r.ok()) {
            throw new IllegalStateException("install failed: " + r);
        }
    }

    /** Coal shift-clicked on an engine face goes to the fuel lane (Purple), a non-fuel is refused. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void shiftClickFuelIntoEngine(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE);
        be.core().setBinding(LocalFace.BOTTOM, "fuel", 2);
        h.runAfterDelay(5, () -> {
            boolean[] open = {true, true, true};
            int coal = be.core().laneForPlayerItem(McItemVariant.of(new ItemStack(Items.COAL)), LocalFace.BOTTOM, open);
            h.assertTrue(coal == 2, "coal picks the fuel lane, got " + coal);
            int gem = be.core().laneForPlayerItem(McItemVariant.of(new ItemStack(Items.DIAMOND)), LocalFace.BOTTOM, open);
            h.assertTrue(gem != 2, "a non-fuel never takes the fuel lane");
            h.succeed();
        });
    }

    /** An ore on a machine face goes to the input lane, and plain fuel does not take the fuel lane. */
    @GameTest(template = T, timeoutTicks = 100)
    public static void shiftClickMixedIntoMachine(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.TOP, BuiltinModules.SAWMILL);
        boolean[] open = {true, true, true};
        int logLane = be.core().laneForPlayerItem(McItemVariant.of(new ItemStack(Items.OAK_LOG)), LocalFace.TOP, open);
        h.assertTrue(logLane == 0, "log goes to the input lane, got " + logLane);
        int coal = be.core().laneForPlayerItem(McItemVariant.of(new ItemStack(Items.COAL)), LocalFace.TOP, open);
        h.assertTrue(coal != 2, "plain fuel never takes the fuel lane on a module that cannot burn it");
        h.succeed();
    }

    /** The access panel screen refuses items that fit no open lane. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void panelRefusesItemsThatFitNowhere(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE);
        be.core().setBinding(LocalFace.BOTTOM, "fuel", 2);
        h.runAfterDelay(5, () -> {
            McItemVariant gem = McItemVariant.of(new ItemStack(Items.DIAMOND));
            McItemVariant coal = McItemVariant.of(new ItemStack(Items.COAL));
            h.assertTrue(be.core().laneForPlayerItem(coal, null, new boolean[]{true, true, true}) == 2, "coal picks the fuel lane");
            h.assertTrue(be.core().laneForPlayerItem(coal, null, new boolean[]{true, false, false}) == 0, "coal goes to the unclaimed Orange lane when only it is open");
            h.assertTrue(be.core().laneForPlayerItem(gem, null, new boolean[]{false, false, true}) == -1, "diamond refused on a fuel-only panel");
            h.succeed();
        });
    }

    /** Shift-clicking a lane slot with room for only part of the stack moves that part and leaves the rest. */
    @GameTest(template = T, timeoutTicks = 100)
    public static void shiftClickOutKeepsTheRest(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.TOP, BuiltinModules.INVENTORY_PANEL);
        h.runAfterDelay(5, () -> {
            for (boolean workshop : new boolean[]{false, true}) {
                var p = shifter(h);
                var inv = p.getInventory();
                for (int i = 0; i < 36; i++) {
                    inv.setItem(i, new ItemStack(Items.DIAMOND, 64));
                }
                inv.setItem(5, new ItemStack(Items.COBBLESTONE, 54));
                be.core().lane(0).setSlot(0, McItemVariant.of(new ItemStack(Items.COBBLESTONE)), 64);
                var m = (workshop ? dev.fieldframe.neoforge.menu.WorkshopMenu.provider(be, LocalFace.TOP) : dev.fieldframe.neoforge.menu.LaneAccessMenu.provider(be))
                        .createMenu(1, inv, p);
                m.quickMoveStack(p, laneSlot(m, inv));
                String on = workshop ? " on the machine screen" : " on the panel screen";
                h.assertTrue(inv.getItem(5).getCount() == 64, "ten moved out" + on + ", stack is " + inv.getItem(5).getCount());
                h.assertTrue(be.core().lane(0).count(0) == 54, "54 stay in the lane" + on + ", there are " + be.core().lane(0).count(0));
            }
            h.succeed();
        });
    }

    /** Shift-clicking onto a lane slot that already holds some of the item adds to it; nothing is lost. */
    @GameTest(template = T, timeoutTicks = 100)
    public static void shiftClickInAddsToTheLane(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.TOP, BuiltinModules.INVENTORY_PANEL);
        h.runAfterDelay(5, () -> {
            var p = shifter(h);
            var inv = p.getInventory();
            be.core().lane(0).setSlot(0, McItemVariant.of(new ItemStack(Items.COBBLESTONE)), 10);
            inv.setItem(0, new ItemStack(Items.COBBLESTONE, 20));
            var m = dev.fieldframe.neoforge.menu.LaneAccessMenu.provider(be).createMenu(1, inv, p);
            int at = -1;
            for (int i = 0; i < m.slots.size(); i++) {
                if (m.slots.get(i).container == inv && m.slots.get(i).getContainerSlot() == 0) {
                    at = i;
                }
            }
            m.quickMoveStack(p, at);
            long held = 0;
            for (int l = 0; l < 3; l++) {
                held += be.core().lane(l).totalCount();
            }
            h.assertTrue(inv.getItem(0).isEmpty() && held == 30, "thirty in the machine, are " + held + " with " + inv.getItem(0).getCount() + " still held");
            h.succeed();
        });
    }

    private static net.neoforged.neoforge.common.util.FakePlayer shifter(GameTestHelper h) {
        return net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "[ff-shift-lane]"));
    }

    private static int laneSlot(net.minecraft.world.inventory.AbstractContainerMenu m, net.minecraft.world.entity.player.Inventory inv) {
        for (int i = 0; i < m.slots.size(); i++) {
            if (m.slots.get(i).container != inv && m.slots.get(i).getItem().is(Items.COBBLESTONE)) {
                return i;
            }
        }
        throw new IllegalStateException("no lane slot shows the cobblestone");
    }
}
