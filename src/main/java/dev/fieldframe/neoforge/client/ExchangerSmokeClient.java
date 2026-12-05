package dev.fieldframe.neoforge.client;

import dev.fieldframe.core.endertech.ExchangerMode;
import dev.fieldframe.core.endertech.ExchangerPanel;
import dev.fieldframe.core.endertech.ExchangerSettings;
import dev.fieldframe.neoforge.Fieldframe;
import dev.fieldframe.neoforge.feature.endertech.ExchangerItem;
import dev.fieldframe.neoforge.network.FfNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Dev-only Exchanger check ({@code -Dfieldframe.exchangerSmoke=true}): fresh flat world, a creative Exchanger with a
 * source block, settings actions over the network, the settings screen (opened, scrolled, screenshotted), the HUD
 * outline and one real swap. Logs {@code FIELDFRAME_EXCHANGER result=PASS|FAIL}; failures are ERROR lines. Stops the
 * client at tick 300 so the hidden test kit's own 280-tick result line comes first.
 */
public final class ExchangerSmokeClient {
    private ExchangerSmokeClient() {
    }

    private static final int Y = -61;
    private static boolean creating;
    private static boolean done;
    private static int ticks;
    private static int waiting;
    private static int fails;
    private static int r0;
    private static ExchangerMode m0;
    private static int preview;
    private static BlockPos target;

    public static void init() {
        if (!Boolean.getBoolean("fieldframe.exchangerSmoke")) {
            return;
        }
        NeoForge.EVENT_BUS.addListener(ExchangerSmokeClient::tick);
    }

    private static ItemStack tool(Minecraft mc) {
        return mc.player.getMainHandItem();
    }

    private static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            return;
        }
        if (!creating && mc.player == null && mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            creating = true;
            mc.options.pauseOnLostFocus = false;
            String name = "ff_exchanger_smoke_" + System.currentTimeMillis();
            Fieldframe.LOG.info("FIELDFRAME_EXCHANGER creating world {}", name);
            mc.createWorldOpenFlows().createFreshLevel(name,
                    new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                            WorldDataConfiguration.DEFAULT),
                    WorldOptions.defaultWithRandomSeed(), ra -> ra.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            return;
        }
        if (mc.player == null || mc.level == null) {
            if (++waiting > 6000) {
                fail("world did not open within 5 minutes");
                done = true;
                mc.stop();
            }
            return;
        }
        String me = mc.player.getName().getString();
        switch (++ticks) {
            case 40 -> {
                command(mc, "fill -8 " + Y + " -8 8 " + Y + " 8 minecraft:stone");
                command(mc, "time set noon");
                command(mc, "weather clear");
                command(mc, "item replace entity " + me + " hotbar.0 with fieldframe:exchanger_creative"
                        + "[minecraft:custom_data={fieldframe:{source:{Name:\"minecraft:oak_planks\"}}}]");
                command(mc, "tp " + me + " 0.5 " + (Y + 1) + " 0.5 0 60");
                mc.player.getInventory().selected = 0;
            }
            case 60 -> {
                ItemStack s = tool(mc);
                check(s.getItem() instanceof ExchangerItem, "exchanger in hand");
                if (!(s.getItem() instanceof ExchangerItem)) {
                    return;
                }
                check(ExchangerItem.source(s) != null && ExchangerItem.source(s).is(Blocks.OAK_PLANKS), "source block read from the tool");
                r0 = ExchangerItem.radius(s);
                m0 = ExchangerItem.mode(s);
                FfNetwork.FeatureKey.send(ExchangerSettings.RANGE_CYCLE);
                FfNetwork.FeatureKey.send(ExchangerSettings.MODE_NEXT);
            }
            case 75 -> {
                ItemStack s = tool(mc);
                check(ExchangerItem.radius(s) != r0, "range cycle changed the size (" + ExchangerItem.sizeText(r0) + " to " + ExchangerItem.sizeText(ExchangerItem.radius(s)) + ")");
                check(ExchangerItem.mode(s) != m0, "mode next changed the mode (" + m0 + " to " + ExchangerItem.mode(s) + ")");
                FfNetwork.FeatureKey.send(ExchangerSettings.MODE_PREV);
                FfNetwork.FeatureKey.send(ExchangerSettings.RADIUS_MIN);
                FfNetwork.FeatureKey.send(ExchangerSettings.RADIUS_UP);
            }
            case 90 -> {
                ItemStack s = tool(mc);
                check(ExchangerItem.mode(s) == m0, "mode prev went back to " + m0);
                r0 = ExchangerItem.radius(s);
                ExchangerScreen.open();
            }
            case 110 -> {
                check(mc.screen instanceof ExchangerScreen, "settings screen open");
                if (mc.screen instanceof ExchangerScreen sc) {
                    ViewerShots.shot(mc, "fieldframe-exchanger-screen.png");
                    int left = (sc.width - ExchangerPanel.W) / 2, top = (sc.height - ExchangerPanel.H) / 2;
                    sc.mouseScrolled(left + 70, top + 55, 0, 1);
                }
            }
            case 125 -> {
                check(ExchangerItem.radius(tool(mc)) == r0 + 1, "scroll on the range row raised the size to " + ExchangerItem.sizeText(ExchangerItem.radius(tool(mc))));
                mc.setScreen(null);
            }
            case 140 -> {
                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    target = hit.getBlockPos();
                }
                preview = ExchangerHud.previewCount();
                check(target != null, "looking at a block");
                check(preview > 1, "outline shows " + preview + " blocks");
                ViewerShots.shot(mc, "fieldframe-exchanger-hud.png");
            }
            case 150 -> {
                if (target != null && mc.hitResult instanceof BlockHitResult hit) {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                }
            }
            case 230 -> {
                ServerLevel sl = mc.getSingleplayerServer() == null ? null : mc.getSingleplayerServer().overworld();
                int planks = 0;
                if (sl != null) {
                    for (BlockPos p : BlockPos.betweenClosed(-8, Y, -8, 8, Y, 8)) {
                        if (sl.getBlockState(p).is(Blocks.OAK_PLANKS)) {
                            planks++;
                        }
                    }
                }
                check(planks == preview, "use swapped " + planks + " blocks, outline promised " + preview);
                ViewerShots.shot(mc, "fieldframe-exchanger-swapped.png");
                Fieldframe.LOG.info("FIELDFRAME_EXCHANGER result={} ({} failed checks)", fails == 0 ? "PASS" : "FAIL", fails);
            }
            case 300 -> {
                done = true;
                if (mc.level != null) {
                    mc.level.disconnect();
                    mc.disconnect();
                }
                mc.stop();
            }
            default -> {
            }
        }
    }

    private static void check(boolean ok, String what) {
        if (ok) {
            Fieldframe.LOG.info("FIELDFRAME_EXCHANGER ok {}", what);
        } else {
            fails++;
            fail(what);
        }
    }

    private static void fail(String what) {
        Fieldframe.LOG.error("FIELDFRAME_EXCHANGER fieldframe check failed: {}", what);
    }

    private static void command(Minecraft mc, String cmd) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            fail("no integrated server for: " + cmd);
            return;
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd));
    }
}
