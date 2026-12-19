package dev.fieldframe.frameworks.compat.fundamentum;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.resource.ItemVariant;
import dev.fieldframe.frameworks.Frameworks;
import dev.fieldframe.frameworks.FwContent;
import dev.fieldframe.frameworks.PatternControllerEntity;
import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import dev.fieldframe.frameworks.api.multiblock.Multiblocks;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Consumer;

/**
 * Pattern machine tests with the test press from {@code src/gametest/resources}: a 3x3x3 cube of Frame Casing with the
 * controller in the front of the bottom layer and a vault in the middle, running a test pressing family.
 */
public final class PatternGameTests {
    private PatternGameTests() {
    }

    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Frameworks.MOD_ID);
    private static final FfId PRESS = FfId.of("fieldframe_frameworks_test", "press");
    private static final BlockPos O = new BlockPos(1, 1, 1);
    private static final BlockPos CONTROLLER = O.offset(1, 0, 0);
    private static final BlockPos VAULT = O.offset(1, 1, 1);

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Frameworks.MOD_ID, path);
    }

    public static void register(IEventBus bus) {
        String[][] tests = {
                {"pattern_machine_forms_with_sockets", "100"},
                {"pattern_machine_runs_recipes", "300"},
                {"pattern_machine_unforms_when_broken", "200"},
                {"pattern_machine_needs_the_full_shape", "100"},
                {"pattern_machine_skips_a_bad_file", "20"},
                {"script_machine_forms", "100"},
        };
        FUNCTIONS.register(tests[0][0], () -> PatternGameTests::forms);
        FUNCTIONS.register(tests[1][0], () -> PatternGameTests::runsRecipes);
        FUNCTIONS.register(tests[2][0], () -> PatternGameTests::unformsWhenBroken);
        FUNCTIONS.register(tests[3][0], () -> PatternGameTests::needsFullShape);
        FUNCTIONS.register(tests[4][0], () -> PatternGameTests::skipsBadFile);
        FUNCTIONS.register(tests[5][0], () -> PatternGameTests::scriptForms);
        FUNCTIONS.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(id("pattern"), new TestEnvironmentDefinition.AllOf(List.of()));
            for (String[] t : tests) {
                event.registerTest(id(t[0]), new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id(t[0])),
                        new TestData<>(env, id("empty9"), Integer.parseInt(t[1]), 0, true)));
            }
        });
    }

    private static void build(GameTestHelper h, boolean vault) {
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    h.setBlock(O.offset(x, y, z), FwContent.CASING.get());
                }
            }
        }
        h.setBlock(VAULT, vault ? FwContent.VAULT.get() : FwContent.CASING.get());
        h.setBlock(CONTROLLER, FwContent.PATTERN_CONTROLLER.get());
    }

    private static MultiblockHost host(GameTestHelper h) {
        return ((PatternControllerEntity) h.getLevel().getBlockEntity(h.absolutePos(CONTROLLER))).multiblockHost();
    }

    /** The cube forms: 25 casings become sockets and the vault adds three slots to the definition's four. */
    public static void forms(GameTestHelper h) {
        h.assertTrue(Multiblocks.get(PRESS) != null, "the test press definition loaded; skipped: " + FundamentumMultiblocks.skipped());
        build(h, true);
        h.succeedWhen(() -> {
            MultiblockHost m = host(h);
            h.assertTrue(m.formed(), "formed");
            h.assertTrue(m.id().equals(PRESS), "formed as the test press, not " + m.id());
            h.assertTrue(m.sockets().size() == 25, "25 sockets, not " + m.sockets().size());
            h.assertTrue(m.hub().slotsPerLane() == 7, "4 + 3 slots, not " + m.hub().slotsPerLane());
            h.assertTrue(m.roles().getOrDefault("vault", 0) == 1, "one vault counted");
            h.assertTrue(h.getBlockState(CONTROLLER).getValue(MultiblockHost.FORMED), "the controller shows formed");
        });
    }

    /** Clay in Orange storage turns into bricks in Green, two at a time, with RF taken. */
    public static void runsRecipes(GameTestHelper h) {
        build(h, true);
        ItemVariant clay = FieldframeForgeApi.variantOf(new ItemStack(Items.CLAY_BALL));
        ItemVariant brick = FieldframeForgeApi.variantOf(new ItemStack(Items.BRICK));
        h.runAfterDelay(5, () -> {
            MultiblockHost m = host(h);
            h.assertTrue(m.formed(), "formed before loading it");
            m.hub().energy().receive(10_000, false);
            m.hub().items(0).insert(clay, 4, false);
        });
        h.runAfterDelay(10, () -> h.succeedWhen(() -> {
            MultiblockHost m = host(h);
            h.assertTrue(m.hub().items(1).countOf(brick) == 4, "four bricks in Green, not " + m.hub().items(1).countOf(brick));
            h.assertTrue(m.hub().itemCount(0) == 0, "Orange empty");
            h.assertTrue(m.hub().rfStored() < 10_000, "RF was used");
        }));
    }

    /** Breaking a casing unforms it with the contents kept; putting it back forms it again. */
    public static void unformsWhenBroken(GameTestHelper h) {
        build(h, true);
        BlockPos wall = O.offset(2, 1, 1);
        ItemVariant diamond = FieldframeForgeApi.variantOf(new ItemStack(Items.DIAMOND));
        h.runAfterDelay(5, () -> {
            h.assertTrue(host(h).formed(), "formed first");
            host(h).hub().items(1).insert(diamond, 5, false);
            h.destroyBlock(wall);
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(!host(h).formed(), "came apart");
            h.assertTrue(!h.getBlockState(CONTROLLER).getValue(MultiblockHost.FORMED), "the controller shows unformed");
            h.assertTrue(host(h).hub().items(1).countOf(diamond) == 5, "the diamonds stayed");
            h.setBlock(wall, FwContent.CASING.get());
            host(h).requestCheck();
        });
        h.runAfterDelay(25, () -> h.succeedWhen(() -> h.assertTrue(host(h).formed(), "formed again")));
    }

    /** With a casing where the vault goes, the pattern does not match, so nothing forms. */
    public static void needsFullShape(GameTestHelper h) {
        build(h, false);
        h.runAfterDelay(10, () -> {
            h.assertTrue(!host(h).formed(), "no vault, no machine");
            h.succeed();
        });
    }

    /** A file whose socket letter is not Frame Casing is skipped and named, and the good one still loads. */
    public static void skipsBadFile(GameTestHelper h) {
        FfId bad = FfId.of("fieldframe_frameworks_test", "bad");
        h.assertTrue(FundamentumMultiblocks.skipped().containsKey(bad), "bad.json skipped: " + FundamentumMultiblocks.skipped());
        h.assertTrue(Multiblocks.get(bad) == null, "bad.json not defined");
        h.assertTrue(Multiblocks.get(PRESS) != null, "the press still defined");
        h.succeed();
    }

    /**
     * With KubeJS loaded, the test kiln from {@code src/gametest/kubejs} (an inline shape with a crucible role letter)
     * is defined and forms with 16 casing sockets. Without KubeJS there is nothing to check.
     */
    public static void scriptForms(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            h.succeed();
            return;
        }
        FfId kiln = FfId.of("fieldframe_frameworks_test", "script_kiln");
        h.assertTrue(Multiblocks.get(kiln) != null, "the script kiln is defined; skipped: " + FundamentumMultiblocks.skipped());
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 2; y++) {
                for (int z = 0; z < 3; z++) {
                    h.setBlock(O.offset(x, y, z), FwContent.CASING.get());
                }
            }
        }
        h.setBlock(O.offset(1, 0, 1), FwContent.CRUCIBLE.get());
        h.setBlock(CONTROLLER, FwContent.PATTERN_CONTROLLER.get());
        h.succeedWhen(() -> {
            MultiblockHost m = host(h);
            h.assertTrue(m.formed(), "formed");
            h.assertTrue(m.id().equals(kiln), "formed as the kiln, not " + m.id());
            h.assertTrue(m.sockets().size() == 16, "16 sockets, not " + m.sockets().size());
            h.assertTrue(m.roles().getOrDefault("crucible", 0) == 1, "one crucible counted");
        });
    }
}
