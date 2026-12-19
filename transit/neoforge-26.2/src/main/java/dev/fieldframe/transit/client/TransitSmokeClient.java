package dev.fieldframe.transit.client;

import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.face.Orientation;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import dev.fieldframe.transit.TrContent;
import dev.fieldframe.transit.Transit;
import dev.fieldframe.transit.TubeBlock;
import dev.fieldframe.transit.TubeDrive;
import dev.fieldframe.transit.TubeEnd;
import dev.fieldframe.transit.TubeItem;
import dev.fieldframe.transit.TubeMouthBlock;
import dev.fieldframe.transit.TubePlan;
import dev.fieldframe.transit.TubeTravel;
import dev.fieldframe.transit.Tubes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.List;
import java.util.Set;

/**
 * Dev-only look at the curves in a real client ({@code ./gradlew runClient -Psmoke}): a fresh flat creative world, a
 * line of curves between two mouths and two nodes, screenshots from two sides and of the laying preview
 * ({@code run/screenshots/transit-*.png}); then a powered Tube Drive, a ride from the first mouth to the last with two
 * shots on the way, and a check that the player came out at the far mouth; then quits. Logs {@code TRANSIT_SMOKE}.
 * It also shows two Indicator Panels lit at levels 15 and 11 ({@code fieldframe-indicator-gauges.png}), since a client
 * with Fieldframe is running anyway.
 */
public final class TransitSmokeClient {
    private TransitSmokeClient() {
    }

    private static boolean creating;
    private static boolean done;
    private static int ticks;
    private static int waiting;
    private static BlockPos origin;
    private static BlockPos drivePos;
    private static volatile boolean ridePassed;

    static void init() {
        if (!Boolean.getBoolean("transit.smoke")) {
            return;
        }
        NeoForge.EVENT_BUS.addListener(TransitSmokeClient::tick);
    }

