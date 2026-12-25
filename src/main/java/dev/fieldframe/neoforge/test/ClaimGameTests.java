package dev.fieldframe.neoforge.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.chassis.ChassisCore;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.registry.FfContent;
import dev.fieldframe.neoforge.adapter.McItemVariant;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A real claim mod, not a stand-in: FTB Chunks (run with -PwithClaims). A server team claims the chunk, fake players
 * are off for it, and machines owned by someone outside the team are refused there with PROTECTED, while a player's own
 * machines work in that player's claim. Each test runs in a batch of its own, as a claim covers whole chunks.
 * Registered only when FTB Chunks is loaded.
 */
@PrefixGameTestTemplate(false)
public final class ClaimGameTests {
    private ClaimGameTests() {
    }

    @GameTest(templateNamespace = dev.fieldframe.neoforge.Fieldframe.MOD_ID, template = "empty7", batch = "claim_breaker", timeoutTicks = 100)
    public static void breakerRefusedInFtbChunksClaim(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 1, 3);
        BlockPos target = h.absolutePos(c.north());
        MinecraftServer server = h.getLevel().getServer();
        String team = "fftest" + Integer.toHexString(target.hashCode() & 0xFFFF);
        CommandSourceStack at = server.createCommandSourceStack().withLevel(h.getLevel()).withPosition(Vec3.atCenterOf(target)).withSuppressedOutput();
        run(server, at, "ftbteams server create " + team);
        // FTB Teams addresses a team by its short name, "<name>#<first 8 of its UUID>".
        String ref = shortName(team);
        run(server, at, "ftbteams server settings " + ref + " ftbchunks:allow_fake_players false");
        run(server, at, "ftbchunks admin claim_as " + ref);

        h.setBlock(c, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(c);
        be.core().energy().receive(16_000, false);
        be.core().setOwner(UUID.randomUUID().toString(), "Stranger");
        h.setBlock(c.north(), Blocks.DIRT);
        ChassisCore.Result r = be.core().install(LocalFace.FRONT, FieldframeRegistry.module(BuiltinModules.BLOCK_BREAKER), null);
        h.assertTrue(r.ok(), "install " + r);
        h.runAtTickTime(40, () -> {
            h.assertBlockPresent(Blocks.DIRT, c.north());
            var s = be.core().statuses().get(LocalFace.FRONT);
            String code = s == null ? "-" : s.code();
            h.assertTrue(code.equals("PROTECTED"), "status " + code);
            try {
                // Hand the chunk back so neighbouring tests are not inside the claim.
                server.getCommands().getDispatcher().execute("ftbchunks admin unclaim_as " + ref, at);
            } catch (CommandSyntaxException ignored) {
            }
            h.succeed();
        });
    }

