package dev.fieldframe.neoforge.test;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.face.Orientation;
import dev.fieldframe.api.world.WorldActions;
import dev.fieldframe.core.chassis.ChassisCore;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.core.storage.ItemLane;
import dev.fieldframe.neoforge.FfConfig;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.chassis.ForgeWorldActions;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Machines that act on creatures, dropped items and experience respect land claims as their owner. The claim is a
 * stand-in that cancels the block place and break events for everyone but one player, as claim mods do.
 */
@GameTestHolder(dev.fieldframe.neoforge.Fieldframe.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwnerClaimGameTests {
    private static final BlockPos MACHINE = new BlockPos(3, 2, 3);
    private static final BlockPos FRONT = MACHINE.north();
    /** Claimed position (absolute) to the one player who may act there. */
    private static final Map<BlockPos, UUID> CLAIMS = new ConcurrentHashMap<>();

    static {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            UUID holder = CLAIMS.get(e.getPos());
            if (holder != null && (e.getEntity() == null || !holder.equals(e.getEntity().getUUID()))) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            UUID holder = CLAIMS.get(e.getPos());
            if (holder != null && !holder.equals(e.getPlayer().getUUID())) {
                e.setCanceled(true);
            }
        });
    }

    private OwnerClaimGameTests() {
    }

    /** What a machine is given to act on: a cow, three apples and an experience orb, all in front of it. */
    private record Scene(LivingEntity cow, ItemEntity apples, ExperienceOrb orb) {
        static Scene make(GameTestHelper h) {
            return make(h, FRONT);
        }

        static Scene make(GameTestHelper h, BlockPos where) {
            LivingEntity cow = h.spawn(EntityType.COW, where);
            cow.setDeltaMovement(Vec3.ZERO);
            Vec3 at = Vec3.atCenterOf(h.absolutePos(where));
            ItemEntity apples = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.APPLE, 3));
            ExperienceOrb orb = new ExperienceOrb(h.getLevel(), at.x, at.y, at.z, 5);
            h.getLevel().addFreshEntity(apples);
            h.getLevel().addFreshEntity(orb);
            return new Scene(cow, apples, orb);
        }

        void clear() {
            cow.discard();
            apples.discard();
            orb.discard();
        }
    }

    /** Runs all five actions as {@code owner} and checks that every one worked, or that every one left things alone. */
    private static void check(GameTestHelper h, String owner, boolean works, String who) {
        Scene s = Scene.make(h);
        try {
            WorldActions a = new ForgeWorldActions(h.getLevel(), h.absolutePos(MACHINE), Orientation.DEFAULT, owner, "Somebody");
            WorldActions.WalkingAnimal walking = a.animalOnTreadmill(LocalFace.FRONT);
            h.assertTrue((walking != null) == works, who + ": treadmill animal " + walking);
            h.assertTrue(a.refusedByClaim() == !works, who + ": treadmill says refused " + a.refusedByClaim());

            s.cow().setDeltaMovement(Vec3.ZERO);
            int moved = a.moveEntities(LocalFace.FRONT, 1, 0.5, false, false, 8);
            h.assertTrue(moved == (works ? 1 : 0), who + ": moved " + moved);
            h.assertTrue((s.cow().getDeltaMovement().lengthSqr() > 0) == works, who + ": cow motion " + s.cow().getDeltaMovement());

            float before = s.cow().getHealth();
            WorldActions.AttackResult hit = a.attackMobs(LocalFace.FRONT, 1, null, false, 4);
            h.assertTrue(hit.outcome() == (works ? WorldActions.Outcome.OK : WorldActions.Outcome.PROTECTED), who + ": attack " + hit);
            h.assertTrue((s.cow().getHealth() < before) == works, who + ": cow health " + before + " then " + s.cow().getHealth());

            ItemLane lane = new ItemLane("test", 4);
            int items = a.collectItems(LocalFace.FRONT, 1, lane, 64);
            h.assertTrue(items == (works ? 3 : 0) && lane.totalCount() == items, who + ": items " + items + ", stored " + lane.totalCount());
            h.assertTrue(s.apples().isAlive() == !works, who + ": apples left " + s.apples().isAlive());
            h.assertTrue(works || s.apples().getItem().getCount() == 3, who + ": apples " + s.apples().getItem());

            int points = a.collectExperience(LocalFace.FRONT, 1, 100);
            h.assertTrue(points == (works ? 5 : 0), who + ": experience " + points);
            h.assertTrue(s.orb().isAlive() == !works, who + ": orb left " + s.orb().isAlive());
        } finally {
            s.clear();
        }
    }

    /** A machine whose owner may not build in a claim leaves everything there alone. */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void strangersMachineLeavesClaimAlone(GameTestHelper h) {
        BlockPos claimed = h.absolutePos(FRONT);
        CLAIMS.put(claimed, UUID.randomUUID());
        try {
            check(h, UUID.randomUUID().toString(), false, "stranger");
        } finally {
            CLAIMS.remove(claimed);
        }
        h.succeed();
    }

    /** The claim holder's machine keeps working while its owner is not on the server. */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void offlineOwnersMachineWorksInOwnClaim(GameTestHelper h) {
        BlockPos claimed = h.absolutePos(FRONT);
        UUID owner = UUID.randomUUID();
        h.assertTrue(h.getLevel().getServer().getPlayerList().getPlayer(owner) == null, "the owner is offline");
        CLAIMS.put(claimed, owner);
        try {
            check(h, owner.toString(), true, "offline owner");
        } finally {
            CLAIMS.remove(claimed);
        }
        h.succeed();
    }

    /** Machines with no owner on record, or an unreadable one, work on free land. */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void unownedMachineWorksOnFreeLand(GameTestHelper h) {
        check(h, "", true, "no owner");
        check(h, null, true, "null owner");
        check(h, "not a player id", true, "unreadable owner");
        h.succeed();
    }

    /** A machine with no owner on record is a stranger inside a claim, and nothing breaks. */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void unownedMachineLeavesClaimAlone(GameTestHelper h) {
        BlockPos claimed = h.absolutePos(FRONT);
        CLAIMS.put(claimed, UUID.randomUUID());
        try {
            check(h, "", false, "no owner in a claim");
        } finally {
            CLAIMS.remove(claimed);
        }
        h.succeed();
    }

    /** With the config switch off, claims are not asked. */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void claimSwitchOff(GameTestHelper h) {
        h.assertTrue(FfConfig.checkClaims(), "on by default");
        BlockPos claimed = h.absolutePos(FRONT);
        CLAIMS.put(claimed, UUID.randomUUID());
        FfConfig.setCheckClaims(false);
        try {
            check(h, UUID.randomUUID().toString(), true, "stranger with the switch off");
        } finally {
            FfConfig.setCheckClaims(true);
            CLAIMS.remove(claimed);
        }
        h.succeed();
    }

    /** A whole Drop Collector: it says PROTECTED while the ground in front is claimed, and collects once it is not. */
    @GameTest(template = "empty7", timeoutTicks = 200)
    public static void collectorSaysProtectedInClaim(GameTestHelper h) {
        BlockPos claimed = h.absolutePos(FRONT);
        CLAIMS.put(claimed, UUID.randomUUID());
        h.setBlock(FRONT.below(), net.minecraft.world.level.block.Blocks.STONE);
        h.setBlock(MACHINE, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(MACHINE);
        be.core().energy().receive(16_000, false);
        be.core().setOwner(UUID.randomUUID().toString(), "Stranger");
        ChassisCore.Result r = be.core().install(LocalFace.FRONT, FieldframeRegistry.module(BuiltinModules.DROP_COLLECTOR),
                FieldframeRegistry.module(BuiltinModules.DROP_COLLECTOR).defaultConfig().putInt("range", 1));
        h.assertTrue(r.ok(), "install " + r);
        Vec3 at = Vec3.atBottomCenterOf(claimed);
        ItemEntity apples = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.APPLE, 3), 0, 0, 0);
        h.getLevel().addFreshEntity(apples);
        h.runAtTickTime(60, () -> {
            var s = be.core().statuses().get(LocalFace.FRONT);
            CLAIMS.remove(claimed);
            h.assertTrue(apples.isAlive() && apples.getItem().getCount() == 3, "apples stay in the claim");
            h.assertTrue(s != null && s.code().equals("PROTECTED"), "status " + (s == null ? "-" : s.code()));
            h.succeedWhen(() -> h.assertTrue(!apples.isAlive(), "collected once the claim is gone"));
        });
    }

    /**
     * Machines that sweep an area ask about each creature, item and orb where it stands: what is on free land is taken,
     * what is one block over in a neighbour's claim stays, also when the weapon strikes everything around its target.
     */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void neighboursClaimIsLeftAlone(GameTestHelper h) {
        BlockPos next = FRONT.east();
        BlockPos claimed = h.absolutePos(next);
        Scene free = Scene.make(h);
        Scene theirs = Scene.make(h, next);
        boolean[] ally = new boolean[1];
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.AttackEntityEvent> area = e -> {
            if (e.getTarget() == free.cow()) {
                ally[0] = e.getEntity().isAlliedTo(theirs.cow());
                theirs.cow().hurt(h.getLevel().damageSources().playerAttack(e.getEntity()), 4);
            }
        };
        CLAIMS.put(claimed, UUID.randomUUID());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class, area);
        try {
            WorldActions a = new ForgeWorldActions(h.getLevel(), h.absolutePos(MACHINE), Orientation.DEFAULT, UUID.randomUUID().toString(), "Somebody");
            free.cow().setDeltaMovement(Vec3.ZERO);
            theirs.cow().setDeltaMovement(Vec3.ZERO);
            int moved = a.moveEntities(LocalFace.FRONT, 2, 0.5, true, false, 8);
            h.assertTrue(moved == 1 && theirs.cow().getDeltaMovement().equals(Vec3.ZERO), "moved " + moved + ", neighbour's cow " + theirs.cow().getDeltaMovement());

            float freeBefore = free.cow().getHealth();
            float theirsBefore = theirs.cow().getHealth();
            WorldActions.AttackResult hit = a.attackMobs(LocalFace.FRONT, 2, null, false, 8);
            h.assertTrue(hit.outcome() == WorldActions.Outcome.OK && hit.hits() == 1 && free.cow().getHealth() < freeBefore, "attack " + hit);
            h.assertTrue(theirs.cow().getHealth() == theirsBefore, "neighbour's cow was hurt");
            h.assertTrue(ally[0], "a sweeping weapon would reach the neighbour's cow");

            ItemLane lane = new ItemLane("test", 4);
            int items = a.collectItems(LocalFace.FRONT, 2, lane, 64);
            h.assertTrue(items == 3 && lane.totalCount() == 3 && !free.apples().isAlive(), "items " + items);
            h.assertTrue(theirs.apples().isAlive() && theirs.apples().getItem().getCount() == 3, "neighbour's apples were taken");
            int points = a.collectExperience(LocalFace.FRONT, 2, 100);
            h.assertTrue(points == 5 && !free.orb().isAlive() && theirs.orb().isAlive(), "experience " + points);

            // The same weapon does reach the second cow once nobody claims the ground under it.
            CLAIMS.remove(claimed);
            WorldActions other = new ForgeWorldActions(h.getLevel(), h.absolutePos(MACHINE), Orientation.DEFAULT, UUID.randomUUID().toString(), "Somebody");
            other.attackMobs(LocalFace.FRONT, 2, null, false, 1);
            other.attackMobs(LocalFace.FRONT, 2, null, false, 8);
            h.assertTrue(!ally[0] && theirs.cow().getHealth() < theirsBefore, "the cow on free land was spared");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(area);
            CLAIMS.remove(claimed);
            free.clear();
            theirs.clear();
        }
        h.succeed();
    }

    private static void click(net.minecraft.world.entity.player.Player p, BlockPos pos) {
        net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(p, net.minecraft.world.InteractionHand.MAIN_HAND, pos,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    /**
     * A machine with no owner is a stranger inside a claim, whoever clicks it, and stays open to everyone. Placing it
     * again makes the placer its owner, and it then works in that player's claim.
     */
    @GameTest(template = "empty7", timeoutTicks = 40)
    public static void ownerlessMachineStaysOpen(GameTestHelper h) {
        BlockPos pos = h.absolutePos(MACHINE);
        BlockPos front = h.absolutePos(FRONT);
        h.setBlock(MACHINE, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(MACHINE);
        var a = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var b = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        Scene scene = Scene.make(h);
        CLAIMS.put(pos, a.getUUID());
        CLAIMS.put(front, a.getUUID());
        try {
            ItemLane lane = new ItemLane("test", 4);
            click(b, pos);
            click(a, pos);
            h.assertTrue(be.core().ownerId().isEmpty(), "a click made an owner");
            h.assertTrue(be.world().actions().collectItems(LocalFace.FRONT, 1, lane, 64) == 0, "a click let the machine work in a claim");
            h.setBlock(MACHINE, net.minecraft.world.level.block.Blocks.AIR);
            var state = FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH);
            h.setBlock(MACHINE, state);
            state.getBlock().setPlacedBy(h.getLevel(), pos, h.getBlockState(MACHINE), a, new ItemStack(state.getBlock()));
            ChassisBlockEntity placed = (ChassisBlockEntity) h.getBlockEntity(MACHINE);
            h.assertTrue(placed.core().ownerId().equals(a.getUUID().toString()), "placing it again recorded " + placed.core().ownerId());
            h.assertTrue(placed.world().actions().collectItems(LocalFace.FRONT, 1, lane, 64) == 3, "the placed machine does not work in its owner's claim");
        } finally {
            CLAIMS.remove(pos);
            CLAIMS.remove(front);
            scene.clear();
        }
        ChassisBlockEntity open = (ChassisBlockEntity) h.getBlockEntity(MACHINE);
        open.core().setOwner("", "");
        h.assertTrue(dev.fieldframe.neoforge.chassis.ChassisAccess.mayEdit(b, open.core()), "another player may no longer edit");
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        h.assertTrue(h.getBlockState(MACHINE).useWithoutItem(h.getLevel(), b, hit).consumesAction(), "another player cannot open the machine");
        b.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(FfContent.moduleItem(BuiltinModules.BLOCK_BREAKER)));
        h.getBlockState(MACHINE).useItemOn(b.getMainHandItem(), h.getLevel(), b, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        h.assertTrue(open.core().module(LocalFace.FRONT) != null, "another player cannot install a module");
        h.succeed();
    }

    /**
     * A machine with no owner on free land, facing a claim, never works there as the claim's own player, even after
     * that player clicked it.
     */
    @GameTest(template = "empty7", timeoutTicks = 100)
    public static void ownerlessMachineBesideClaim(GameTestHelper h) {
        BlockPos pos = h.absolutePos(MACHINE);
        BlockPos front = h.absolutePos(FRONT);
        h.setBlock(MACHINE, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(MACHINE);
        be.core().energy().receive(16_000, false);
        h.setBlock(FRONT, net.minecraft.world.level.block.Blocks.DIRT);
        var a = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        CLAIMS.put(front, a.getUUID());
        click(a, pos);
        ChassisCore.Result r = be.core().install(LocalFace.FRONT, FieldframeRegistry.module(BuiltinModules.BLOCK_BREAKER), null);
        h.runAtTickTime(40, () -> {
            try {
                h.assertTrue(r.ok(), "install " + r);
                h.assertTrue(be.core().ownerId().isEmpty(), "a click made an owner");
                h.assertBlockPresent(net.minecraft.world.level.block.Blocks.DIRT, FRONT);
                var st = be.core().statuses().get(LocalFace.FRONT);
                h.assertTrue(st != null && st.code().equals("PROTECTED"), "status " + st);
                // The same machine owned by the claim's player does break it, so the block was in reach.
                be.core().setOwner(a.getUUID().toString(), "Somebody");
                WorldActions.BreakResult asHolder = be.world().actions().breakBlock(dev.fieldframe.api.world.WorkTarget.adjacent(LocalFace.FRONT), null, false);
                h.assertTrue(asHolder.outcome() == WorldActions.Outcome.OK, "as the claim's player: " + asHolder);
            } finally {
                CLAIMS.remove(front);
            }
            h.succeed();
        });
    }
}
