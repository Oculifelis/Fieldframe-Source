package dev.fieldframe.neoforge.test;

import dev.fieldframe.core.material.RecipeFolds;
import dev.fieldframe.neoforge.recipe.RecipeBridge;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import dev.fieldframe.neoforge.Fieldframe;
import net.neoforged.fml.ModList;


/** The recipe fold table ({@code fieldframe/recipe_folds}): Railcraft's machine recipes run in Fieldframe modules. */
@GameTestHolder(Fieldframe.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecipeFoldGameTests {
    private RecipeFoldGameTests() {
    }

    /** The shipped table loads all its folds; with none of their mods present nothing is folded. */
    @GameTest(template = "empty7", timeoutTicks = 20)
    public static void foldTableLoadsAndIdlesWithoutRailcraft(GameTestHelper h) {
        h.assertTrue(RecipeFolds.all().size() == RecipeFolds.DEFAULTS.size(), RecipeFolds.DEFAULTS.size() + " folds loaded, have " + RecipeFolds.all().size());
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        // Only a run with none of the table's mods (Railcraft, Complicated Bees, ...) can expect nothing folded.
        boolean anyFoldMod = RecipeFolds.all().stream().anyMatch(f -> ModList.get().isLoaded(f.type().substring(0, Math.max(0, f.type().indexOf(':')))));
        if (!anyFoldMod) {
            h.assertTrue(bridge.folded().isEmpty(), "nothing folded without any fold mod, have " + bridge.folded().size());
        }
        h.succeed();
    }
}
