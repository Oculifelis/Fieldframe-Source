package dev.fieldframe.frameworks.compat.bees;

import dev.fieldframe.frameworks.Frameworks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;

/**
 * Alveary GameTests. 1.21.1 finds test holders by annotation whether or not Complicated Bees is there, so each test
 * passes at once without it and otherwise runs its body in {@link AlvearyTestBodies}.
 */
@net.neoforged.neoforge.gametest.GameTestHolder(Frameworks.MOD_ID)
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class AlvearyGameTests {
    private AlvearyGameTests() {
    }

    private static boolean skip(GameTestHelper h) {
        if (ModList.get().isLoaded("complicated_bees")) {
            return false;
        }
        h.succeed();
        return true;
    }

    @GameTest(template = "empty9", timeoutTicks = 100)
    public static void alvearyForms(GameTestHelper h) {
        if (!skip(h)) {
            AlvearyTestBodies.forms(h);
        }
    }

    @GameTest(template = "empty9", timeoutTicks = 100)
    public static void alvearyUnformsWhenBroken(GameTestHelper h) {
        if (!skip(h)) {
            AlvearyTestBodies.unformsWhenBroken(h);
        }
    }

    @GameTest(template = "empty9", timeoutTicks = 100)
    public static void alvearyModulesChangeTheHive(GameTestHelper h) {
        if (!skip(h)) {
            AlvearyTestBodies.modules(h);
        }
    }

    @GameTest(template = "empty9", timeoutTicks = 100)
    public static void alvearyWorksFasterThanAnApiary(GameTestHelper h) {
        if (!skip(h)) {
            AlvearyTestBodies.faster(h);
        }
    }
}
