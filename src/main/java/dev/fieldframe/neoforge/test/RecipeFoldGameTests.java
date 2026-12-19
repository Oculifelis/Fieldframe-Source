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

    /** The shipped table loads its three Railcraft folds; without Railcraft nothing is folded. */
    @GameTest(template = "empty7", timeoutTicks = 20)
    public static void foldTableLoadsAndIdlesWithoutRailcraft(GameTestHelper h) {
        h.assertTrue(RecipeFolds.all().size() == 3, "3 folds loaded, have " + RecipeFolds.all().size());
        RecipeBridge bridge = RecipeBridge.forLevel(h.getLevel());
        if (!ModList.get().isLoaded("railcraft")) {
            h.assertTrue(bridge.folded().isEmpty(), "nothing folded without Railcraft, have " + bridge.folded().size());
        }
        h.succeed();
    }
}
