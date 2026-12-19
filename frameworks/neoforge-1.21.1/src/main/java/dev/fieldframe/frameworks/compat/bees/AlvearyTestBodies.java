package dev.fieldframe.frameworks.compat.bees;

import com.accbdd.complicated_bees.bees.BeeHousingModifier;
import com.accbdd.complicated_bees.bees.gene.enums.EnumTolerance;
import com.accbdd.complicated_bees.block.entity.BaseBeeHousing;
import com.accbdd.complicated_bees.registry.BlocksRegistration;
import com.accbdd.complicated_bees.registry.ItemsRegistration;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import dev.fieldframe.frameworks.api.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.PipeBlock;

import java.util.List;

/**
 * Alveary test bodies, kept apart from {@link AlvearyGameTests} so nothing here loads without Complicated Bees: a 3x3x3
 * shell of Alveary Casing with the core in the middle of its north wall, and a plain apiary beside it to compare against.
 */
final class AlvearyTestBodies {
    private AlvearyTestBodies() {
    }

    private static final FfId ALVEARY = FfId.of("fieldframe_frameworks", "alveary");
    private static final BlockPos O = new BlockPos(1, 1, 2);
    private static final BlockPos CORE = O.offset(1, 1, 0);
    private static final BlockPos APIARY = new BlockPos(6, 1, 2);

    private static void build(GameTestHelper h) {
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    h.setBlock(O.offset(x, y, z), Alveary.CASING.get());
                }
            }
        }
        h.setBlock(CORE, Alveary.CORE.get());
    }

    private static AlvearyCoreEntity core(GameTestHelper h) {
        return (AlvearyCoreEntity) h.getLevel().getBlockEntity(h.absolutePos(CORE));
    }

    /** The shell forms with the core facing out of its wall, the hive in the top middle, and the walls joined. */
    static void forms(GameTestHelper h) {
        h.assertTrue(Multiblocks.get(ALVEARY) != null, "the alveary definition loaded from the built-in pack");
        build(h);
        h.succeedWhen(() -> {
            MultiblockHost m = core(h).multiblockHost();
            h.assertTrue(m.formed(), "formed");
            h.assertTrue(m.id().equals(ALVEARY), "formed as the alveary, not " + m.id());
            h.assertTrue(h.getBlockState(CORE).getValue(MultiblockHost.FORMED), "the core shows formed");
            Direction facing = h.getBlockState(CORE).getValue(AlvearyCoreBlock.FACING);
            h.assertTrue(h.absolutePos(CORE).relative(facing).equals(h.absolutePos(CORE.north())), "the core faces out of the wall, not " + facing);
            h.assertTrue(core(h).hivePos().equals(h.absolutePos(O.offset(1, 2, 1))), "the hive sits in the top middle");
            h.assertTrue(h.getBlockState(O).getValue(PipeBlock.EAST) && !h.getBlockState(O).getValue(PipeBlock.WEST), "a corner joins inward only");
        });
    }

    /** Breaking a casing stops it; putting it back starts it again. */
    static void unformsWhenBroken(GameTestHelper h) {
        build(h);
        BlockPos wall = O.offset(2, 1, 1);
        h.runAfterDelay(5, () -> {
            h.assertTrue(core(h).multiblockHost().formed(), "formed first");
            h.destroyBlock(wall);
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(!core(h).multiblockHost().formed(), "came apart");
            h.assertTrue(core(h).hivePos().equals(h.absolutePos(CORE)), "the hive moved back into the core");
            h.setBlock(wall, Alveary.CASING.get());
            core(h).multiblockHost().requestCheck();
        });
        h.runAfterDelay(25, () -> h.succeedWhen(() -> h.assertTrue(core(h).multiblockHost().formed(), "formed again")));
    }

    /** Module items come from the data map: a heater warms the hive, dirt is not a module, and a slot holds one. */
    static void modules(GameTestHelper h) {
        build(h);
        h.runAfterDelay(5, () -> {
            AlvearyCoreEntity c = core(h);
            h.assertTrue(c.multiblockHost().formed(), "formed first");
            h.assertTrue(Alveary.module(new ItemStack(Alveary.HEATER.get())) != null, "the heater is a module");
            h.assertTrue(Alveary.module(new ItemStack(Items.DIRT)) == null, "dirt is not");
            h.assertTrue(!c.getFrameItems().isItemValid(0, new ItemStack(Items.DIRT)), "the slot refuses dirt");
            int before = c.getLogic().getTemperature().ordinal();
            ItemStack left = c.getFrameItems().insertItem(0, new ItemStack(Alveary.HEATER.get(), 3), false);
            h.assertTrue(left.getCount() == 2, "a slot takes one module");
            List<BeeHousingModifier> mods = c.getHousingModifiers();
            h.assertTrue(mods.size() == 2, "the alveary's own bonus and one module, not " + mods.size());
            h.assertTrue(mods.get(1).getTemperatureMod() == EnumTolerance.UP_1, "the heater warms by one step");
            h.assertTrue(mods.get(0).getProductivityMod() > 1f, "the alveary adds productivity");
            int after = c.getLogic().getTemperature().ordinal();
            h.assertTrue(after == before + 1, "the hive got warmer: " + before + " -> " + after);
            h.succeed();
        });
    }

    /** A princess and drone mate about twice as fast in the alveary as in an apiary (alveary.speed 2). */
    static void faster(GameTestHelper h) {
        build(h);
        h.setBlock(APIARY, BlocksRegistration.APIARY.get());
        int[] start = new int[2];
        h.runAfterDelay(5, () -> {
            h.assertTrue(core(h).multiblockHost().formed(), "formed first");
            for (BaseBeeHousing b : List.of(core(h), apiary(h))) {
                b.getBeeItems().setStackInSlot(0, new ItemStack(ItemsRegistration.PRINCESS.get()));
                b.getBeeItems().setStackInSlot(1, new ItemStack(ItemsRegistration.DRONE.get()));
            }
        });
        h.runAfterDelay(6, () -> {
            start[0] = core(h).getData().get(0);
            start[1] = apiary(h).getData().get(0);
        });
        h.runAfterDelay(10, () -> {
            int alveary = core(h).getData().get(0) - start[0];
            int apiary = apiary(h).getData().get(0) - start[1];
            for (BaseBeeHousing b : List.of(core(h), apiary(h))) {
                b.getBeeItems().setStackInSlot(0, ItemStack.EMPTY);
                b.getBeeItems().setStackInSlot(1, ItemStack.EMPTY);
            }
            h.assertTrue(apiary > 0, "the apiary mated at all");
            h.assertTrue(alveary >= 2 * apiary, "alveary " + alveary + " vs apiary " + apiary + " in four ticks");
            h.succeed();
        });
    }

    private static BaseBeeHousing apiary(GameTestHelper h) {
        return (BaseBeeHousing) h.getLevel().getBlockEntity(h.absolutePos(APIARY));
    }
}
