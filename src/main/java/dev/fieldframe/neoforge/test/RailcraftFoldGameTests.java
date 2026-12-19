package dev.fieldframe.neoforge.test;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.process.ProcessFamilies;
import dev.fieldframe.api.process.ProcessRecipe;
import dev.fieldframe.core.chassis.ChassisCore;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.recipe.RecipeBridge;
import dev.fieldframe.neoforge.recipe.RecipeFoldMirror;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import dev.fieldframe.neoforge.Fieldframe;

import java.util.Comparator;
import java.util.List;

/** Railcraft's machine recipes run in Fieldframe modules (run with -PwithRailcraft; registered only when Railcraft is loaded). */
@PrefixGameTestTemplate(false)
public final class RailcraftFoldGameTests {
    private RailcraftFoldGameTests() {
    }

    /**
     * With Railcraft (-PwithRailcraft): its crusher recipes run in the Crusher and its blast furnace recipes in the
     * Heater, slag included. Coke oven recipes all have a Fieldframe Pyrolyzer recipe for the same input, so they are skipped.
     */
    @GameTest(templateNamespace = Fieldframe.MOD_ID, template = "empty7", timeoutTicks = 800)
    public static void railcraftRecipesRunInModules(GameTestHelper h) {
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        ProcessRecipe crush = pick(h, bridge.recipes(ProcessFamilies.CRUSHING), "crushing");
        ProcessRecipe blast = pick(h, bridge.recipes(ProcessFamilies.HEATING), "heating");
        h.assertTrue(bridge.recipes(ProcessFamilies.PYROLYSIS).stream().noneMatch(r -> folded(r, "pyrolysis")),
                "coke oven recipes skipped: the Pyrolyzer has its own");
        ChassisBlockEntity crusher = chassisAt(h, new BlockPos(1, 2, 3));
        install(crusher, BuiltinModules.CRUSHER);
        load(crusher, crush);
        ChassisBlockEntity heater = chassisAt(h, new BlockPos(5, 2, 3));
        install(heater, BuiltinModules.HEATER);
        load(heater, blast);
        h.succeedWhen(() -> {
            check(h, crusher, crush);
            check(h, heater, blast);
        });
    }

    /**
     * With Railcraft: its own Coke Oven recipes are replaced by Fieldframe's data so they take the Pyrolyzer's input and
     * give its first product, count and creosote amount.
     */
    @GameTest(templateNamespace = Fieldframe.MOD_ID, template = "empty7", timeoutTicks = 20)
    public static void railcraftCokeOvenMatchesPyrolyzer(GameTestHelper h) {
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        String[][] pairs = {{"coal_coke", "coal_coke", "minecraft:coal"}, {"coal_coke_block", "coal_block", "minecraft:coal_block"},
                {"charcoal", "charcoal", "minecraft:logs_that_burn"}};
        for (String[] p : pairs) {
            String rcId = "railcraft:coke_oven/" + p[0];
            com.google.gson.JsonObject rc = RecipeFoldMirror.describe(h.getLevel(), rcId);
            h.assertTrue(rc != null, rcId + " loaded");
            ProcessRecipe ff = bridge.recipes(ProcessFamilies.PYROLYSIS).stream()
                    .filter(r -> r.id().equals(FfId.ff("pyrolysis/" + p[1]))).findFirst().orElse(null);
            h.assertTrue(ff != null, "fieldframe:pyrolysis/" + p[1] + " loaded");
            com.google.gson.JsonObject res = rc.getAsJsonObject("result");
            String item = res.has("id") ? res.get("id").getAsString() : res.get("item").getAsString();
            int count = res.has("count") ? res.get("count").getAsInt() : 1;
            ProcessRecipe.ItemResult want = ff.itemResults().get(0);
            h.assertTrue(item.equals(want.item().id().toString()) && count == want.count(),
                    rcId + " gives " + count + " " + item + ", Pyrolyzer gives " + want.count() + " " + want.item().id() + "; " + rc);
            h.assertTrue(rc.get("ingredient").toString().contains(p[2] + "\""), rcId + " takes " + p[2] + "; " + rc);
            long creosote = rc.has("creosoteOutput") ? rc.get("creosoteOutput").getAsLong() : -1;
            h.assertTrue(ff.fluidResult() != null && creosote == ff.fluidResult().amount(),
                    rcId + " creosote " + creosote + ", Pyrolyzer " + (ff.fluidResult() == null ? 0 : ff.fluidResult().amount()));
        }
        h.succeed();
    }

    /** With Railcraft: a rolling recipe (shaped grid, counted per key) runs in the Rolling Machine module. */
    @GameTest(templateNamespace = Fieldframe.MOD_ID, template = "empty7", timeoutTicks = 600)
    public static void railcraftRollingRunsInRollingMachine(GameTestHelper h) {
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        ProcessRecipe roll = bridge.recipes(ProcessFamilies.ROLLING).stream()
                .filter(x -> folded(x, "rolling"))
                .filter(x -> !x.itemInputs().isEmpty() && x.itemInputs().stream().noneMatch(i -> i.examples().isEmpty()))
                .filter(x -> !x.itemResults().isEmpty())
                .min(Comparator.comparingInt(ProcessRecipe::durationTicks))
                .orElse(null);
        h.assertTrue(roll != null, "a folded Railcraft rolling recipe (" + bridge.recipes(ProcessFamilies.ROLLING).size() + " rolling recipes)");
        ChassisBlockEntity be = chassisAt(h, new BlockPos(3, 2, 3));
        install(be, BuiltinModules.ROLLING_MACHINE);
        for (ProcessRecipe.ItemInput in : roll.itemInputs()) {
            be.core().lane(0).insert(in.examples().get(0), in.count(), false);
        }
        h.succeedWhen(() -> check(h, be, roll));
    }

