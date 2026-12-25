package dev.fieldframe.transit;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * In-world tests of the tubes, through Fieldframe's public API, Transit's {@link Tubes} and vanilla interaction only.
 * The line: a chassis at {@link #C} with a Tube Drive facing entrance {@link #A} (opening up), a curve down from its
 * back to node {@link #N} (along x, two levels lower), a curve from the node's far end up into the back of exit
 * {@link #B} (opening up).
 */
public final class TrGameTests {
    private TrGameTests() {
    }

    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Transit.MOD_ID);

    private static final BlockPos C = new BlockPos(1, 3, 2);
    private static final BlockPos A = new BlockPos(2, 3, 2);
    private static final BlockPos N = new BlockPos(6, 1, 2);
    private static final BlockPos B = new BlockPos(10, 3, 2);

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Transit.MOD_ID, path);
    }

    static void register(IEventBus bus) {
        String[][] tests = {
                {"pig_rides_the_curves", "200"},
                {"player_right_clicks_in", "200"},
                {"no_drive_no_trip", "100"},
                {"redstone_locks_the_entrance", "100"},
                {"dead_end_is_refused", "100"},
                {"items_are_never_carried", "100"},
                {"broken_curve_ends_the_trip", "200"},
                {"tubes_lay_curves_and_carry_on", "40"},
                {"bad_curves_are_refused", "40"},
                {"touching_ends_join_in_line", "40"},
                {"tuned_cooldown_reaches_the_rider", "200"},
                {"tier_kit_strengthens_the_drive", "100"},
                {"blocked_exit_holds_the_rider", "300"},
                {"unloaded_rider_gets_out_at_the_exit", "100"},
                {"unloaded_rider_without_exit_steps_free", "100"},
                {"junction_goes_straight_on", "200"},
                {"split_without_straight_is_refused", "100"},
                {"panel_button_sends_rider_to_branch", "200"},
                {"panel_signal_picks_stop", "100"},
                {"panel_signal_beyond_list_is_refused", "100"},
                {"picked_stop_gone_is_refused", "100"},
                {"panel_dust_leaves_the_mouth_open", "100"},
                {"claimed_block_stops_curve", "40"},
                {"block_drops_can_be_blown_up", "40"},
        };
        FUNCTIONS.register(tests[0][0], () -> TrGameTests::pigRides);
        FUNCTIONS.register(tests[1][0], () -> TrGameTests::playerRightClicks);
        FUNCTIONS.register(tests[2][0], () -> TrGameTests::noDrive);
        FUNCTIONS.register(tests[3][0], () -> TrGameTests::redstoneLocks);
        FUNCTIONS.register(tests[4][0], () -> TrGameTests::deadEnd);
        FUNCTIONS.register(tests[5][0], () -> TrGameTests::itemsStay);
        FUNCTIONS.register(tests[6][0], () -> TrGameTests::brokenCurve);
        FUNCTIONS.register(tests[7][0], () -> TrGameTests::layWithItem);
        FUNCTIONS.register(tests[8][0], () -> TrGameTests::badCurves);
        FUNCTIONS.register(tests[9][0], () -> TrGameTests::touchingJoin);
        FUNCTIONS.register(tests[10][0], () -> TrGameTests::tunedCooldown);
        FUNCTIONS.register(tests[11][0], () -> TrGameTests::tierKitStrengthensDrive);
        FUNCTIONS.register(tests[12][0], () -> TrGameTests::blockedExitHolds);
        FUNCTIONS.register(tests[13][0], () -> TrGameTests::unloadedRiderGetsOut);
        FUNCTIONS.register(tests[14][0], () -> TrGameTests::unloadedRiderWithoutExit);
        FUNCTIONS.register(tests[15][0], () -> TrGameTests::junctionStraightOn);
        FUNCTIONS.register(tests[16][0], () -> TrGameTests::splitRefused);
        FUNCTIONS.register(tests[17][0], () -> TrGameTests::panelButton);
        FUNCTIONS.register(tests[18][0], () -> TrGameTests::panelSignal);
        FUNCTIONS.register(tests[19][0], () -> TrGameTests::panelSignalNone);
        FUNCTIONS.register(tests[20][0], () -> TrGameTests::pickedStopGone);
        FUNCTIONS.register(tests[21][0], () -> TrGameTests::panelDustLeavesMouthOpen);
        FUNCTIONS.register(tests[22][0], () -> TrGameTests::claimedBlockStopsCurve);
        FUNCTIONS.register(tests[23][0], () -> TrGameTests::blockDropsCanBeBlownUp);
        FUNCTIONS.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
            for (String[] t : tests) {
                event.registerTest(id(t[0]), new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id(t[0])),
                        // Open sky: a barrier roof right above the 5-tall arena leaves no headroom for a player at the exit.
                        new TestData<>(env, net.minecraft.world.level.Level.OVERWORLD, id("tube_line"), Integer.parseInt(t[1]), 0, true, net.minecraft.world.level.block.Rotation.NONE, false, 1, 1, true, 0)));
            }
        });
    }

    private static BlockState node(Direction.Axis axis) {
        return TrContent.TUBE.get().defaultBlockState().setValue(TubeBlock.AXIS, axis);
    }

    private static BlockState mouth(Direction facing) {
        return TrContent.MOUTH.get().defaultBlockState().setValue(TubeMouthBlock.FACING, facing);
    }

    private static TubeEnd end(GameTestHelper h, BlockPos rel, Direction d) {
        return new TubeEnd(h.absolutePos(rel), d);
    }

    /** Lays a curve the way the item would: it must pass the item's checks. */
    private static void curve(GameTestHelper h, TubeEnd a, TubeEnd b) {
        TubePlan plan = TubePlan.check(h.getLevel(), a, b, false);
        h.assertTrue(plan.ok(), "the test curve can be laid, is " + plan.problem());
        h.assertTrue(Tubes.lay(h.getLevel(), a, b, 0), "the curve is laid");
    }

    /** The line, with or without the curve up to its exit mouth. */
    private static void line(GameTestHelper h, boolean exit) {
        h.setBlock(A, mouth(Direction.UP));
        h.setBlock(N, node(Direction.Axis.X));
        curve(h, end(h, A, Direction.DOWN), end(h, N, Direction.WEST));
        if (exit) {
            h.setBlock(B, mouth(Direction.UP));
            curve(h, end(h, N, Direction.EAST), end(h, B, Direction.DOWN));
        }
    }

    /** A chassis with a Tube Drive facing the entrance and a Power Terminal fed with RF. */
    private static void drive(GameTestHelper h, Player p) {
        h.setBlock(C, BuiltInRegistries.BLOCK.getValue(Identifier.parse("fieldframe:chassis")));
        install(h, p, C, Direction.EAST, TubeDrive.ID.toString());
        install(h, p, C, Direction.WEST, "fieldframe:power_terminal");
        h.runAfterDelay(2, () -> {
            var energy = h.getLevel().getCapability(Capabilities.Energy.BLOCK, h.absolutePos(C), Direction.WEST);
            h.assertTrue(energy != null, "the power terminal takes RF");
            try (Transaction tx = Transaction.openRoot()) {
                energy.insert(100_000, tx);
                tx.commit();
            }
        });
    }

    private static void install(GameTestHelper h, Player p, BlockPos at, Direction side, String module) {
        ItemStack stack = new ItemStack(FieldframeForgeApi.moduleItem(FfId.parse(module)));
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos abs = h.absolutePos(at);
        Vec3 hit = Vec3.atCenterOf(abs).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
        h.getLevel().getBlockState(abs).useItemOn(stack, h.getLevel(), p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, abs, false));
    }

    private static TubeDrive driveAt(GameTestHelper h) {
        return TubeMouthBlock.drive(h.getLevel(), h.absolutePos(A));
    }

    private static Vec3 abs(GameTestHelper h, double x, double y, double z) {
        return h.absoluteVec(new Vec3(x, y, z));
    }

    private static boolean near(Entity e, Vec3 p, double r) {
        return Math.abs(e.getX() - p.x) < r && Math.abs(e.getZ() - p.z) < r && Math.abs(e.getY() - p.y) < 1.0;
    }

    /** A pig standing on the entrance rides to the exit; the drive pays for one trip. */
    public static void pigRides(GameTestHelper h) {
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5)));
        h.succeedWhen(() -> {
            h.assertTrue(pig[0] != null, "pig spawned");
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip over");
            h.assertTrue(near(pig[0], abs(h, 10.5, 4, 2.5), 0.7), "pig at the exit, is at " + pig[0].position());
            TubeDrive d = driveAt(h);
            h.assertTrue(d != null && d.trips() == 1, "one trip paid");
        });
    }

    /** A pig put inside the node as a chunk unload leaves a rider mid-trip. */
    private static Entity savedMidTrip(GameTestHelper h) {
        Entity pig = EntityTypes.PIG.create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 in = abs(h, 6.5, 1.0, 2.5);
        pig.snapTo(in.x, in.y, in.z, 0, 0);
        TubeTravel.markMidTrip(pig, h.absolutePos(B), Direction.UP);
        h.getLevel().addFreshEntity(pig);
        h.assertTrue(!TubeTravel.fitsWhereItIs(pig), "the pig starts stuck inside the tube");
        return pig;
    }

    /** A rider saved inside a tube when its chunk unloaded mid-trip is let out at the exit when it loads again. */
    public static void unloadedRiderGetsOut(GameTestHelper h) {
        line(h, true);
        Entity pig = savedMidTrip(h);
        h.succeedWhen(() -> {
            h.assertTrue(!TubeTravel.midTripInData(pig), "the trip is cleared from the pig's data");
            h.assertTrue(near(pig, abs(h, 10.5, 4, 2.5), 0.7), "pig at the exit, is at " + pig.position());
            h.assertTrue(TubeTravel.fitsWhereItIs(pig), "pig is not inside a block");
        });
    }

    /** The same with the exit mouth gone: the pig steps out to a free spot nearby instead of staying in the tube. */
    public static void unloadedRiderWithoutExit(GameTestHelper h) {
        line(h, false);
        Entity pig = savedMidTrip(h);
        Vec3 was = abs(h, 6.5, 1.0, 2.5);
        h.succeedWhen(() -> {
            h.assertTrue(!TubeTravel.midTripInData(pig), "the trip is cleared from the pig's data");
            h.assertTrue(TubeTravel.fitsWhereItIs(pig), "pig is out of the tube, is at " + pig.position());
            h.assertTrue(pig.position().distanceTo(was) < 4.5, "pig stays close by, is at " + pig.position());
        });
    }

    /**
     * The exit is walled up during the trip: the pig waits inside the exit mouth unhurt instead of landing in stone,
     * and comes out once the wall is gone.
     */
    public static void blockedExitHolds(GameTestHelper h) {
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] pig = new Entity[1];
        int[] state = new int[2];
        h.runAfterDelay(20, () -> pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5)));
        h.onEachTick(() -> {
            if (pig[0] == null) {
                return;
            }
            if (state[0] == 0 && TubeTravel.travelling(pig[0])) {
                for (int up = 1; up <= 3; up++) {
                    h.setBlock(B.above(up), Blocks.STONE.defaultBlockState());
                }
                state[0] = 1;
            } else if (state[0] == 1 && ++state[1] > 80) {
                h.assertTrue(TubeTravel.travelling(pig[0]), "pig waits in the tube while the exit is walled up");
                h.assertTrue(pig[0].getY() < h.absolutePos(B).getY() + 1, "pig is not put in the wall, is at " + pig[0].position());
                for (int up = 1; up <= 3; up++) {
                    h.setBlock(B.above(up), Blocks.AIR.defaultBlockState());
                }
                state[0] = 2;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(state[0] == 2, "exit walled up and cleared again");
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip over");
            h.assertTrue(near(pig[0], abs(h, 10.5, 4, 2.5), 0.7), "pig at the exit, is at " + pig[0].position());
            h.assertTrue(((net.minecraft.world.entity.LivingEntity) pig[0]).getHealth() >= ((net.minecraft.world.entity.LivingEntity) pig[0]).getMaxHealth(), "pig unhurt");
        });
    }

    /** Replaces every tuning override with the given ones, keeping disabled modules; fails the test on errors. */
    private static void tuning(GameTestHelper h, List<FieldframeRegistry.Override> overrides) {
        List<String> errors = FieldframeRegistry.applyData(overrides, FieldframeRegistry.dataState().disabled());
        h.assertTrue(errors.isEmpty(), "tuning applies: " + errors);
    }

    private static List<FieldframeRegistry.Override> overrides(FieldframeRegistry.DataState s) {
        List<FieldframeRegistry.Override> out = new ArrayList<>();
        s.tunables().forEach((module, values) -> values.forEach((k, v) -> out.add(new FieldframeRegistry.Override(module, k, v, "restore"))));
        return out;
    }

    /** A Hardened kit on the chassis gives its Tube Drive one tier of extra charge and reach. */
    public static void tierKitStrengthensDrive(GameTestHelper h) {
        line(h, true);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        h.runAfterDelay(4, () -> {
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("fieldframe:hardened_upgrade_kit")));
            h.assertTrue(!stack.isEmpty(), "the Hardened kit is registered");
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockPos abs = h.absolutePos(C);
            h.getLevel().getBlockState(abs).useItemOn(stack, h.getLevel(), p, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false));
        });
        h.succeedWhen(() -> {
            TubeDrive d = driveAt(h);
            h.assertTrue(d != null, "the drive ticks");
            h.assertTrue(d.maxLength() == 288, "one tier adds 128 blocks of reach, has " + d.maxLength());
            h.assertTrue(d.capacity() == 40_000, "one tier adds 20,000 RF of charge, has " + d.capacity());
        });
    }

    /** A datapack-style tuning override of the drive's cooldown reaches the rider, and the old tuning comes back. */
    public static void tunedCooldown(GameTestHelper h) {
        List<FieldframeRegistry.Override> before = overrides(FieldframeRegistry.dataState());
        List<FieldframeRegistry.Override> tuned = new ArrayList<>(before);
        tuned.add(new FieldframeRegistry.Override(TubeDrive.ID, "cooldown", 300, "test"));
        tuning(h, tuned);
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5)));
        h.succeedWhen(() -> {
            h.assertTrue(pig[0] != null, "pig spawned");
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip over");
            h.assertTrue(near(pig[0], abs(h, 10.5, 4, 2.5), 0.7), "pig at the exit, is at " + pig[0].position());
            TubeDrive d = driveAt(h);
            h.assertTrue(d != null && d.cooldown() == 300, "drive reads the tuned cooldown, is " + (d == null ? "none" : d.cooldown()));
            long left = TubeTravel.cooldownUntil(pig[0]) - h.getLevel().getGameTime();
            h.assertTrue(left > TubeTravel.COOLDOWN && left <= 300, "pig waits the tuned cooldown, has " + left + " ticks left");
            tuning(h, before);
        });
    }

    /** A player right-clicking the entrance travels to the exit. */
    public static void playerRightClicks(GameTestHelper h) {
        line(h, true);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        h.runAfterDelay(20, () -> {
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            Vec3 at = abs(h, 2.5, 4, 2.5);
            p.snapTo(at.x, at.y, at.z, 0, 90);
            BlockPos a = h.absolutePos(A);
            h.getLevel().getBlockState(a).useWithoutItem(h.getLevel(), p, new BlockHitResult(Vec3.atCenterOf(a).add(0, 0.5, 0), Direction.UP, a, false));
            h.assertTrue(TubeTravel.travelling(p), "the player went in");
        });
        h.runAfterDelay(22, () -> h.succeedWhen(() -> {
            h.assertTrue(!TubeTravel.travelling(p), "trip over");
            h.assertTrue(near(p, abs(h, 10.5, 4, 2.5), 0.7), "player at the exit, is at " + p.position());
        }));
    }

    /** Nothing at the entrance ever goes in; pigs here are frozen in place so they stay on the mouth. */
    private static void staysPut(GameTestHelper h, Entity[] e, String why) {
        boolean[] went = new boolean[1];
        h.onEachTick(() -> went[0] |= e[0] != null && TubeTravel.travelling(e[0]));
        h.runAfterDelay(80, () -> {
            h.assertTrue(e[0] != null && !went[0], "never travelled (" + why + ")");
            h.assertTrue(near(e[0], abs(h, 2.5, 4, 2.5), 0.8), "still at the entrance (" + why + "), is at " + e[0].position());
            TubeDrive d = driveAt(h);
            h.assertTrue(d == null || d.trips() == 0, "nothing paid (" + why + ")");
            h.succeed();
        });
    }

    private static Entity still(GameTestHelper h) {
        var pig = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5));
        pig.setNoAi(true);
        return pig;
    }

    public static void noDrive(GameTestHelper h) {
        line(h, true);
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = still(h));
        staysPut(h, pig, "no drive");
    }

    public static void redstoneLocks(GameTestHelper h) {
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        h.setBlock(new BlockPos(2, 3, 3), Blocks.REDSTONE_BLOCK);
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = still(h));
        staysPut(h, pig, "locked");
    }

    public static void deadEnd(GameTestHelper h) {
        line(h, false);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = still(h));
        staysPut(h, pig, "dead end");
    }

    public static void itemsStay(GameTestHelper h) {
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] item = new Entity[1];
        h.runAfterDelay(20, () -> {
            ItemEntity it = new ItemEntity(h.getLevel(), 0, 0, 0, new ItemStack(Items.DIAMOND));
            Vec3 at = abs(h, 2.5, 4, 2.5);
            it.setPos(at);
            it.setDeltaMovement(Vec3.ZERO);
            h.getLevel().addFreshEntity(it);
            item[0] = it;
        });
        staysPut(h, item, "an item");
    }

    /** Breaking a curve ahead of a traveller ends the trip before it, and the whole curve goes. */
    public static void brokenCurve(GameTestHelper h) {
        line(h, true);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        TubeEnd from = end(h, N, Direction.EAST);
        TubeEnd to = end(h, B, Direction.DOWN);
        List<BlockPos> cells = List.copyOf(Tubes.bodies(Tubes.curve(from, to), from.pos(), to.pos()).keySet());
        BlockPos gap = cells.get(cells.size() / 2);
        Entity[] pig = new Entity[1];
        boolean[] broken = new boolean[1];
        h.runAfterDelay(20, () -> pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5)));
        h.onEachTick(() -> {
            if (!broken[0] && pig[0] != null && TubeTravel.travelling(pig[0])) {
                h.getLevel().setBlock(gap, Blocks.AIR.defaultBlockState(), 3);
                broken[0] = true;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(broken[0], "curve broken during the trip");
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip ended");
            h.assertTrue(pig[0].getX() < gap.getX() + 1, "stopped before the gap, is at " + pig[0].position());
            for (BlockPos c : cells) {
                h.assertTrue(!(h.getLevel().getBlockState(c).getBlock() instanceof TubeBodyBlock), "the whole curve is gone, " + c + " is left");
            }
            h.assertTrue(Tubes.part(h.getLevel(), from.pos()).free(Direction.EAST), "the node's end is free again");
            h.assertTrue(Tubes.part(h.getLevel(), to.pos()).free(Direction.DOWN), "the exit's end is free again");
        });
    }

    /**
     * With tubes in hand: click a node's end, click a block four blocks on; a new node goes there with a straight curve
     * into it, costing four tubes plus the node, and laying carries on from its far end. Breaking the first node
     * drops the four back.
     */
    public static void layWithItem(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos first = new BlockPos(3, 1, 2);
        BlockPos ground = new BlockPos(8, 0, 2);
        BlockPos second = ground.above();
        h.setBlock(first, node(Direction.Axis.X));
        h.setBlock(ground, Blocks.STONE);
        ItemStack stack = new ItemStack(TrContent.TUBE_ITEM.get(), 64);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        click(h, p, first, Direction.EAST);
        h.assertTrue(end(h, first, Direction.EAST).equals(TubeItem.from(stack)), "the clicked end is picked, is " + TubeItem.from(stack));
        click(h, p, ground, Direction.UP);
        BlockState s = h.getBlockState(second);
        h.assertTrue(s.getBlock() instanceof TubeBlock && s.getValue(TubeBlock.AXIS) == Direction.Axis.X, "a new node along x, is " + s);
        TubePartEntity.Link l = Tubes.part(h.getLevel(), h.absolutePos(first)).link(Direction.EAST);
        h.assertTrue(l != null && l.other().equals(end(h, second, Direction.WEST)) && l.owner() && l.paid() == 4,
                "joined, owning a paid curve, is " + l);
        h.assertTrue(stack.getCount() == 64 - 5, "four tubes and a node used, " + stack.getCount() + " left");
        h.assertTrue(end(h, second, Direction.EAST).equals(TubeItem.from(stack)), "laying carries on from the new node, is " + TubeItem.from(stack));
        for (int x = 4; x <= 7; x++) {
            h.assertTrue(h.getBlockState(new BlockPos(x, 1, 2)).getBlock() instanceof TubeBodyBlock, "a body at x=" + x);
        }
        p.setShiftKeyDown(true);
        stack.use(h.getLevel(), p, InteractionHand.MAIN_HAND);
        h.assertTrue(TubeItem.from(stack) == null, "sneak-use stops laying");
        p.setShiftKeyDown(false);
        BlockPos mouthAt = new BlockPos(3, 1, 4);
        h.setBlock(mouthAt, mouth(Direction.WEST));
        click(h, p, mouthAt, Direction.EAST);
        h.assertTrue(end(h, mouthAt, Direction.EAST).equals(TubeItem.from(stack)), "clicking a mouth with tubes picks its free end, is " + TubeItem.from(stack));
        p.setShiftKeyDown(true);
        stack.use(h.getLevel(), p, InteractionHand.MAIN_HAND);
        h.assertTrue(TubeItem.from(stack) == null, "sneak-use stops laying from the mouth");
        p.setShiftKeyDown(false);
        h.setBlock(first, Blocks.AIR);
        h.runAfterDelay(2, () -> {
            int dropped = 0;
            for (ItemEntity it : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(first)).inflate(2))) {
                if (it.getItem().is(TrContent.TUBE_ITEM.get())) {
                    dropped += it.getItem().getCount();
                }
            }
            h.assertTrue(dropped == 4, "the curve's four tubes come back, got " + dropped);
            h.assertTrue(!(h.getBlockState(new BlockPos(5, 1, 2)).getBlock() instanceof TubeBodyBlock), "its bodies are gone");
            h.assertTrue(Tubes.part(h.getLevel(), h.absolutePos(second)).free(Direction.WEST), "the far node is free again");
            h.succeed();
        });
    }

    /** A curve through one block someone else has claimed is not laid at all: no tubes placed, joined or used. */
    public static void claimedBlockStopsCurve(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos first = new BlockPos(3, 1, 2);
        BlockPos ground = new BlockPos(8, 0, 2);
        h.setBlock(first, node(Direction.Axis.X));
        h.setBlock(ground, Blocks.STONE);
        ItemStack stack = new ItemStack(TrContent.TUBE_ITEM.get(), 64);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        click(h, p, first, Direction.EAST);
        BlockPos claimed = h.absolutePos(new BlockPos(5, 1, 2));
        Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> claim = e -> {
            if (e.getPos().equals(claimed)) {
                e.setCanceled(true);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, claim);
        try {
            click(h, p, ground, Direction.UP);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(claim);
        }
        for (int x = 4; x <= 8; x++) {
            h.assertTrue(h.getBlockState(new BlockPos(x, 1, 2)).isAir(), "nothing placed at x=" + x);
        }
        h.assertTrue(Tubes.part(h.getLevel(), h.absolutePos(first)).joinedEnds().isEmpty(), "the first node is still free");
        h.assertTrue(stack.getCount() == 64, "no tubes used, " + stack.getCount() + " left");
        click(h, p, ground, Direction.UP);
        h.assertTrue(h.getBlockState(new BlockPos(5, 1, 2)).getBlock() instanceof TubeBodyBlock, "laid once the claim is gone");
        h.succeed();
    }

    /** Too sharp (a U-turn in one block), too long, through a block, or back into the same node: refused. */
    public static void badCurves(GameTestHelper h) {
        h.setBlock(new BlockPos(3, 1, 2), node(Direction.Axis.X));
        h.setBlock(new BlockPos(3, 1, 3), node(Direction.Axis.X));
        h.setBlock(new BlockPos(9, 1, 2), node(Direction.Axis.X));
        h.setBlock(new BlockPos(6, 1, 2), Blocks.STONE);
        TubeEnd a = end(h, new BlockPos(3, 1, 2), Direction.EAST);
        String sharp = TubePlan.check(h.getLevel(), a, end(h, new BlockPos(3, 1, 3), Direction.EAST), false).problem();
        h.assertTrue("too_sharp".equals(sharp), "a U-turn in one block is too sharp, is " + sharp);
        String far = TubePlan.check(h.getLevel(), a, end(h, new BlockPos(60, 1, 2), Direction.WEST), true).problem();
        h.assertTrue("too_long".equals(far), "57 blocks is too long, is " + far);
        String through = TubePlan.check(h.getLevel(), a, end(h, new BlockPos(9, 1, 2), Direction.WEST), false).problem();
        h.assertTrue("blocked".equals(through), "stone in the way, is " + through);
        String back = TubePlan.check(h.getLevel(), a, end(h, new BlockPos(9, 1, 2), Direction.EAST), false).problem();
        h.assertTrue("too_sharp".equals(back), "into an end that faces away, is " + back);
        Player p = h.makeMockPlayer(GameType.CREATIVE);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TrContent.TUBE_ITEM.get()));
        click(h, p, new BlockPos(3, 1, 2), Direction.EAST);
        click(h, p, new BlockPos(3, 1, 2), Direction.WEST);
        h.assertTrue(Tubes.part(h.getLevel(), a.pos()).joinedEnds().isEmpty(), "a node never joins itself");
        h.succeed();
    }

    /** Placed by hand (sneaking, so the click places instead of starting a curve), a node joins an end it touches in line. */
    public static void touchingJoin(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.CREATIVE);
        h.setBlock(new BlockPos(3, 0, 2), Blocks.STONE);
        p.setShiftKeyDown(true);
        place(h, p, new BlockPos(3, 0, 2), Direction.UP);
        place(h, p, new BlockPos(3, 1, 2), Direction.UP);
        place(h, p, new BlockPos(3, 1, 2), Direction.WEST);
        h.runAfterDelay(2, () -> {
            TubePartEntity lower = Tubes.part(h.getLevel(), h.absolutePos(new BlockPos(3, 1, 2)));
            TubePartEntity upper = Tubes.part(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2)));
            TubePartEntity side = Tubes.part(h.getLevel(), h.absolutePos(new BlockPos(2, 1, 2)));
            h.assertTrue(lower != null && upper != null && side != null, "three nodes placed");
            TubePartEntity.Link l = lower.link(Direction.UP);
            h.assertTrue(l != null && l.other().equals(end(h, new BlockPos(3, 2, 2), Direction.DOWN)), "the node on top joins in line, is " + l);
            h.assertTrue(side.joinedEnds().isEmpty(), "the node beside it (across its axis) stays apart, is " + side.joinedEnds());
            h.succeed();
        });
    }

    // ---------------------------------------------------------------- junctions and the Stop Panel

    /** A side branch: a curve from the node's south side up into exit {@link #D}. */
    private static final BlockPos D = new BlockPos(6, 3, 4);

    private static void branch(GameTestHelper h) {
        h.setBlock(D, mouth(Direction.UP));
        curve(h, end(h, N, Direction.SOUTH), end(h, D, Direction.DOWN));
    }

    /** A Stop Panel on the chassis's north face (the drive is on its east face). */
    private static void panel(GameTestHelper h, Player p) {
        install(h, p, C, Direction.NORTH, StopPanel.ID.toString());
    }

    private static StopPanel panelAt(GameTestHelper h) {
        return StopPanel.at(TubeMouthBlock.at(h.getLevel(), h.absolutePos(C)), h.getLevel().getGameTime());
    }

    /** Index in the panel's list of the stop at {@code rel}, or -1. */
    private static int stopIndex(GameTestHelper h, StopPanel panel, BlockPos rel) {
        BlockPos a = h.absolutePos(rel);
        List<StopPanel.Stop> list = panel.stops();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).x() == a.getX() && list.get(i).y() == a.getY() && list.get(i).z() == a.getZ()) {
                return i;
            }
        }
        return -1;
    }

    private static String enterStill(GameTestHelper h) {
        Entity pig = still(h);
        return TubeMouthBlock.enter(h.getLevel(), h.absolutePos(A), h.getLevel().getBlockState(h.absolutePos(A)), pig);
    }

    /** With no panel, a rider keeps to the node's axis at a junction and comes out at B, not the branch. */
    public static void junctionStraightOn(GameTestHelper h) {
        line(h, true);
        branch(h);
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5)));
        h.succeedWhen(() -> {
            h.assertTrue(pig[0] != null, "pig spawned");
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip over");
            h.assertTrue(near(pig[0], abs(h, 10.5, 4, 2.5), 0.7), "pig at exit B, is at " + pig[0].position());
        });
    }

    /**
     * A junction with nothing joined straight ahead and no panel refuses riders. (A node with only two joined ends is
     * a bend, which riders always pass, so this one has branches on both sides.)
     */
    public static void splitRefused(GameTestHelper h) {
        line(h, false);
        branch(h);
        h.setBlock(new BlockPos(6, 3, 0), mouth(Direction.UP));
        curve(h, end(h, N, Direction.NORTH), end(h, new BlockPos(6, 3, 0), Direction.DOWN));
        drive(h, h.makeMockPlayer(GameType.SURVIVAL));
        h.runAfterDelay(20, () -> {
            String r = enterStill(h);
            h.assertTrue("route.no_stop".equals(r), "refused with no_stop, was " + r);
            h.succeed();
        });
    }

    /** A sign names the branch stop and colours it; pressing its button sends the next rider there. */
    public static void panelButton(GameTestHelper h) {
        line(h, true);
        branch(h);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        panel(h, p);
        h.setBlock(new BlockPos(5, 2, 4), Blocks.STONE);
        h.setBlock(new BlockPos(5, 3, 4), Blocks.OAK_SIGN);
        var sign = (net.minecraft.world.level.block.entity.SignBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(5, 3, 4)));
        sign.setText(sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).asMutable()
                .setLine(0, net.minecraft.network.chat.Component.literal("Depot"))
                .setLine(1, net.minecraft.network.chat.Component.literal("#FF8800")).asImmutable(),
                net.minecraft.world.level.block.entity.SignTextSlot.FRONT);
        Entity[] pig = new Entity[1];
        h.runAfterDelay(20, () -> {
            StopPanel panel = panelAt(h);
            h.assertTrue(panel != null, "the panel is in charge");
            h.assertTrue(panel.stops().size() == 2, "two stops listed, was " + panel.stops());
            int i = stopIndex(h, panel, D);
            h.assertTrue(i >= 0 && i < StopPanel.PAGE, "the branch is on the first page");
            StopPanel.Stop s = panel.stops().get(i);
            h.assertTrue("Depot".equals(s.name()) && s.color() == 0xFF8800, "the sign names and colours the stop, was " + s);
            panel.onButton(StopPanel.SLOTS[i], false);
            int lamp = panel.buttonLamps()[StopPanel.SLOTS[i]];
            h.assertTrue(dev.fieldframe.api.module.ButtonGrid.isColored(lamp) && dev.fieldframe.api.module.ButtonGrid.lampState(lamp) == 1,
                    "the picked stop's lamp is lit in its colour");
            pig[0] = h.spawn(EntityTypes.PIG, new Vec3(2.5, 4, 2.5));
        });
        h.runAfterDelay(22, () -> h.succeedWhen(() -> {
            h.assertTrue(!TubeTravel.travelling(pig[0]), "trip over");
            h.assertTrue(near(pig[0], abs(h, 6.5, 4, 4.5), 0.7), "pig at the branch exit, is at " + pig[0].position());
        }));
    }

    /**
     * A comparator gives the panel a signal of 2: the second stop wins over the hand pick of the first.
     */
    public static void panelSignal(GameTestHelper h) {
        line(h, true);
        branch(h);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        panel(h, p);
        h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
        h.setBlock(new BlockPos(1, 3, 0), Blocks.BARREL);
        h.setBlock(new BlockPos(1, 3, 1), Blocks.COMPARATOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.ComparatorBlock.FACING, Direction.NORTH));
        var barrel = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(1, 3, 0)));
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        barrel.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        barrel.setChanged();
        h.runAfterDelay(20, () -> {
            StopPanel panel = panelAt(h);
            h.assertTrue(panel != null && panel.stops().size() == 2, "the panel lists two stops");
            h.assertTrue(panel.signal() == 2, "the panel reads a signal of 2, was " + panel.signal());
            panel.onButton(StopPanel.SLOTS[0], false);
            StopPanel.Stop want = panel.stops().get(1);
            StopPanel.Choice c = panel.choose(TubeMouthBlock.at(h.getLevel(), h.absolutePos(A)));
            h.assertTrue(c.target() != null && c.target().x() == want.x() && c.target().z() == want.z(),
                    "the signal picks the second stop, was " + c);
            h.assertTrue(panel.buttonLamps()[StopPanel.SLOTS[1]] == 2 || dev.fieldframe.api.module.ButtonGrid.isColored(panel.buttonLamps()[StopPanel.SLOTS[1]]),
                    "the signal's stop lamp is amber");
            h.succeed();
        });
    }

    /** A signal above the number of stops refuses riders instead of guessing. */
    public static void panelSignalNone(GameTestHelper h) {
        line(h, true);
        branch(h);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        panel(h, p);
        h.setBlock(new BlockPos(1, 3, 1), Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(20, () -> {
            String r = enterStill(h);
            h.assertTrue("route.signal_none|15".equals(r), "refused with signal_none, was " + r);
            h.succeed();
        });
    }

    /**
     * Dust driving the panel picks stop 2 and leaves the entrance open: a comparator reading a barrel feeds dust that
     * runs past the mouth and ends on the panel's face, powering the chassis beside the mouth. A lever beside the mouth
     * still locks it.
     */
    public static void panelDustLeavesMouthOpen(GameTestHelper h) {
        line(h, true);
        branch(h);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        panel(h, p);
        for (int x = 1; x <= 3; x++) {
            h.setBlock(new BlockPos(x, 2, 1), Blocks.STONE);
        }
        h.setBlock(new BlockPos(4, 3, 1), Blocks.BARREL);
        h.setBlock(new BlockPos(3, 3, 1), Blocks.COMPARATOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.ComparatorBlock.FACING, Direction.EAST));
        var barrel = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 3, 1)));
        for (int i = 0; i < 4; i++) {
            barrel.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        barrel.setChanged();
        h.runAfterDelay(4, () -> {
            dust(h, p, new BlockPos(1, 3, 1));
            dust(h, p, new BlockPos(2, 3, 1));
        });
        h.runAfterDelay(20, () -> {
            StopPanel panel = panelAt(h);
            h.assertTrue(panel != null && panel.stops().size() == 2, "the panel lists two stops");
            h.assertTrue(panel.signal() == 2, "the dust gives the panel a signal of 2, was " + panel.signal());
            h.assertTrue(h.getLevel().hasNeighborSignal(h.absolutePos(A)), "the dust also powers the mouth's side");
            StopPanel.Stop want = panel.stops().get(1);
            StopPanel.Choice c = panel.choose(TubeMouthBlock.at(h.getLevel(), h.absolutePos(A)));
            h.assertTrue(c.target() != null && c.target().x() == want.x() && c.target().z() == want.z(),
                    "the signal picks the second stop, was " + c);
            String r = enterStill(h);
            h.assertTrue(r == null, "the entrance stays open, was " + r);
            h.setBlock(new BlockPos(2, 2, 3), Blocks.STONE);
            h.setBlock(new BlockPos(2, 3, 3), Blocks.LEVER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                    .setValue(net.minecraft.world.level.block.LeverBlock.POWERED, true));
        });
        h.runAfterDelay(24, () -> {
            String r = enterStill(h);
            h.assertTrue("locked".equals(r), "a lever beside the mouth locks it, was " + r);
            h.succeed();
        });
    }

    /** Places redstone dust at {@code rel} the way a player would, so it joins what is around it. */
    private static void dust(GameTestHelper h, Player p, BlockPos rel) {
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE));
        BlockPos below = h.absolutePos(rel.below());
        BlockHitResult bhr = new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false);
        p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, bhr));
    }

    /** A picked stop that is taken away refuses riders, naming it, instead of sending them elsewhere. */
    public static void pickedStopGone(GameTestHelper h) {
        line(h, true);
        branch(h);
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        drive(h, p);
        panel(h, p);
        h.runAfterDelay(20, () -> {
            StopPanel panel = panelAt(h);
            h.assertTrue(panel != null, "the panel is in charge");
            int i = stopIndex(h, panel, D);
            h.assertTrue(i >= 0, "the branch is listed");
            panel.onButton(StopPanel.SLOTS[i], false);
            h.setBlock(D, Blocks.AIR);
        });
        h.runAfterDelay(24, () -> {
            String r = enterStill(h);
            h.assertTrue(r != null && r.startsWith("route.stop_gone|"), "refused with stop_gone, was " + r);
            h.succeed();
        });
    }

    /** Right-clicks a block face with the held stack the way the game does: the block is asked first. */
    private static void click(GameTestHelper h, Player p, BlockPos rel, Direction face) {
        BlockPos abs = h.absolutePos(rel);
        Vec3 hit = Vec3.atCenterOf(abs).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        BlockHitResult bhr = new BlockHitResult(hit, face, abs, false);
        BlockState s = h.getLevel().getBlockState(abs);
        InteractionResult r = s.useItemOn(p.getMainHandItem(), h.getLevel(), p, InteractionHand.MAIN_HAND, bhr);
        if (r instanceof InteractionResult.TryEmptyHandInteraction) {
            r = s.useWithoutItem(h.getLevel(), p, bhr);
        }
        if (r.consumesAction()) {
            return;
        }
        p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, bhr));
    }

    private static void place(GameTestHelper h, Player p, BlockPos against, Direction face) {
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TrContent.TUBE_ITEM.get()));
        click(h, p, against, face);
    }

    /** Every loot table of ours drops its block when broken by hand and nothing in a blast far too big to survive. */
    private static void blockDropsCanBeBlownUp(GameTestHelper h) {
        int seen = 0;
        for (net.minecraft.world.level.block.Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var key = block.getLootTable();
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Transit.MOD_ID) || key.isEmpty()) {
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
        h.assertTrue(seen == 2, "2 block loot tables loaded, found " + seen);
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