    /** A Block Placer with one bed, owned by a stranger: no bed in the claim, one bed in the machine, none dropped. */
    @GameTest(templateNamespace = dev.fieldframe.neoforge.Fieldframe.MOD_ID, template = "empty7", batch = "claim_bed", timeoutTicks = 200)
    public static void strangersBedRefusedInFtbChunksClaim(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 2, 4);
        MinecraftServer server = h.getLevel().getServer();
        CommandSourceStack at = at(h, c.north());
        String ref = serverTeam(server, at, h.absolutePos(c.north()));
        run(server, at, "ftbchunks admin claim_as " + ref);
        ChassisBlockEntity be = bedPlacer(h, c, UUID.randomUUID());
        h.runAtTickTime(120, () -> {
            run(server, at, "ftbchunks admin unclaim_as " + ref);
            String s = beds(h, c, be);
            h.assertTrue(s.equals("placed false, in the machine 1, on the ground 0, status PROTECTED"), s);
            h.succeed();
        });
    }

    /** The same machine in its owner's own claim, with the owner offline, places the bed. */
    @GameTest(templateNamespace = dev.fieldframe.neoforge.Fieldframe.MOD_ID, template = "empty7", batch = "claim_own_bed", timeoutTicks = 200)
    public static void ownBedPlacedInFtbChunksClaim(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 2, 4);
        MinecraftServer server = h.getLevel().getServer();
        CommandSourceStack at = at(h, c.north());
        UUID owner = UUID.randomUUID();
        String ref = playerTeam(owner, "FfOwner");
        run(server, at, "ftbchunks admin claim_as " + ref);
        ChassisBlockEntity be = bedPlacer(h, c, owner);
        h.runAtTickTime(120, () -> {
            run(server, at, "ftbchunks admin unclaim_as " + ref);
            String s = beds(h, c, be);
            h.assertTrue(s.startsWith("placed true, in the machine 0, on the ground 0"), s);
            h.succeed();
        });
    }

    /** A stranger's Drop Collector takes nothing out of the claim; the claim holder's does while they are offline. */
    @GameTest(templateNamespace = dev.fieldframe.neoforge.Fieldframe.MOD_ID, template = "empty7", batch = "claim_collector", timeoutTicks = 300)
    public static void collectorInFtbChunksClaim(GameTestHelper h) {
        BlockPos c = new BlockPos(3, 2, 4);
        MinecraftServer server = h.getLevel().getServer();
        CommandSourceStack at = at(h, c.north());
        UUID owner = UUID.randomUUID();
        String ref = playerTeam(owner, "FfHolder");
        run(server, at, "ftbchunks admin claim_as " + ref);
        h.setBlock(c.north().below(), Blocks.STONE);
        ChassisBlockEntity be = chassis(h, c, UUID.randomUUID());
        var module = FieldframeRegistry.module(BuiltinModules.DROP_COLLECTOR);
        ChassisCore.Result r = be.core().install(LocalFace.FRONT, module, module.defaultConfig().putInt("range", 1));
        h.assertTrue(r.ok(), "install " + r);
        Vec3 p = Vec3.atBottomCenterOf(h.absolutePos(c.north()));
        ItemEntity apples = new ItemEntity(h.getLevel(), p.x, p.y, p.z, new ItemStack(Items.APPLE, 3), 0, 0, 0);
        h.getLevel().addFreshEntity(apples);
        h.runAtTickTime(60, () -> {
            boolean left = apples.isAlive() && apples.getItem().getCount() == 3;
            String code = status(be);
            if (!left || !code.equals("PROTECTED")) {
                run(server, at, "ftbchunks admin unclaim_as " + ref);
                h.fail("stranger's collector: apples left " + left + ", status " + code);
            }
            be.core().setOwner(owner.toString(), "FfHolder");
        });
        h.runAtTickTime(140, () -> {
            run(server, at, "ftbchunks admin unclaim_as " + ref);
            h.assertTrue(!apples.isAlive(), "the claim holder's collector left the apples, status " + status(be));
            h.succeed();
        });
    }

    private static CommandSourceStack at(GameTestHelper h, BlockPos rel) {
        return h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel())
                .withPosition(Vec3.atCenterOf(h.absolutePos(rel))).withSuppressedOutput();
    }

    private static String serverTeam(MinecraftServer server, CommandSourceStack at, BlockPos target) {
        String team = "fftest" + Integer.toHexString(target.hashCode() & 0xFFFF) + "b";
        run(server, at, "ftbteams server create " + team);
        String ref = shortName(team);
        run(server, at, "ftbteams server settings " + ref + " ftbchunks:allow_fake_players false");
        return ref;
    }

    /** The personal team of a player who has been on the server and left. */
    private static String playerTeam(UUID id, String name) {
        try {
            Object api = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI").getMethod("api").invoke(null);
            Object manager = api.getClass().getMethod("getManager").invoke(api);
            manager.getClass().getMethod("playerLoggedIn", net.minecraft.server.level.ServerPlayer.class, UUID.class, String.class)
                    .invoke(manager, null, id, name);
            // FTB Chunks gives a player their claim allowance at login; this one never logs in, so it is given here.
            Object team = ((java.util.Optional<?>) manager.getClass().getMethod("getPlayerTeamForPlayerID", UUID.class).invoke(manager, id)).orElseThrow();
            Object chunks = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI").getMethod("api").invoke(null);
            Object claims = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI$API").getMethod("getManager").invoke(chunks);
            Object data = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunkManager")
                    .getMethod("getOrCreateData", Class.forName("dev.ftb.mods.ftbteams.api.Team")).invoke(claims, team);
            data.getClass().getMethod("setExtraClaimChunks", int.class).invoke(data, 4);
            data.getClass().getMethod("updateLimits").invoke(data);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("FTB player team: " + e, e);
        }
        // Teams of earlier runs may still be saved under the same name, so the id picks this one.
        return name + "#" + id.toString().substring(0, 8);
    }

    private static ChassisBlockEntity chassis(GameTestHelper h, BlockPos c, UUID owner) {
        h.setBlock(c, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
        ChassisBlockEntity be = (ChassisBlockEntity) h.getBlockEntity(c);
        be.core().energy().receive(16_000, false);
        be.core().setOwner(owner.toString(), "Somebody");
        return be;
    }

    private static ChassisBlockEntity bedPlacer(GameTestHelper h, BlockPos c, UUID owner) {
        h.setBlock(c.north().below(), Blocks.STONE);
        h.setBlock(c.north(2).below(), Blocks.STONE);
        ChassisBlockEntity be = chassis(h, c, owner);
        be.core().lane(0).insert(McItemVariant.of(new ItemStack(Items.WHITE_BED)), 1, false);
        ChassisCore.Result r = be.core().install(LocalFace.FRONT, FieldframeRegistry.module(BuiltinModules.BLOCK_PLACER), null);
        h.assertTrue(r.ok(), "install " + r);
        return be;
    }

    private static String beds(GameTestHelper h, BlockPos c, ChassisBlockEntity be) {
        int dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(c)).inflate(4),
                e -> e.getItem().is(Items.WHITE_BED)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        boolean placed = h.getBlockState(c.north()).is(Blocks.WHITE_BED) && h.getBlockState(c.north(2)).is(Blocks.WHITE_BED);
        return "placed " + placed + ", in the machine " + be.core().lane(0).countOf(McItemVariant.of(new ItemStack(Items.WHITE_BED)))
                + ", on the ground " + dropped + ", status " + status(be);
    }

    private static String status(ChassisBlockEntity be) {
        var s = be.core().statuses().get(LocalFace.FRONT);
        return s == null ? "-" : s.code();
    }

    /** Looked up by reflection so the mod never compiles against FTB Teams. */
    private static String shortName(String team) {
        try {
            Object api = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI").getMethod("api").invoke(null);
            Object manager = api.getClass().getMethod("getManager").invoke(api);
            for (Object t : (java.util.Collection<?>) manager.getClass().getMethod("getTeams").invoke(manager)) {
                String s = (String) t.getClass().getMethod("getShortName").invoke(t);
                if (s.startsWith(team + "#")) {
                    return s;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("FTB Teams lookup: " + e, e);
        }
        throw new IllegalStateException("team " + team + " was not created");
    }

    private static void run(MinecraftServer server, CommandSourceStack src, String cmd) {
        try {
            int n = server.getCommands().getDispatcher().execute(cmd, src);
            if (n <= 0) {
                throw new IllegalStateException("command did nothing: /" + cmd);
            }
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("/" + cmd + ": " + e.getMessage(), e);
        }
    }
}
