package dev.fieldframe.neoforge.test;

import com.mojang.authlib.GameProfile;
import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.neoforge.adapter.McItemVariant;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.menu.WorkshopMenu;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** Shift-click routing on the Workshop screen and the lane (access panel) screen. */
public final class ShiftClickGameTests {
    private ShiftClickGameTests() {
    }

    private static ChassisBlockEntity chassis(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 2, 3);
        h.setBlock(c, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        return h.getBlockEntity(c, ChassisBlockEntity.class);
    }

    private static void install(ChassisBlockEntity be, LocalFace f, dev.fieldframe.api.id.FfId id) {
        var r = be.core().install(f, FieldframeRegistry.module(id), null);
        if (!r.ok()) {
            throw new IllegalStateException("install failed: " + r);
        }
    }

    private static int total(ChassisBlockEntity be, int lane) {
        int n = 0;
        for (int i = 0; i < be.core().lane(lane).slots(); i++) {
            n += be.core().lane(lane).count(i);
        }
        return n;
    }

    private static int slotOf(AbstractContainerMenu m, FakePlayer p, ItemStack s) {
        p.getInventory().setItem(0, s);
        for (int i = 0; i < m.slots.size(); i++) {
            if (m.slots.get(i).container == p.getInventory() && m.slots.get(i).getContainerSlot() == 0) {
                return i;
            }
        }
        throw new IllegalStateException("no hotbar slot");
    }

    /** Coal shift-clicked on an engine's face goes to the fuel lane (Purple), never the input lane. */
    public static void shiftClickFuelIntoEngine(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE);
        install(be, LocalFace.TOP, BuiltinModules.INVENTORY_PANEL);
        be.core().setBinding(LocalFace.BOTTOM, "fuel", 2);
        h.runAfterDelay(5, () -> fuelBody(h, be));
    }

    private static void fuelBody(GameTestHelper h, ChassisBlockEntity be) {
        FakePlayer p = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[ff-shift-test]"));
        AbstractContainerMenu m = WorkshopMenu.provider(be, LocalFace.BOTTOM).createMenu(1, p.getInventory(), p);
        for (int l = 0; l < 3; l++) {
            h.assertTrue(((WorkshopMenu) m).laneOpen(l) || l != 2, "fuel lane open");
        }
        m.quickMoveStack(p, slotOf(m, p, new ItemStack(Items.COAL, 8)));
        h.assertTrue(total(be, 2) > 0, "coal reached the fuel lane");
        h.assertTrue(total(be, 0) == 0, "coal not in input lane");
        p.getInventory().setItem(0, ItemStack.EMPTY);
        m.quickMoveStack(p, slotOf(m, p, new ItemStack(Items.DIAMOND, 4)));
        h.assertTrue(p.getInventory().getItem(0).getCount() == 4, "a non-fuel stays in the inventory");
        h.succeed();
    }

    /** Mixed items on a machine face: ore goes to the input lane, fuel (when the module burns) to the fuel lane. */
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
    public static void panelRefusesItemsThatFitNowhere(GameTestHelper h) {
        ChassisBlockEntity be = chassis(h);
        install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE);
        be.core().setBinding(LocalFace.BOTTOM, "fuel", 2);
        h.runAfterDelay(5, () -> panelBody(h, be));
    }

    private static void panelBody(GameTestHelper h, ChassisBlockEntity be) {
        McItemVariant stick = McItemVariant.of(new ItemStack(Items.DIAMOND));
        McItemVariant coal = McItemVariant.of(new ItemStack(Items.COAL));
        h.assertTrue(be.core().laneForPlayerItem(coal, null, new boolean[]{true, true, true}) == 2, "coal picks the fuel lane");
        h.assertTrue(be.core().laneForPlayerItem(coal, null, new boolean[]{true, false, false}) == 0, "coal goes to the unclaimed Orange lane when only it is open");
        h.assertTrue(be.core().laneForPlayerItem(stick, null, new boolean[]{false, false, true}) == -1, "diamond refused on a fuel-only panel");
        h.succeed();
    }

    /** Shift-clicking a lane slot with room for only part of the stack moves that part and leaves the rest. */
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
