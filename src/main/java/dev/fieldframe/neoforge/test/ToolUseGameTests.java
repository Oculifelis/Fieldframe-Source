package dev.fieldframe.neoforge.test;

import com.mojang.authlib.GameProfile;
import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.core.endertech.EnderTechRules;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.neoforge.adapter.Dirs;
import dev.fieldframe.neoforge.adapter.McItemVariant;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.feature.FeatureContent;
import dev.fieldframe.neoforge.feature.ItemEnergy;
import dev.fieldframe.neoforge.feature.endertech.ExchangerService;
import dev.fieldframe.neoforge.item.BlueprintItem;
import dev.fieldframe.neoforge.item.ProgramCardItem;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Hand tools used the way a player uses them. Clicks go through the player's game mode, which decides whether the block
 * or the item gets the click; a test that calls the block directly never sees sneaking skip the block.
 */
@GameTestHolder(dev.fieldframe.neoforge.Fieldframe.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ToolUseGameTests {
    private static final String T = "empty7";
    private static final BlockPos C = new BlockPos(3, 2, 3);

    private ToolUseGameTests() {
    }

    private static ChassisBlockEntity chassisAt(GameTestHelper h, BlockPos at) {
        h.setBlock(at, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        return (ChassisBlockEntity) h.getBlockEntity(at);
    }

    private static void install(ChassisBlockEntity be, LocalFace face, FfId id, FfData config) {
        var r = be.core().install(face, FieldframeRegistry.module(id), config);
        if (!r.ok()) {
            throw new IllegalStateException("install failed: " + r);
        }
    }

    private static FakePlayer player(GameTestHelper h, boolean sneaking) {
        FakePlayer p = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[ff-tools]"));
        BlockPos a = h.absolutePos(C.south(2));
        p.setPos(a.getX() + 0.5, a.getY(), a.getZ() + 0.5);
        p.setShiftKeyDown(sneaking);
        return p;
    }

    private static void click(GameTestHelper h, FakePlayer p, BlockPos rel, Direction side, ItemStack held) {
        BlockPos abs = h.absolutePos(rel);
        p.setItemInHand(InteractionHand.MAIN_HAND, held);
        p.gameMode.useItemOn(p, h.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs).relative(side, 0.5), side, abs, false));
    }

    /** Sneak-use of the Configurator takes a module out and hands it over. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void sneakConfiguratorRemovesModule(GameTestHelper h) {
        ChassisBlockEntity be = chassisAt(h, C);
        install(be, LocalFace.TOP, BuiltinModules.HEATER, null);
        FakePlayer p = player(h, true);
        click(h, p, C, Direction.UP, new ItemStack(FfContent.CONFIGURATOR.get()));
        h.assertTrue(be.core().module(LocalFace.TOP) == null, "the module came out");
        h.assertTrue(p.getInventory().countItem(FfContent.moduleItem(BuiltinModules.HEATER)) == 1, "the player has it");
        h.succeed();
    }

    /** A Frame Bolt joins two chassis; sneak-use on the added one takes it off again and gives the bolt back. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void sneakFrameBoltUnbolts(GameTestHelper h) {
        ChassisBlockEntity a = chassisAt(h, C);
        ChassisBlockEntity b = chassisAt(h, C.above());
        ItemStack bolts = new ItemStack(FfContent.FRAME_BOLT.get(), 2);
        FakePlayer p = player(h, false);
        click(h, p, C, Direction.UP, bolts);
        h.assertTrue(a.core().group() != null && a.core().group() == b.core().group(), "bolted");
        h.assertTrue(p.getInventory().countItem(FfContent.FRAME_BOLT.get()) == 1, "one bolt used");
        p.setShiftKeyDown(true);
        click(h, p, C.above(), Direction.UP, p.getMainHandItem());
        h.assertTrue(a.core().group() == null && b.core().group() == null, "apart again");
        h.assertTrue(p.getInventory().countItem(FfContent.FRAME_BOLT.get()) == 2, "the bolt came back");
        h.succeed();
    }

    /** Breaking a bolted part drops the bolt that held it. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void brokenPartDropsItsBolt(GameTestHelper h) {
        ChassisBlockEntity a = chassisAt(h, C);
        chassisAt(h, C.east());
        click(h, player(h, false), C, Direction.EAST, new ItemStack(FfContent.FRAME_BOLT.get()));
        h.assertTrue(a.core().group() != null, "bolted");
        h.destroyBlock(C.east());
        h.assertTrue(a.core().group() == null && a.core().boltInfo().isEmpty(), "the lead forgot the part");
        h.assertItemEntityPresent(FfContent.FRAME_BOLT.get(), C.east(), 3.0);
        h.succeed();
    }

    /** Sneak-use of a Program Card on a Controller Plate copies its program. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void sneakProgramCardCopies(GameTestHelper h) {
        ChassisBlockEntity be = chassisAt(h, C);
        String program = "when always then set ch 3 = 7";
        install(be, LocalFace.TOP, BuiltinModules.CONTROLLER,
                FieldframeRegistry.module(BuiltinModules.CONTROLLER).defaultConfig().putString("program", program));
        ItemStack card = new ItemStack(FfContent.PROGRAM_CARD.get());
        click(h, player(h, true), C, Direction.UP, card);
        h.assertTrue(program.equals(ProgramCardItem.program(card)), "the card holds the program, has " + ProgramCardItem.program(card));
        h.succeed();
    }

    /** A sheet with a design copies its settings onto a machine that is already there. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void blueprintCopiesSettings(GameTestHelper h) {
        ChassisBlockEntity from = chassisAt(h, C);
        BlockPos there = C.above(2);
        ChassisBlockEntity to = chassisAt(h, there);
        install(from, LocalFace.TOP, BuiltinModules.ITEM_PORT,
                FieldframeRegistry.module(BuiltinModules.ITEM_PORT).defaultConfig().putLong("batch", 5));
        install(to, LocalFace.TOP, BuiltinModules.ITEM_PORT, null);
        ItemStack sheet = new ItemStack(FfContent.BLUEPRINT.get());
        FakePlayer p = player(h, true);
        click(h, p, C, Direction.UP, sheet);
        h.assertTrue(BlueprintItem.read(sheet) != null, "sneak-use captured the machine");
        p.setShiftKeyDown(false);
        click(h, p, there, Direction.UP, sheet);
        long batch = to.core().module(LocalFace.TOP).config().getLong("batch", -1);
        h.assertTrue(batch == 5, "the setting came across, have " + batch);
        h.succeed();
    }

    /** A design built facing another way turns the block as well as the machine inside it. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void blueprintTurnsTheBlock(GameTestHelper h) {
        ChassisBlockEntity from = chassisAt(h, C);
        ItemStack sheet = new ItemStack(FfContent.BLUEPRINT.get());
        FakePlayer p = player(h, true);
        click(h, p, C, Direction.UP, sheet);
        h.setBlock(C, Blocks.AIR);
        BlockPos floor = C.below();
        h.setBlock(floor, Blocks.STONE);
        p.getInventory().add(new ItemStack(FfContent.CHASSIS_ITEM.get()));
        p.setShiftKeyDown(false);
        p.setYRot(-90); // east
        click(h, p, floor, Direction.UP, sheet);
        ChassisBlockEntity built = (ChassisBlockEntity) h.getBlockEntity(C);
        Direction front = Dirs.toMc(built.core().orientation().front());
        h.assertTrue(front == Direction.EAST, "the machine faces east, has " + front);
        h.assertTrue(h.getBlockState(C).getValue(ChassisBlock.FACING) == front, "and so does the block");
        h.succeed();
    }

    /** One slab item pays for one slab, and a full cauldron or a planted pot can't be picked as the block to place. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void exchangerPlacesOnlyWhatItTook(GameTestHelper h) {
        BlockPos at = new BlockPos(3, 1, 3);
        h.setBlock(at, Blocks.DIRT);
        FakePlayer p = player(h, false);
        ItemStack tool = new ItemStack(FeatureContent.EXCHANGERS.get(EnderTechRules.Tier.REDSTONE).get());
        ItemEnergy.set(tool, 1_000_000);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool);
        p.getInventory().add(new ItemStack(Items.STONE_SLAB, 1));
        for (var filled : new net.minecraft.world.level.block.Block[]{Blocks.LAVA_CAULDRON, Blocks.POTTED_POPPY}) {
            h.assertTrue(!ExchangerService.selectable(h.getLevel(), h.absolutePos(at), filled.defaultBlockState(), EnderTechRules.Tier.REDSTONE),
                    filled + " can't be picked");
        }
        ExchangerService.queue(p, InteractionHand.MAIN_HAND, h.absolutePos(at), WorldDir.UP, Blocks.DIRT.defaultBlockState(),
                Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE), 1);
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.STONE_SLAB, at);
            h.assertTrue(h.getBlockState(at).getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE, "a single slab");
            h.assertTrue(p.getInventory().countItem(Items.STONE_SLAB) == 0, "for one slab item");
        });
    }

    /** Sea pickles are wet by default, but swapping one in brings no water along. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void exchangerPlacesSeaPicklesDry(GameTestHelper h) {
        BlockPos at = new BlockPos(3, 2, 3);
        h.setBlock(at.below(), Blocks.STONE);
        h.setBlock(at, Blocks.DIRT);
        FakePlayer p = player(h, false);
        ItemStack tool = new ItemStack(FeatureContent.EXCHANGERS.get(EnderTechRules.Tier.REDSTONE).get());
        ItemEnergy.set(tool, 1_000_000);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool);
        p.getInventory().add(new ItemStack(Items.SEA_PICKLE, 1));
        ExchangerService.queue(p, InteractionHand.MAIN_HAND, h.absolutePos(at), WorldDir.UP, Blocks.DIRT.defaultBlockState(),
                Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false), 1);
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.SEA_PICKLE, at);
            h.assertTrue(!h.getBlockState(at).getValue(BlockStateProperties.WATERLOGGED), "dry");
        });
    }

    /** The game calls every camel tamed; only one with a saddle is treated as somebody's. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void onlySaddledCamelsArePets(GameTestHelper h) {
        var camel = h.spawn(net.minecraft.world.entity.EntityType.CAMEL, C);
        h.assertTrue(!dev.fieldframe.neoforge.chassis.ForgeWorldActions.isPet(camel), "a wild camel is not a pet");
        camel.equipSaddle(new ItemStack(Items.SADDLE), null);
        h.assertTrue(dev.fieldframe.neoforge.chassis.ForgeWorldActions.isPet(camel), "a saddled camel is");
        camel.discard();
        h.succeed();
    }

    /** The Interaction Head with an empty hand keeps the plant it takes out of a flower pot. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void emptyHandHeadKeepsThePlant(GameTestHelper h) {
        h.setBlock(C.north(), Blocks.POTTED_POPPY);
        ChassisBlockEntity be = chassisAt(h, C);
        be.core().energy().receive(16_000, false);
        install(be, LocalFace.FRONT, BuiltinModules.INTERACTION_HEAD,
                FieldframeRegistry.module(BuiltinModules.INTERACTION_HEAD).defaultConfig().putString("mode", "empty_hand"));
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.FLOWER_POT, C.north());
            long n = be.core().lane(1).countOf(McItemVariant.of(new ItemStack(Items.POPPY)));
            h.assertTrue(n == 1, "the poppy is in Green storage, have " + n + "; " + be.core().statuses());
        });
    }
}
