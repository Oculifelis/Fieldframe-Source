package dev.fieldframe.frameworks;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import java.util.ArrayList;
import java.util.UUID;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.resource.ItemVariant;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Consumer;

/**
 * In-world tests of the Grand Frame, through the public API and vanilla interaction only: a frame is built block by
 * block, modules are installed by a mock player using module items on the casings, and storage is read through the
 * core's {@code MachineHub}.
 */
public final class FwGameTests {
    private FwGameTests() {
    }

    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Frameworks.MOD_ID);

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Frameworks.MOD_ID, path);
    }

    static void register(IEventBus bus) {
        String[][] tests = {
                {"grand_frame_forms_with_sockets", "100"},
                {"grand_frame_sockets_share_storage", "600"},
                {"grand_frame_breaks_and_reforms", "300"},
                {"grand_frame_component_removed_spills", "300"},
                {"foundry_melts_and_alloys_bronze", "1500"},
                {"gantry_quarries_the_area_inside", "1200"},
                {"gantry_reports_an_open_ring", "100"},
                {"starcore_held_by_a_controller_program", "1600"},
                {"starcore_without_control_escapes", "1200"},
                {"foundry_alloys_sync_to_clients", "20"},
                {"cooling_tower_condenses_steam", "200"},
                {"arc_furnace_smelts_and_alloys", "200"},
                {"deuterium_bucket_places_and_flows", "100"},
                {"recipes_resolve", "100"},
                {"starcore_fuel_comes_from_tags", "20"},
                {"jade_lines_round_trip_frame", "100"},
                {"jade_lines_round_trip_gantry", "100"},
                {"block_drops_can_be_blown_up", "40"},
        };
        FUNCTIONS.register(tests[0][0], () -> FwGameTests::formsWithSockets);
        FUNCTIONS.register(tests[1][0], () -> FwGameTests::socketsShareStorage);
        FUNCTIONS.register(tests[2][0], () -> FwGameTests::breaksAndReforms);
        FUNCTIONS.register(tests[3][0], () -> FwGameTests::componentRemovedSpills);
        FUNCTIONS.register(tests[4][0], () -> FwGameTests::foundryMeltsAndAlloysBronze);
        FUNCTIONS.register(tests[5][0], () -> FwGameTests::gantryQuarries);
        FUNCTIONS.register(tests[6][0], () -> FwGameTests::gantryOpenRing);
        FUNCTIONS.register(tests[7][0], () -> FwGameTests::starcoreHeld);
        FUNCTIONS.register(tests[8][0], () -> FwGameTests::starcoreEscapes);
        FUNCTIONS.register(tests[9][0], () -> FwGameTests::alloysSync);
        FUNCTIONS.register(tests[10][0], () -> FwGameTests::coolingTowerCondensesSteam);
        FUNCTIONS.register(tests[11][0], () -> FwGameTests::arcFurnaceSmeltsAndAlloys);
        FUNCTIONS.register(tests[12][0], () -> FwGameTests::deuteriumBucketPlacesAndFlows);
        FUNCTIONS.register(tests[13][0], () -> FwGameTests::recipesResolve);
        FUNCTIONS.register(tests[14][0], () -> FwGameTests::starcoreFuelFromTags);
        FUNCTIONS.register(tests[15][0], () -> FwGameTests::jadeLinesFrame);
        FUNCTIONS.register(tests[16][0], () -> FwGameTests::jadeLinesGantry);
        FUNCTIONS.register(tests[17][0], () -> FwGameTests::blockDropsCanBeBlownUp);
        FUNCTIONS.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
            for (String[] t : tests) {
                event.registerTest(id(t[0]), new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id(t[0])),
                        new TestData<>(env, id("empty9"), Integer.parseInt(t[1]), 0, true)));
            }
        });
    }

    /** Frame corner (relative). A 5x5x5 frame spans O .. O+4; its core sits on the bottom front edge. */
    private static final BlockPos O = new BlockPos(1, 1, 1);
    private static final BlockPos CORE = O.offset(2, 0, 0);

    private static void build(GameTestHelper h, int size) {
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    boolean outside = x == 0 || y == 0 || z == 0 || x == size - 1 || y == size - 1 || z == size - 1;
                    if (outside) {
                        h.setBlock(O.offset(x, y, z), FwContent.CASING.get());
                    }
                }
            }
        }
        h.setBlock(CORE, FwContent.CORE.get());
    }

    private static FrameCoreEntity core(GameTestHelper h) {
        return (FrameCoreEntity) h.getLevel().getBlockEntity(h.absolutePos(CORE));
    }

    private static void install(GameTestHelper h, Player p, BlockPos at, Direction side, String module) {
        ItemStack stack = new ItemStack(FieldframeForgeApi.moduleItem(FfId.parse(module)));
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos abs = h.absolutePos(at);
        Vec3 hit = Vec3.atCenterOf(abs).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
        h.getLevel().getBlockState(abs).useItemOn(stack, h.getLevel(), p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, abs, false));
    }

    /** A 5x5x5 frame with a vault and a cell inside forms: 54 sockets, the vault's slots and the cell's RF. */
    public static void formsWithSockets(GameTestHelper h) {
        build(h, 5);
        h.setBlock(O.offset(2, 2, 2), FwContent.VAULT.get());
        h.setBlock(O.offset(1, 1, 1), FwContent.CELL.get());
        h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c != null && c.formed(), "formed: " + (c == null ? "no core" : c.lastCheck()));
            h.assertTrue(c.hub().linkedSockets() == 54, "54 sockets linked, not " + c.hub().linkedSockets());
            h.assertTrue(c.hub().slotsPerLane() == GrandFrame.baseSlots() + 3, "a vault adds 3 slots");
            h.assertTrue(c.hub().rfCapacity() == GrandFrame.baseRf() + 1_000_000, "a cell adds 1,000,000 RF");
        });
    }

    /** A heater in one wall smelts with power from a fuel engine in another, from the frame's one storage. */
    public static void socketsShareStorage(GameTestHelper h) {
        build(h, 5);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        h.runAfterDelay(5, () -> {
            install(h, p, O.offset(2, 4, 2), Direction.UP, "fieldframe:heater");
            install(h, p, O.offset(2, 2, 4), Direction.SOUTH, "fieldframe:fuel_engine");
            FrameCoreEntity c = core(h);
            ItemVariant ore = FieldframeForgeApi.variantOf(new ItemStack(Items.RAW_IRON));
            ItemVariant coal = FieldframeForgeApi.variantOf(new ItemStack(Items.COAL));
            c.hub().items(0).insert(ore, 2, false);
            c.hub().items(2).insert(coal, 1, false);
        });
        h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            ItemVariant ingot = FieldframeForgeApi.variantOf(new ItemStack(Items.IRON_INGOT));
            h.assertTrue(c.hub().items(1).countOf(ingot) == 2, "two ingots in the frame's Green storage");
        });
    }

    /** Breaking a wall casing takes the frame apart (sockets dormant, contents kept); putting it back re-forms it. */
    public static void breaksAndReforms(GameTestHelper h) {
        build(h, 5);
        BlockPos wall = O.offset(4, 2, 2);
        h.runAfterDelay(5, () -> {
            core(h).hub().items(1).insert(FieldframeForgeApi.variantOf(new ItemStack(Items.DIAMOND)), 5, false);
            h.destroyBlock(wall);
            core(h).requestCheck();
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(!core(h).formed(), "came apart");
            h.assertTrue(core(h).hub().linkedSockets() == 0, "no sockets linked");
            h.assertTrue(core(h).hub().itemCount(1) == 5, "the diamonds stayed in the core");
            h.setBlock(wall, FwContent.CASING.get());
            core(h).requestCheck();
        });
        h.runAfterDelay(25, () -> h.succeedWhen(() -> {
            h.assertTrue(core(h).formed(), "formed again");
            h.assertTrue(core(h).hub().linkedSockets() == 54, "all sockets back");
        }));
    }

    /** Removing a vault shrinks the storage; the stacks that no longer fit drop at the core. */
    public static void componentRemovedSpills(GameTestHelper h) {
        build(h, 5);
        BlockPos vault = O.offset(2, 2, 2);
        h.setBlock(vault, FwContent.VAULT.get());
        h.runAfterDelay(5, () -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.hub().slotsPerLane() == 7, "seven slots with the vault");
            for (int i = 0; i < 7; i++) {
                c.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(i % 2 == 0 ? Items.COBBLESTONE : Items.DIRT)), 64, false);
            }
            h.destroyBlock(vault);
            c.requestCheck();
        });
        h.runAfterDelay(15, () -> h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.hub().slotsPerLane() == 4, "back to four slots");
            h.assertTrue(c.hub().itemCount(0) == 4 * 64, "four stacks kept");
            h.assertItemEntityPresent(Items.COBBLESTONE, CORE.above(), 3);
        }));
    }

    /** A 5 by 5 ring of rails at height 4 with the controller in its north side; dirt fills the area inside below. */
    private static final BlockPos RING = new BlockPos(1, 4, 1);
    private static final BlockPos CONTROLLER = RING.offset(2, 0, 0);

    private static void ring(GameTestHelper h, boolean closed) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                boolean edge = x == 0 || z == 0 || x == 4 || z == 4;
                if (!edge || (!closed && x == 4 && z == 2)) {
                    continue;
                }
                h.setBlock(RING.offset(x, 0, z), x == 2 && z == 0 ? FwContent.GANTRY_CONTROLLER.get() : FwContent.GANTRY_RAIL.get());
            }
        }
    }

    private static GantryControllerEntity gantry(GameTestHelper h) {
        return (GantryControllerEntity) h.getLevel().getBlockEntity(h.absolutePos(CONTROLLER));
    }

    /** Gantry: a Block Breaker on the controller's top makes it a quarry; the head clears the dirt into Green storage. */
    public static void gantryQuarries(GameTestHelper h) {
        ring(h, true);
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 2; y <= 3; y++) {
                    h.setBlock(RING.offset(x, y - RING.getY(), z), net.minecraft.world.level.block.Blocks.DIRT);
                }
            }
        }
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        h.runAfterDelay(5, () -> {
            install(h, p, CONTROLLER, Direction.UP, "fieldframe:block_breaker");
            gantry(h).hub().energy().receive(100_000, false);
        });
        h.succeedWhen(() -> {
            GantryControllerEntity g = gantry(h);
            h.assertTrue(g.formed() && g.head() != null, "formed with a head: " + g.status());
            h.assertTrue(g.program() == GantryControllerEntity.Program.QUARRY, "quarry program, not " + g.program());
            ItemVariant dirt = FieldframeForgeApi.variantOf(new ItemStack(Items.DIRT));
            h.assertTrue(g.hub().items(1).countOf(dirt) == 18, "18 dirt in Green storage, not " + g.hub().items(1).countOf(dirt) + " (" + g.status() + ")");
            for (int x = 1; x <= 3; x++) {
                for (int z = 1; z <= 3; z++) {
                    for (int y = 2; y <= 3; y++) {
                        h.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, RING.offset(x, y - RING.getY(), z));
                    }
                }
            }
        });
    }

    /**
     * The Jade overlay's lines survive the trip to the client: each report line is encoded, sent as a JSON string,
     * parsed and rebuilt, and comes back with the same keys, arguments and text.
     */
    private static void roundTrip(GameTestHelper h, List<net.minecraft.network.chat.Component> lines, String what) {
        h.assertTrue(!lines.isEmpty(), what + " has report lines");
        com.google.gson.JsonArray sent = new com.google.gson.JsonArray();
        lines.forEach(l -> sent.add(dev.fieldframe.frameworks.compat.jade.LineCodec.encode(l)));
        com.google.gson.JsonArray got = com.google.gson.JsonParser.parseString(sent.toString()).getAsJsonArray();
        h.assertTrue(got.size() == lines.size(), what + ": " + got.size() + " lines back, not " + lines.size());
        boolean keyed = false;
        for (int i = 0; i < lines.size(); i++) {
            Object back = dev.fieldframe.frameworks.compat.jade.LineCodec.decode(got.get(i));
            String text = back instanceof net.minecraft.network.chat.Component c ? c.getString() : back.toString();
            h.assertTrue(text.equals(lines.get(i).getString()), what + " line " + i + ": '" + text + "' vs '" + lines.get(i).getString() + "'");
            h.assertTrue(dev.fieldframe.frameworks.compat.jade.LineCodec.encode(back).equals(sent.get(i)), what + " line " + i + " re-encodes the same");
            keyed |= sent.get(i).isJsonObject();
        }
        h.assertTrue(keyed, what + " sends translation keys, not fixed text");
    }

    public static void jadeLinesFrame(GameTestHelper h) {
        build(h, 5);
        h.setBlock(O.offset(2, 2, 2), FwContent.VAULT.get());
        h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c != null && c.formed(), "formed");
            roundTrip(h, c.describeLines(), "frame");
        });
    }

    public static void jadeLinesGantry(GameTestHelper h) {
        ring(h, true);
        h.succeedWhen(() -> {
            GantryControllerEntity g = gantry(h);
            h.assertTrue(g != null && g.formed(), "formed");
            roundTrip(h, g.describeLines(), "gantry");
        });
    }

    /** A ring with a gap does not form, places no head, and says why. */
    public static void gantryOpenRing(GameTestHelper h) {
        ring(h, false);
        h.runAfterDelay(50, () -> h.succeedWhen(() -> {
            GantryControllerEntity g = gantry(h);
            h.assertTrue(!g.formed() && g.head() == null, "not formed");
            h.assertTrue(g.status() == GantryStatus.RING_PROBLEM, "status ring_problem, not " + g.status());
            // Save/load round trip: the one status value comes back as it was saved.
            var tag = g.saveWithFullMetadata(h.getLevel().registryAccess());
            GantryControllerEntity fresh = new GantryControllerEntity(g.getBlockPos(), g.getBlockState());
            fresh.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                    net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess(), tag));
            h.assertTrue(fresh.status() == g.status() && fresh.formed() == g.formed() && fresh.done() == g.done(),
                    "round trip kept " + g.status() + ", got " + fresh.status());
        }));
    }

    /**
     * A 5 by 5 by 5 Starcore: six Frame Cells and four containment coils inside, eight Field Magnets on the top wall, a
     * Plasma Injector, a Plasma Probe and (if {@code program} is given) a Controller Plate on the south wall; full RF,
     * deuterium in the Orange tank and Ender Alloy dust in Purple storage.
     */
    private static void starcore(GameTestHelper h, String program) {
        build(h, 5);
        int cells = 0;
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                if (cells < 6) {
                    h.setBlock(O.offset(x, 1, z), FwContent.CELL.get());
                    cells++;
                }
            }
        }
        h.setBlock(O.offset(1, 2, 1), FwContent.COIL.get());
        h.setBlock(O.offset(3, 2, 1), FwContent.COIL.get());
        h.setBlock(O.offset(1, 2, 3), FwContent.COIL.get());
        h.setBlock(O.offset(3, 2, 3), FwContent.COIL.get());
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        h.runAfterDelay(5, () -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.isStarcore() && c.plasma().coils() == 4, "a Starcore with four coils: " + c.lastCheck());
            int magnets = 0;
            for (int x = 1; x <= 3; x++) {
                for (int z = 1; z <= 3; z++) {
                    if (magnets < 8) {
                        install(h, p, O.offset(x, 4, z), Direction.UP, StarcoreModules.FIELD_MAGNET.toString());
                        magnets++;
                    }
                }
            }
            install(h, p, O.offset(2, 2, 4), Direction.SOUTH, StarcoreModules.PLASMA_INJECTOR.toString());
            install(h, p, O.offset(1, 2, 4), Direction.SOUTH, StarcoreModules.PLASMA_PROBE.toString());
            if (program != null) {
                install(h, p, O.offset(3, 2, 4), Direction.SOUTH, "fieldframe:controller_plate");
                h.assertTrue(FieldframeForgeApi.setConfig(h.getLevel(), h.absolutePos(O.offset(3, 2, 4)), dev.fieldframe.api.face.LocalFace.FRONT,
                        new dev.fieldframe.api.data.FfData().putString("program", program)), "program set");
                h.assertTrue(FieldframeForgeApi.setBinding(h.getLevel(), h.absolutePos(O.offset(2, 2, 4)), dev.fieldframe.api.face.LocalFace.FRONT,
                        "rate", 2), "injector rate on signal 3");
            }
            c.hub().energy().receive(c.hub().rfCapacity(), false);
            c.hub().tank(0).fill(FieldframeForgeApi.variantOf(FwFluids.DEUTERIUM.get()), 4_000, false);
            Identifier dust = Identifier.fromNamespaceAndPath("fieldframe", "ender_alloy_dust");
            c.hub().items(2).insert(FieldframeForgeApi.variantOf(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(dust))), 8, false);
        });
    }

    /** The Starcore's fuel and dust come from the starcore_fuel and starcore_fuel_dust tags, whose defaults ship as data. */
    public static void starcoreFuelFromTags(GameTestHelper h) {
        h.assertTrue(FwTags.fuel(StarcoreModules.DEUTERIUM), "deuterium is in the starcore_fuel tag");
        h.assertTrue(FwTags.fuelDust(StarcoreModules.ENDER_ALLOY_DUST), "ender alloy dust is in the starcore_fuel_dust tag");
        h.assertFalse(FwTags.fuel(dev.fieldframe.api.id.FfId.of("minecraft", "water")), "water is not Starcore fuel");
        h.assertFalse(FwTags.fuelDust(dev.fieldframe.api.id.FfId.of("minecraft", "redstone")), "redstone is not Starcore dust");
        h.succeed();
    }

    /** A controller program that cuts the fuel when the pressure nears the field holds a Starcore lit for 1,000 ticks. */
    public static void starcoreHeld(GameTestHelper h) {
        starcore(h, "# pressure on signal 1, injector rate on signal 3\n"
                + "when ch 1 > 11 then set ch 3 = 0\n"
                + "when ch 1 < 8 then set ch 3 = 15\n");
        int[] lit = {0};
        long[] rf = {0};
        h.onEachTick(() -> {
            FrameCoreEntity c = core(h);
            if (c != null && c.plasma().lit()) {
                lit[0]++;
                rf[0] += c.plasma().lastPower();
            }
        });
        h.succeedWhen(() -> {
            Plasma pl = core(h).plasma();
            h.assertTrue(pl.escapes() == 0, "no escapes");
            h.assertTrue(lit[0] >= 1_000, "lit for 1,000 ticks (" + lit[0] + " so far, " + Math.round(pl.temperature()) + " MK, pressure "
                    + pl.pressureLevel() + "/15)");
            h.assertTrue(rf[0] / lit[0] > 10_000, "more than 10,000 RF a tick on average, not " + rf[0] / Math.max(1, lit[0]));
        });
    }

    /** Without control (the injector always full) the plasma heats up until the pressure passes the field and escapes. */
    public static void starcoreEscapes(GameTestHelper h) {
        starcore(h, null);
        boolean[] wasLit = {false};
        h.onEachTick(() -> {
            FrameCoreEntity c = core(h);
            wasLit[0] |= c != null && c.plasma().lit();
        });
        h.succeedWhen(() -> {
            Plasma pl = core(h).plasma();
            h.assertTrue(wasLit[0], "it ignited");
            h.assertTrue(pl.escapes() >= 1 && !pl.lit(), "the plasma escaped and the core went out (" + Math.round(pl.temperature()) + " MK)");
            h.assertTrue(pl.wear() >= 1, "the coils wore");
        });
    }

    /** Foundry: three copper ingots and a tin ingot melt, combine into bronze in the pool, and bronze pours out. */
    /** The alloys JEI shows on a client come from the server through FwNetwork: the round trip keeps every alloy. */
    public static void alloysSync(GameTestHelper h) {
        List<FoundryAlloys.Alloy> before = FoundryAlloys.all();
        h.assertTrue(!before.isEmpty(), "alloy data loaded");
        String json = FoundryAlloys.toJson();
        FoundryAlloys.acceptSync("{not json");
        h.assertTrue(FoundryAlloys.all().equals(before), "bad input keeps the alloys");
        FoundryAlloys.acceptSync(json);
        h.assertTrue(FoundryAlloys.all().equals(before), "the round trip keeps every alloy: " + FoundryAlloys.all().size() + " of " + before.size());
        h.succeed();
    }

    public static void foundryMeltsAndAlloysBronze(GameTestHelper h) {
        build(h, 5);
        h.setBlock(O.offset(2, 2, 2), FwContent.CRUCIBLE.get());
        h.setBlock(O.offset(1, 1, 1), FwContent.CELL.get());
        h.runAfterDelay(5, () -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.formed() && c.foundry().crucibles() == 1, "a foundry with one crucible: " + c.lastCheck());
            c.hub().energy().receive(800_000, false);
            c.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(Items.COPPER_INGOT)), 3, false);
            Identifier tin = Identifier.fromNamespaceAndPath("metallurgy", "tin_ingot");
            c.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(tin))), 1, false);
        });
        h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            var bronze = FieldframeForgeApi.variantOf(net.minecraft.core.registries.BuiltInRegistries.FLUID.getValue(Identifier.fromNamespaceAndPath("metallurgy", "bronze")));
            h.assertTrue(c.hub().tank(0).amountOf(bronze) == 576, "576 mB of bronze in the Orange tank; pool " + c.foundry().pool()
                    + " at " + Math.round(c.foundry().temperature()) + " K, tank " + c.hub().fluidAmount(0));
            h.assertTrue(c.hub().itemCount(0) == 0, "everything melted");
        });
    }

    /** Cooling Tower: two fins turn 2,000 mB of steam in the Green tank into exactly 2,000 mB of water in the Orange tank. */
    public static void coolingTowerCondensesSteam(GameTestHelper h) {
        build(h, 5);
        h.setBlock(O.offset(2, 2, 2), FwContent.FIN.get());
        h.setBlock(O.offset(2, 1, 2), FwContent.FIN.get());
        var steam = FieldframeForgeApi.variantOf(net.minecraft.core.registries.BuiltInRegistries.FLUID.getValue(Identifier.fromNamespaceAndPath("fieldframe", "steam")));
        var water = FieldframeForgeApi.variantOf(net.minecraft.world.level.material.Fluids.WATER);
        h.runAfterDelay(5, () -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.formed() && c.coolingFins() == 2, "a cooling tower with two fins: " + c.lastCheck());
            h.assertTrue(c.hub().tank(1).fill(steam, 2_000, false) == 2_000, "steam in the Green tank");
        });
        h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.hub().tank(1).amountOf(steam) == 0, "steam left: " + c.hub().tank(1).amountOf(steam));
            h.assertTrue(c.hub().tank(0).amountOf(water) == 2_000, "water back in the Orange tank: " + c.hub().tank(0).amountOf(water));
        });
    }

    /**
     * Arc Furnace: one electrode and a Frame Cell; with 1,000,000 RF in the buffer one arc turns two iron ingots and a
     * coal into two steel ingots (an arc alloy) and smelts four raw iron, all into Green storage, for one arc's RF.
     */
    public static void arcFurnaceSmeltsAndAlloys(GameTestHelper h) {
        build(h, 5);
        h.setBlock(O.offset(2, 2, 2), FwContent.ELECTRODE.get());
        h.setBlock(O.offset(1, 1, 1), FwContent.CELL.get());
        Identifier steelId = Identifier.fromNamespaceAndPath("metallurgy", "steel_ingot");
        ItemVariant steel = FieldframeForgeApi.variantOf(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(steelId)));
        ItemVariant ingot = FieldframeForgeApi.variantOf(new ItemStack(Items.IRON_INGOT));
        h.runAfterDelay(5, () -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.formed() && c.arcElectrodes() == 1, "an arc furnace with one electrode: " + c.lastCheck());
            h.assertTrue(ArcAlloys.all().stream().anyMatch(a -> a.result().id().equals(FfId.of("metallurgy", "steel_ingot"))), "the steel arc alloy loaded");
            c.hub().energy().receive(1_000_000, false);
            c.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(Items.RAW_IRON)), 4, false);
            c.hub().items(0).insert(ingot, 2, false);
            c.hub().items(0).insert(FieldframeForgeApi.variantOf(new ItemStack(Items.COAL)), 1, false);
        });
        h.runAfterDelay(10, () -> h.succeedWhen(() -> {
            FrameCoreEntity c = core(h);
            h.assertTrue(c.hub().items(1).countOf(steel) == 2, "two steel ingots in Green storage, not " + c.hub().items(1).countOf(steel));
            h.assertTrue(c.hub().items(1).countOf(ingot) == 4, "four smelted iron ingots in Green storage, not " + c.hub().items(1).countOf(ingot));
            h.assertTrue(c.hub().itemCount(0) == 0, "Orange storage empty, not " + c.hub().itemCount(0));
            h.assertTrue(c.hub().rfStored() == 1_000_000 - ArcFurnace.arcRf(), "one arc's RF taken: " + c.hub().rfStored());
            h.assertTrue(c.arcFurnace().arcs() == 1, "one arc, not " + c.arcFurnace().arcs());
        }));
    }

    /** Deuterium's bucket pours a source and scoops it back up, and the poured source spreads like water. */
    public static void deuteriumBucketPlacesAndFlows(GameTestHelper h) {
        List<String> bad = new java.util.ArrayList<>();
        pourAndScoop(h, new BlockPos(4, 1, 5), "deuterium", FwFluids.DEUTERIUM_BUCKET.get(),
                FwFluids.DEUTERIUM.get(), 0, bad);
        h.assertTrue(bad.isEmpty(), "deuterium bucket: " + bad);
        trough(h, 1);
        BlockPos s = new BlockPos(2, 2, 1);
        h.setBlock(s, FwFluids.DEUTERIUM.get().defaultFluidState().createLegacyBlock());
        h.succeedWhen(() -> h.assertTrue(h.getBlockState(s.east()).getFluidState().getType().isSame(FwFluids.DEUTERIUM.get()),
                "deuterium spreads"));
    }

    /** Uses the held stack like a right click and returns what ends up in the hand. */
    private static ItemStack use(ServerLevel level, Player p, ItemStack stack) {
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        InteractionResult r = stack.use(level, p, InteractionHand.MAIN_HAND);
        if (r instanceof InteractionResult.Success s && s.heldItemTransformedTo() != null) {
            return s.heldItemTransformedTo();
        }
        return p.getItemInHand(InteractionHand.MAIN_HAND);
    }

    /** A player standing on {@code floor} looking straight down at it. */
    private static FakePlayer lookingDown(GameTestHelper h, BlockPos floor) {
        FakePlayer fp = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[ff-fluid-bucket]"));
        BlockPos abs = h.absolutePos(floor.above());
        fp.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        fp.setYRot(0f);
        fp.setXRot(90f);
        return fp;
    }

    /** Pours {@code bucket} onto {@code floor}, checks the source, light and empty bucket, then scoops it back up. */
    private static void pourAndScoop(GameTestHelper h, BlockPos floor, String name, Item bucket, Fluid source, int light, List<String> bad) {
        BlockPos at = floor.above();
        h.setBlock(floor, Blocks.STONE);
        h.setBlock(at, Blocks.AIR);
        FakePlayer fp = lookingDown(h, floor);
        ItemStack after = use(h.getLevel(), fp, new ItemStack(bucket));
        FluidState fs = h.getBlockState(at).getFluidState();
        if (!fs.isSource() || !fs.getType().isSame(source)) {
            bad.add(name + ": bucket placed " + h.getBlockState(at));
            return;
        }
        if (!after.is(Items.BUCKET)) {
            bad.add(name + ": bucket left " + after);
        }
        if (h.getBlockState(at).getLightEmission() != light) {
            bad.add(name + ": light " + h.getBlockState(at).getLightEmission() + " != " + light);
        }
        ItemStack filled = use(h.getLevel(), fp, new ItemStack(Items.BUCKET));
        if (!filled.is(bucket)) {
            bad.add(name + ": empty bucket picked up " + filled);
        }
        if (!h.getBlockState(at).getFluidState().isEmpty()) {
            bad.add(name + ": fluid still there after pickup");
        }
    }

    /** A one-wide stone trough along x at row {@code z}, floor at y=1. */
    private static void trough(GameTestHelper h, int z) {
        for (int x = 0; x <= 6; x++) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, 2, z - 1), Blocks.STONE);
            h.setBlock(new BlockPos(x, 3, z - 1), Blocks.STONE);
            h.setBlock(new BlockPos(x, 2, z + 1), Blocks.STONE);
            h.setBlock(new BlockPos(x, 3, z + 1), Blocks.STONE);
        }
        h.setBlock(new BlockPos(0, 2, z), Blocks.STONE);
        h.setBlock(new BlockPos(6, 2, z), Blocks.STONE);
    }

    /** Every recipe this addon ships loads and every tag it names has something in it, so nothing is uncraftable. */
    public static void recipesResolve(GameTestHelper h) {
        java.util.List<String> bad = RecipeAudit.problems(h.getLevel().getServer(), Frameworks.MOD_ID);
        com.mojang.logging.LogUtils.getLogger().info("FIELDFRAME_RECIPES {} checked={} problems={}{}", Frameworks.MOD_ID,
                RecipeAudit.count(h.getLevel().getServer(), Frameworks.MOD_ID), bad.size(), bad.isEmpty() ? "" : "\n  " + String.join("\n  ", bad));
        h.assertTrue(bad.isEmpty(), bad.size() + " recipe problems, first: " + (bad.isEmpty() ? "" : bad.get(0)));
        h.succeed();
    }

    /** Every loot table of ours drops its block when broken by hand and nothing in a blast far too big to survive. */
    private static void blockDropsCanBeBlownUp(GameTestHelper h) {
        int seen = 0;
        for (net.minecraft.world.level.block.Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var key = block.getLootTable();
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Frameworks.MOD_ID) || key.isEmpty()) {
                continue;
            }
            var table = h.getLevel().getServer().reloadableRegistries().getLootTable(key.get());
            if (table == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                continue;
            }
            seen++;
            h.assertTrue(!roll(h, block, table, 0).isEmpty(), key.get().identifier() + " drops nothing when broken");
            h.assertTrue(roll(h, block, table, 1.0e9f).isEmpty(), key.get().identifier() + " still drops after a huge explosion");
        }
        h.assertTrue(seen == 12, "12 block loot tables loaded, found " + seen);
        h.succeed();
    }

    private static List<ItemStack> roll(GameTestHelper h, net.minecraft.world.level.block.Block block,
            net.minecraft.world.level.storage.loot.LootTable table, float explosionRadius) {
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(h.getLevel())
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO)))
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL, ItemStack.EMPTY)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_STATE, block.defaultBlockState());
        if (explosionRadius > 0) {
            params.withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.EXPLOSION_RADIUS, explosionRadius);
        }
        return table.getRandomItems(params.create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.BLOCK));
    }
}
