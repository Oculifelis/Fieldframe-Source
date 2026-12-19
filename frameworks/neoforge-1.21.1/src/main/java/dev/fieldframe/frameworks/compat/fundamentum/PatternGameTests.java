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
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;

import java.util.List;

/**
 * Pattern machine tests with the test press from {@code src/gametest/resources}: a 3x3x3 cube of Frame Casing with the
 * controller in the front of the bottom layer and a vault in the middle, running a test pressing family.
 */
@net.neoforged.neoforge.gametest.GameTestHolder(Frameworks.MOD_ID)
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class PatternGameTests {
    private PatternGameTests() {
    }

    private static final FfId PRESS = FfId.of("fieldframe_frameworks_test", "press");
    private static final BlockPos O = new BlockPos(1, 1, 1);
    private static final BlockPos CONTROLLER = O.offset(1, 0, 0);
    private static final BlockPos VAULT = O.offset(1, 1, 1);

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, path);
    }

    public static void register(IEventBus bus) {}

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
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=100)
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
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=300)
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
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=200)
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
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=100)
    public static void needsFullShape(GameTestHelper h) {
        build(h, false);
        h.runAfterDelay(10, () -> {
            h.assertTrue(!host(h).formed(), "no vault, no machine");
            h.succeed();
        });
    }

    /** A file whose socket letter is not Frame Casing is skipped and named, and the good one still loads. */
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=20)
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
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=100)
    public static void scriptForms(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            h.assertTrue(!Boolean.getBoolean("frameworks.checkKubeJS"), "Requested KubeJS must be loaded");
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
            Frameworks.LOG.info("FRAMEWORKS_SCRIPT_MACHINE_PASS sockets={} roles={}",m.sockets().size(),m.roles());
        });
    }
    @net.minecraft.gametest.framework.GameTest(template="empty9", timeoutTicks=300)
    public static void restoresControllerState(GameTestHelper h) {
        build(h,true);
        h.runAfterDelay(5,()->{
            var level=h.getLevel();var pos=h.absolutePos(CONTROLLER);var m=host(h);
            h.assertTrue(m.formed(),"machine forms before saving");
            m.hub().energy().receive(10_000,false);
            m.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(Items.CLAY_BALL)),4,false);
            m.tick();m.tick();h.assertTrue(m.running()>0,"operation starts before unloading");
            var old=(PatternControllerEntity)level.getBlockEntity(pos);var saved=old.saveWithoutMetadata(level.registryAccess());
            old.onChunkUnloaded();
            var fresh=new PatternControllerEntity(pos,level.getBlockState(pos));fresh.setLevel(level);fresh.loadWithComponents(saved,level.registryAccess());
            level.setBlockEntity(fresh);
        });
        h.runAfterDelay(10,()->h.succeedWhen(()->{
            var m=host(h);var brick=FieldframeForgeApi.variantOf(new ItemStack(Items.BRICK));
            h.assertTrue(m.formed(),"restored controller reforms");
            h.assertTrue(m.hub().items(1).countOf(brick)==4&&m.hub().itemCount(0)==0,"pending operations and input survive without loss or duplication");
            h.assertTrue(m.hub().rfStored()>0&&m.hub().rfStored()<10_000,"stored energy and processing cost survive");
            Frameworks.LOG.info("FRAMEWORKS_PERSISTENCE_PASS outputs=4");
        }));
    }
}