    private static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            return;
        }
        if (!creating && mc.player == null && mc.gui.overlay() == null && (mc.gui.screen() instanceof TitleScreen
                || mc.gui.screen() instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            creating = true;
            String name = "transit_smoke_" + System.currentTimeMillis();
            Transit.LOG.info("TRANSIT_SMOKE creating world {}", name);
            mc.createWorldOpenFlows().createFreshLevel(name,
                    new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                            WorldDataConfiguration.DEFAULT),
                    WorldOptions.defaultWithRandomSeed(), registries -> registries.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
            if (++waiting > 6000) {
                result(mc, false, "world did not open within 5 minutes");
            }
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        switch (++ticks) {
            case 40 -> server.execute(() -> build(server));
            case 90 -> hideHud(mc, true);
            case 100 -> server.execute(() -> camera(server, -4, 9, 10, 5, 2, -1));
            case 160 -> shot(mc, "line-overview");
            case 170 -> server.execute(() -> camera(server, 17, 4, 0, 5, 2, -1));
            case 210 -> shot(mc, "line-side");
            case 220 -> server.execute(() -> camera(server, 7.7, 4.9, 5.9, 5.5, 3.5, 3.5));
            case 260 -> shot(mc, "node-close");
            case 270 -> server.execute(() -> camera(server, -2.3, 1.6, -1.3, 0.5, 0.5, 0.5));
            case 310 -> shot(mc, "mouth-front");
            case 320 -> server.execute(() -> camera(server, 2.8, 1.8, 2.4, 0.5, 0.6, 0.5));
            case 360 -> shot(mc, "mouth-back");
            case 370 -> server.execute(() -> camera(server, 10.5, 4.6, 3.6, 7.5, 3.3, 0.8));
            case 410 -> shot(mc, "curve-close");
            case 420 -> server.execute(() -> camera(server, 11.2, 2.6, -10.3, 9.5, 1.5, -7.5));
            case 460 -> shot(mc, "mouth-far");
            case 470 -> server.execute(() -> machines(server));
            case 480 -> server.execute(() -> camera(server, -4.5, 1.2, 4.6, -4.5, 0.5, 2.5));
            case 520 -> shot(mc, "drive-face");
            case 530 -> server.execute(() -> camera(server, -6.6, 1.5, -2.5, -8.5, 1.5, -2.5));
            case 570 -> shot(mc, "items-frames");
            case 580 -> {
                hideHud(mc, false);
                server.execute(() -> preview(server));
            }
            case 640 -> shot(mc, "preview");
            // A long S-curve: 12 blocks on and 5 across from the lone node, seen from beyond its far end.
            case 645 -> server.execute(() -> camera(server, 12.2, 2.4, 12, 9.5, -0.5, 11.5));
            case 690 -> shot(mc, "preview-long-s");
            // Refused: 34 blocks away, longer than max_curve_length.
            case 695 -> server.execute(() -> camera(server, 34.2, 2.4, 7, 31.5, -0.5, 6.5));
            case 740 -> shot(mc, "preview-too-long");
            case 745 -> server.execute(() -> camera(server, -3, 2.2, 1.2, -3, 0.5, -4));
            case 785 -> shot(mc, "indicator-gauges");
            case 790 -> {
                hideHud(mc, true);
                server.execute(() -> ride(server));
            }
            case 794 -> shot(mc, "ride-first");
            case 800 -> shot(mc, "ride-first-2");
            case 1180 -> server.execute(() -> arrived(server));
            // A pig rides the same line, watched from outside.
            case 1185 -> server.execute(() -> camera(server, 3.5, 4.5, 7.5, 2.5, 1.5, 1.5));
            case 1200 -> server.execute(() -> mobRide(server));
            case 1204 -> shot(mc, "ride-mob-1");
            case 1208 -> shot(mc, "ride-mob-2");
            case 1240 -> result(mc, ridePassed, ridePassed ? "scene shown, ride arrived" : "ride did not arrive");
            default -> {
                if (ticks > 470 && ticks < 790) {
                    // A chassis takes at most 512 RF a tick from outside, so feed the drive's chassis every tick.
                    server.execute(() -> feed(server));
                }
            }
        }
    }

    private static BlockState node(Direction.Axis a) {
        return TrContent.TUBE.get().defaultBlockState().setValue(TubeBlock.AXIS, a);
    }

    private static BlockState mouth(Direction f) {
        return TrContent.MOUTH.get().defaultBlockState().setValue(TubeMouthBlock.FACING, f);
    }

    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        origin = p.blockPosition().offset(2, 0, 2);
        BlockPos m1 = origin;
        BlockPos n1 = origin.offset(5, 3, 3);
        BlockPos n2 = origin.offset(9, 3, -2);
        BlockPos m2 = origin.offset(9, 1, -8);
        level.setBlock(m1, mouth(Direction.WEST), Block.UPDATE_ALL);
        level.setBlock(n1, node(Direction.Axis.X), Block.UPDATE_ALL);
        level.setBlock(n2, node(Direction.Axis.Z), Block.UPDATE_ALL);
        level.setBlock(m2, mouth(Direction.NORTH), Block.UPDATE_ALL);
        lay(level, new TubeEnd(m1, Direction.EAST), new TubeEnd(n1, Direction.WEST));
        lay(level, new TubeEnd(n1, Direction.EAST), new TubeEnd(n2, Direction.SOUTH));
        lay(level, new TubeEnd(n2, Direction.NORTH), new TubeEnd(m2, Direction.SOUTH));
        // A lone node to lay from in the preview shot.
        level.setBlock(origin.offset(-3, 0, 6), node(Direction.Axis.X), Block.UPDATE_ALL);
    }

    private static void lay(ServerLevel level, TubeEnd a, TubeEnd b) {
        TubePlan plan = TubePlan.check(level, a, b, false);
        boolean laid = plan.ok() && Tubes.lay(level, a, b, 0);
        Transit.LOG.info("TRANSIT_SMOKE curve {} -> {}: {} (length {}, radius {})", a, b, laid ? "laid" : "REFUSED " + plan.problem(),
                plan.curve() == null ? 0 : String.format("%.2f", plan.curve().length()),
                plan.curve() == null ? 0 : String.format("%.2f", plan.curve().minRadius()));
    }

    /** Puts the player at {@code dx,dy,dz} from the origin, flying, looking at {@code tx,ty,tz} from it. */
    private static void camera(MinecraftServer server, double dx, double dy, double dz, double tx, double ty, double tz) {
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        Vec3 eye = new Vec3(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
        Vec3 at = new Vec3(origin.getX() + tx, origin.getY() + ty, origin.getZ() + tz);
        double x = at.x - eye.x;
        double y = at.y - eye.y;
        double z = at.z - eye.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-x, z));
        float pitch = (float) -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(server.overworld(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch, false);
    }

    /** Tubes in hand, laying from the lone node's east end, aimed at the ground a few blocks on. */
    private static void preview(MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        ItemStack stack = new ItemStack(TrContent.TUBE_ITEM.get(), 64);
        TubeItem.startFrom(stack, new TubeEnd(origin.offset(-3, 0, 6), Direction.EAST));
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        camera(server, 0.5, 2.6, 8, 1.5, -0.5, 5.5);
    }

    /** A Tube Drive under the first mouth, and two chassis whose Indicator Panels show 15 and 11 from redstone. */
    private static void machines(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        Block chassis = BuiltInRegistries.BLOCK.getValue(Identifier.parse("fieldframe:chassis"));
        BlockPos drive = origin.below();
        level.setBlock(drive, chassis.defaultBlockState(), Block.UPDATE_ALL);
        install(level, p, drive, Direction.UP, TubeDrive.ID.toString());
        install(level, p, drive, Direction.SOUTH, "fieldframe:power_terminal");
        BlockPos full = origin.offset(-4, 0, -4);
        BlockPos part = origin.offset(-2, 0, -4);
        for (BlockPos at : List.of(full, part)) {
            level.setBlock(at, chassis.defaultBlockState(), Block.UPDATE_ALL);
            install(level, p, at, Direction.SOUTH, "fieldframe:indicator_panel");
        }
        install(level, p, full, Direction.WEST, "fieldframe:signal_terminal");
        install(level, p, part, Direction.EAST, "fieldframe:signal_terminal");
        level.setBlock(full.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        // Five dust from a redstone block: 15 next to the block, one less per dust, 11 at the terminal.
        for (int x = -1; x <= 3; x++) {
            level.setBlock(origin.offset(x, 0, -4), Blocks.REDSTONE_WIRE.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(origin.offset(4, 0, -4), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        FieldframeForgeApi.setConfig(level, full, local(level, full, Direction.WEST), new FfData().putBool("analog", true));
        FieldframeForgeApi.setConfig(level, part, local(level, part, Direction.EAST), new FfData().putBool("analog", true));
        // A Tube Drive on a free face to show its faceplate, and the three items in frames on a wall.
        BlockPos show = origin.offset(-5, 0, 2);
        level.setBlock(show, chassis.defaultBlockState(), Block.UPDATE_ALL);
        install(level, p, show, Direction.SOUTH, TubeDrive.ID.toString());
        List<ItemStack> items = List.of(new ItemStack(TrContent.TUBE_ITEM.get()), new ItemStack(TrContent.MOUTH_ITEM.get()),
                new ItemStack(FieldframeForgeApi.moduleItem(TubeDrive.ID)));
        for (int i = 0; i < 3; i++) {
            BlockPos wall = origin.offset(-9, 1, -4 + i);
            level.setBlock(wall, Blocks.POLISHED_BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(wall.below(), Blocks.POLISHED_BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
            ItemFrame frame = new ItemFrame(level, wall.east(), Direction.EAST);
            frame.setItem(items.get(i), false);
            level.addFreshEntity(frame);
        }
        drivePos = drive;
        var energy = level.getCapability(Capabilities.Energy.BLOCK, drive, Direction.SOUTH);
        Transit.LOG.info("TRANSIT_SMOKE machines built (drive powered: {})", energy != null);
    }

    /** The chassis-local face on world side {@code side} of the chassis at {@code at}. */
    /** Puts RF into the Tube Drive's chassis through its Power Terminal, like a cable would. */
    private static void feed(MinecraftServer server) {
        ServerLevel level = server.overworld();
        var energy = drivePos == null ? null : level.getCapability(Capabilities.Energy.BLOCK, drivePos, Direction.SOUTH);
        if (energy != null) {
            try (Transaction tx = Transaction.openRoot()) {
                energy.insert(100_000, tx);
                tx.commit();
            }
        }
    }

    private static LocalFace local(ServerLevel level, BlockPos at, Direction side) {
        BlockState s = level.getBlockState(at);
        Direction front = s.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? s.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        return new Orientation(WorldDir.valueOf(front.name())).toLocal(WorldDir.valueOf(side.name()));
    }

    private static void install(ServerLevel level, ServerPlayer p, BlockPos at, Direction side, String module) {
        ItemStack stack = new ItemStack(FieldframeForgeApi.moduleItem(FfId.parse(module)));
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 hit = Vec3.atCenterOf(at).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
        level.getBlockState(at).useItemOn(stack, level, p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, at, false));
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /** Stands in front of the first mouth and right-clicks it with an empty hand. */
    private static void ride(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        p.teleportTo(level, origin.getX() - 0.5, origin.getY(), origin.getZ() + 0.5, Set.of(), -90, 10, false);
        String problem = dev.fieldframe.transit.TubeMouthBlock.enter(level, origin, level.getBlockState(origin), p);
        Transit.LOG.info("TRANSIT_SMOKE ride started: travelling={} problem={}", TubeTravel.travelling(p), problem);
    }

    private static void mobRide(MinecraftServer server) {
        ServerLevel level = server.overworld();
        net.minecraft.world.entity.animal.pig.Pig pig = net.minecraft.world.entity.EntityTypes.PIG.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (pig == null) {
            return;
        }
        pig.setPos(origin.getX() - 0.5, origin.getY(), origin.getZ() + 0.5);
        level.addFreshEntity(pig);
        String problem = dev.fieldframe.transit.TubeMouthBlock.enter(level, origin, level.getBlockState(origin), pig);
        Transit.LOG.info("TRANSIT_SMOKE pig ride started: travelling={} problem={}", TubeTravel.travelling(pig), problem);
    }

    private static void arrived(MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        BlockPos m2 = origin.offset(9, 1, -8);
        double d = p.position().distanceTo(Vec3.atCenterOf(m2));
        ridePassed = !TubeTravel.travelling(p) && d < 3;
        Transit.LOG.info("TRANSIT_SMOKE ride end: travelling={} at {} ({} from the far mouth) -> {}",
                TubeTravel.travelling(p), p.position(), String.format("%.2f", d), ridePassed ? "ARRIVED" : "NOT ARRIVED");
    }

    /** Saves {@code run/screenshots/<transit.shots>-<name>.png} (prefix {@code transit} unless set, e.g. before/after). */
    private static void shot(Minecraft mc, String name) {
        String file = System.getProperty("transit.shots", "transit") + "-" + name + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.gameRenderer.mainRenderTarget(), 1, msg -> { });
        Transit.LOG.info("TRANSIT_SMOKE screenshot {}", file);
    }

    private static void result(Minecraft mc, boolean ok, String what) {
        done = true;
        Transit.LOG.info("TRANSIT_SMOKE result={} {}", ok ? "PASS" : "FAIL", what);
        mc.gui.setScreen(null);
        if (mc.level != null) {
            mc.disconnectFromWorld(Component.literal("Transit smoke done"));
        }
        mc.stop();
    }
    private static void hideHud(Minecraft mc, boolean hidden) {
        if (mc.gui.hud.isHidden() != hidden) {
            mc.gui.hud.toggle();
        }
    }
}