    /** With Railcraft: four iron ingots in a Rolling Machine give the same four iron plates Railcraft's own rolling recipe gives. */
    @GameTest(templateNamespace = Fieldframe.MOD_ID, template = "empty7", timeoutTicks = 600)
    public static void railcraftRollingKeepsRailcraftResult(GameTestHelper h) {
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        var iron = dev.fieldframe.neoforge.adapter.McItemVariant.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
        List<String> takesIron = bridge.recipes(ProcessFamilies.ROLLING).stream()
                .filter(r -> r.itemInputs().stream().anyMatch(i -> i.matcher().test(iron, dev.fieldframe.neoforge.adapter.McTagLookup.INSTANCE)))
                .map(r -> r.id() + " " + r.itemInputs().stream().map(i -> i.count() + "x" + i.display()).toList() + " -> "
                        + r.itemResults().stream().map(o -> o.count() + "x" + o.item().id()).toList())
                .toList();
        com.google.gson.JsonObject rc = RecipeFoldMirror.describe(h.getLevel(), "railcraft:rolling/iron_plate");
        h.assertTrue(rc != null, "railcraft:rolling/iron_plate loaded");
        com.google.gson.JsonObject res = rc.getAsJsonObject("result");
        String want = res.has("id") ? res.get("id").getAsString() : res.get("item").getAsString();
        ChassisBlockEntity be = chassisAt(h, new BlockPos(3, 2, 3));
        install(be, BuiltinModules.ROLLING_MACHINE);
        be.core().lane(0).insert(iron, 4, false);
        h.succeedWhen(() -> {
            StringBuilder out = new StringBuilder();
            int plates = 0;
            for (int s = 0; s < be.core().lane(1).slots(); s++) {
                var v = be.core().lane(1).variant(s);
                if (v != null) {
                    out.append(be.core().lane(1).count(s)).append('x').append(v.id()).append(' ');
                    if (v.id().toString().equals(want)) {
                        plates += be.core().lane(1).count(s);
                    }
                }
            }
            h.assertTrue(plates >= 4, "4 " + want + " from 4 iron ingots; output lane: " + out + "; Railcraft's recipe: " + rc
                    + "; rolling recipes taking iron: " + takesIron);
        });
    }

    private static boolean folded(ProcessRecipe r, String familyPath) {
        return r.id().namespace().equals("fieldframe") && r.id().path().startsWith(familyPath + "/railcraft/");
    }

    /** The quickest folded Railcraft recipe in the family with one input and a certain first result. */
    private static ProcessRecipe pick(GameTestHelper h, List<ProcessRecipe> recipes, String familyPath) {
        ProcessRecipe r = recipes.stream()
                .filter(x -> folded(x, familyPath))
                .filter(x -> x.itemInputs().size() == 1 && !x.itemInputs().get(0).examples().isEmpty())
                .filter(x -> !x.itemResults().isEmpty() && x.itemResults().get(0).chance() >= 1.0)
                .filter(x -> x.totalEnergy() <= 12_000)
                .min(Comparator.comparingInt(ProcessRecipe::durationTicks))
                .orElse(null);
        h.assertTrue(r != null, "a folded Railcraft " + familyPath + " recipe among " + recipes.stream()
                .filter(x -> folded(x, familyPath)).limit(4)
                .map(x -> x.id() + " in=" + x.itemInputs().size() + " out=" + x.itemResults().stream()
                        .map(o -> o.item() + "x" + o.count() + "@" + o.chance()).toList() + " rf=" + x.totalEnergy() + " t=" + x.durationTicks())
                .toList());
        return r;
    }

    private static void load(ChassisBlockEntity be, ProcessRecipe r) {
        ProcessRecipe.ItemInput in = r.itemInputs().get(0);
        be.core().lane(0).insert(in.examples().get(0), in.count(), false);
    }

    /** Every certain product (the blast furnace's slag too) lands in the output lane and the input is used. */
    private static void check(GameTestHelper h, ChassisBlockEntity be, ProcessRecipe r) {
        for (ProcessRecipe.ItemResult out : r.itemResults()) {
            if (out.chance() >= 1.0) {
                h.assertTrue(be.core().lane(1).countOf(out.item()) >= out.count(),
                        r.id() + " gives " + out.count() + " " + out.item() + "; " + be.core().statuses());
            }
        }
        h.assertTrue(be.core().lane(0).totalCount() == 0, r.id() + " input used");
    }

    private static ChassisBlockEntity chassisAt(GameTestHelper h, BlockPos at) {
        h.setBlock(at, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(at);
        be.core().energy().receive(16_000, false);
        return be;
    }

    private static void install(ChassisBlockEntity be, FfId module) {
        ChassisCore.Result r = be.core().install(LocalFace.TOP, FieldframeRegistry.module(module), null);
        if (!r.ok()) {
            throw new IllegalStateException("install failed: " + r);
        }
    }
}
