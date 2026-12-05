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
}
