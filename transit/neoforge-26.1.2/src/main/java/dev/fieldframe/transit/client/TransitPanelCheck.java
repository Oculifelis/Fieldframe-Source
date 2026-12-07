package dev.fieldframe.transit.client;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.ButtonGrid;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.module.ButtonLabel;
import dev.fieldframe.api.world.WorldPos;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import dev.fieldframe.transit.StopPanel;
import dev.fieldframe.transit.TrContent;
import dev.fieldframe.transit.Transit;
import dev.fieldframe.transit.TubeBlock;
import dev.fieldframe.transit.TubeDrive;
import dev.fieldframe.transit.TubeEnd;
import dev.fieldframe.transit.TubeMouthBlock;
import dev.fieldframe.transit.TubePlan;
import dev.fieldframe.transit.TubeTravel;
import dev.fieldframe.transit.Tubes;
import net.minecraft.client.KeyMapping;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Dev-only check of the Stop Panel in a real client ({@code ./gradlew runClient -Ppanelcheck}): a line with three
 * junctions and seven stops (six named by signs, three of them coloured), a powered Tube Drive and a Stop Panel on its
 * chassis. The player aims at each button and the HUD label under the crosshair is checked and shot; real use clicks
 * pick a stop on page 1, ride there, page on, pick a page 2 stop and ride there; then that stop is broken (red lamp)
 * and a second panel is put on the chassis (amber, spare). Screenshots go to {@code run/screenshots/panel-*.png}, lines
 * to the log as {@code TRANSIT_PANEL}; then it quits.
 */
public final class TransitPanelCheck {
    private TransitPanelCheck() {
    }

    private interface Act {
        void run(Minecraft mc, MinecraftServer server);
    }

    private record Step(Act act, int delay, BooleanSupplier until, int timeout, String what) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static boolean creating;
    private static boolean done;
    private static int waiting;
    private static int index;
    private static int left;
    private static boolean acted;
    private static int spent;
    private static int fails;
    private static int passes;
    private static BlockPos origin;
    private static BlockPos chassis;
    private static volatile List<ButtonLabel> labels = List.of();
    private static volatile int[] lamps = new int[0];
    private static volatile boolean travelling;
    private static volatile Vec3 riderAt = Vec3.ZERO;
    /** Feet x, y, z, yaw, pitch the client player is put at on its next tick (so the camera moves at once). */
    private static volatile double[] place;

    private static final String[] NORTH = {"Farm", "Quarry", "Mine"};
    private static final String[] NORTH_COLOR = {"", "", "#3366FF"};
    private static final String[] SOUTH = {"Mill", "Depot", "Docks"};
    private static final String[] SOUTH_COLOR = {"", "#FF8800", "#22AA44"};

    static void init() {
        if (!Boolean.getBoolean("transit.panelcheck")) {
            return;
        }
        script();
        NeoForge.EVENT_BUS.addListener(TransitPanelCheck::tick);
    }

    private static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            return;
        }
        if (!creating && mc.player == null && mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            creating = true;
            String name = "transit_panel_" + System.currentTimeMillis();
            Transit.LOG.info("TRANSIT_PANEL creating world {}", name);
            mc.createWorldOpenFlows().createFreshLevel(name,
                    new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                            WorldDataConfiguration.DEFAULT),
                    WorldOptions.defaultWithRandomSeed(), WorldPresets::createFlatWorldDimensions, new TitleScreen());
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
            if (++waiting > 6000) {
                finish(mc, "world did not open within 5 minutes");
            }
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        if (origin != null) {
            server.execute(() -> feed(server));
        }
        double[] at = place;
        if (at != null) {
            place = null;
            mc.player.snapTo(at[0], at[1], at[2], (float) at[3], (float) at[4]);
            mc.player.setDeltaMovement(Vec3.ZERO);
        }
        if (index >= STEPS.size()) {
            finish(mc, "script ended");
            return;
        }
        Step s = STEPS.get(index);
        if (!acted) {
            acted = true;
            left = s.delay();
            spent = 0;
            try {
                s.act().run(mc, server);
            } catch (RuntimeException ex) {
                Transit.LOG.error("TRANSIT_PANEL step threw", ex);
                check(false, s.what() + " threw " + ex);
            }
            return;
        }
        if (left > 0) {
            left--;
            return;
        }
        if (s.until() != null && !s.until().getAsBoolean()) {
            if (++spent > s.timeout()) {
                check(false, s.what() + " (timed out)");
            } else {
                return;
            }
        }
        index++;
        acted = false;
    }

    private static void step(int delay, String what, Act act) {
        STEPS.add(new Step(act, delay, null, 0, what));
    }

    private static void await(int delay, int timeout, String what, Act act, BooleanSupplier until) {
        STEPS.add(new Step(act, delay, until, timeout, what));
    }

    private static void check(boolean ok, String what) {
        if (ok) {
            passes++;
        } else {
            fails++;
        }
        Transit.LOG.info("TRANSIT_PANEL {} {}", ok ? "PASS" : "FAIL", what);
    }

    private static void script() {
        step(40, "settle", (mc, s) -> { });
        step(80, "build", (mc, s) -> s.execute(() -> build(s)));
        step(3, "snapshot", (mc, s) -> s.execute(() -> snap(s)));
        step(0, "stop list", (mc, s) -> {
            check(labels.size() == StopPanel.GRID.count(), "the panel in charge has labels for all 9 buttons");
            List<String> names = new ArrayList<>();
            for (ButtonLabel l : labels) {
                names.add(l == null ? "-" : l.key().substring(l.key().lastIndexOf('.') + 1) + l.args());
            }
            Transit.LOG.info("TRANSIT_PANEL labels page 1: {}", names);
            ButtonLabel next = labels.size() > 7 ? labels.get(7) : null;
            check(next != null && next.key().endsWith(".next") && next.args().equals(List.of("1", "2")),
                    "seven stops make two pages (Next says page 1 of 2), was " + next);
            check(lamps.length == 9 && lamps[4] == 1 && lamps[7] == 1 && lamps[6] == 0 && lamps[8] == 0,
                    "start lamps: Straight on green, Next green, Previous and status dark, were " + lampText());
        });
        step(2, "overview", (mc, s) -> {
            mc.options.hideGui = true;
            s.execute(() -> look(s, at(-5, 10, -7), at(11, 2, 2)));
        });
        step(30, "shot overview", (mc, s) -> shot(mc, "scene"));
        step(20, "close lamps", (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, 4, 1.05), face(Direction.NORTH, 4, 0))));
        step(25, "shot lamps", (mc, s) -> shot(mc, "lamps-start"));
        step(2, "hud on", (mc, s) -> mc.options.hideGui = false);
        for (int b = 0; b < 9; b++) {
            int button = b;
            step(20, "aim " + b, (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, button, 1.3), face(Direction.NORTH, button, 0))));
            step(2, "hud " + b, (mc, s) -> {
                ButtonLabel l = looked(mc);
                ButtonLabel want = labels.size() > button ? labels.get(button) : null;
                String text = l == null ? "(none)" : text(l);
                check(lookedButton(mc) == button && l != null && want != null,
                        "HUD on button " + button + " shows \"" + text + "\"");
                shot(mc, "hud-" + button);
            });
        }
        // A real use click on the Depot button picks it.
        click("Depot");
        step(20, "picked depot", (mc, s) -> {
            int b = slotOf("Depot");
            check(b >= 0 && ButtonGrid.isColored(lamps[b]) && ButtonGrid.lampState(lamps[b]) == 1 && ButtonGrid.color(lamps[b]) == 0xFF8800,
                    "Depot's lamp is lit and its cap tinted #FF8800 after the click, lamps " + lampText());
            check(lamps[4] == 0, "Straight on goes dark once a stop is picked");
            ButtonLabel lamp = labels.get(8);
            check(lamp.key().endsWith(".lamp_to") && lamp.args().equals(List.of("Depot")), "the status button says riders go to Depot, was " + lamp);
            ButtonLabel l = looked(mc);
            check(l != null && l.key().endsWith(".stop_set"), "the HUD on the picked button says Picked: "
                    + (l == null ? "(none)" : text(l)));
            shot(mc, "picked-depot-hud");
            mc.options.hideGui = true;
            s.execute(() -> look(s, face(Direction.NORTH, 4, 1.05), face(Direction.NORTH, 4, 0)));
        });
        step(20, "shot tint", (mc, s) -> shot(mc, "lamps-depot-picked"));
        ride("Depot", bp(12, 3, 4));
        // Page on with a real click on Next.
        step(2, "hud back", (mc, s) -> mc.options.hideGui = false);
        clickButton(7, "Next");
        step(0, "page 2", (mc, s) -> {
            ButtonLabel next = labels.get(7);
            ButtonLabel prev = labels.get(6);
            check(next.key().endsWith(".next_none") && prev.key().endsWith(".prev") && prev.args().equals(List.of("2", "2")),
                    "Next turned to page 2 of 2 (Next " + next + ", Previous " + prev + ")");
            check(lamps[6] == 1 && lamps[7] == 0, "on page 2 Previous is green and Next dark, lamps " + lampText());
            List<String> names = new ArrayList<>();
            for (ButtonLabel l : labels) {
                names.add(l == null ? "-" : l.key().substring(l.key().lastIndexOf('.') + 1) + l.args());
            }
            Transit.LOG.info("TRANSIT_PANEL labels page 2: {}", names);
            check(slotOf("Docks") >= 0 && slotOf("Depot") < 0, "page 2 lists Docks and no longer Depot");
            ButtonLabel l = looked(mc);
            check(l != null && l.key().endsWith(".next_none"), "the HUD on Next says last page: "
                    + (l == null ? "(none)" : text(l)));
            shot(mc, "page2-next-hud");
        });
        step(20, "aim prev", (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, 6, 1.3), face(Direction.NORTH, 6, 0))));
        step(2, "hud prev", (mc, s) -> {
            ButtonLabel l = looked(mc);
            check(l != null && l.key().endsWith(".prev"), "the HUD on Previous says page 2 of 2: "
                    + (l == null ? "(none)" : text(l)));
            shot(mc, "page2-prev-hud");
        });
        for (int b : new int[]{0, 1, 2}) {
            step(20, "aim p2 " + b, (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, b, 1.3), face(Direction.NORTH, b, 0))));
            step(2, "hud p2 " + b, (mc, s) -> {
                ButtonLabel l = looked(mc);
                check(l != null, "page 2 HUD on button " + b + ": " + (l == null ? "(none)" : text(l)));
                shot(mc, "page2-hud-" + b);
            });
        }
        step(20, "close lamps p2", (mc, s) -> {
            mc.options.hideGui = true;
            s.execute(() -> look(s, face(Direction.NORTH, 4, 1.05), face(Direction.NORTH, 4, 0)));
        });
        step(20, "shot p2", (mc, s) -> shot(mc, "lamps-page2"));
        step(2, "hud back 2", (mc, s) -> mc.options.hideGui = false);
        click("Docks");
        step(0, "picked docks", (mc, s) -> {
            int b = slotOf("Docks");
            check(b >= 0 && ButtonGrid.isColored(lamps[b]) && ButtonGrid.lampState(lamps[b]) == 1 && ButtonGrid.color(lamps[b]) == 0x22AA44,
                    "Docks' lamp is lit and tinted #22AA44 after the click, lamps " + lampText());
            shot(mc, "picked-docks-hud");
        });
        ride("Docks", bp(18, 3, 4));
        // The picked stop goes: the status lamp turns red.
        step(50, "break docks", (mc, s) -> s.execute(() -> s.overworld().setBlock(abs(bp(18, 3, 4)), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)));
        step(3, "snapshot gone", (mc, s) -> s.execute(() -> snap(s)));
        step(20, "gone", (mc, s) -> {
            check(lamps.length == 9 && lamps[8] == 3, "the status lamp is red once the picked stop is gone, lamps " + lampText());
            ButtonLabel lamp = labels.get(8);
            check(lamp.key().endsWith(".lamp_gone"), "the status button says the pick is out of reach, was " + lamp);
            mc.options.hideGui = false;
            s.execute(() -> look(s, face(Direction.NORTH, 8, 1.3), face(Direction.NORTH, 8, 0)));
        });
        step(20, "shot gone", (mc, s) -> {
            ButtonLabel l = looked(mc);
            check(l != null && l.key().endsWith(".lamp_gone"), "the HUD on the status button: " + (l == null ? "(none)" : text(l)));
            shot(mc, "lamp-gone-hud");
            mc.options.hideGui = true;
            s.execute(() -> look(s, face(Direction.NORTH, 4, 1.05), face(Direction.NORTH, 4, 0)));
        });
        step(20, "shot gone lamps", (mc, s) -> shot(mc, "lamps-gone"));
        // A second panel on the same chassis: one stays in charge, the other is a spare with an amber lamp.
        step(20, "spare", (mc, s) -> s.execute(() -> install(s, chassis, Direction.SOUTH, StopPanel.ID.toString())));
        step(20, "aim spare", (mc, s) -> {
            mc.options.hideGui = false;
            s.execute(() -> look(s, face(Direction.SOUTH, 4, 1.3), face(Direction.SOUTH, 4, 0)));
        });
        step(20, "hud south", (mc, s) -> {
            ButtonLabel l = looked(mc);
            Transit.LOG.info("TRANSIT_PANEL crosshair on the south panel's button {}", lookedButton(mc));
            shot(mc, "south-hud");
            s.execute(() -> look(s, face(Direction.NORTH, 4, 1.3), face(Direction.NORTH, 4, 0)));
        });
        step(12, "hud north", (mc, s) -> {
            ButtonLabel l = looked(mc);
            Transit.LOG.info("TRANSIT_PANEL crosshair on the north panel's button {}", lookedButton(mc));
            shot(mc, "north-hud");
        });
        step(3, "spare state", (mc, s) -> s.execute(() -> spareCheck(s)));
        step(20, "close spare", (mc, s) -> {
            mc.options.hideGui = true;
            s.execute(() -> look(s, face(Direction.SOUTH, 4, 1.05), face(Direction.SOUTH, 4, 0)));
        });
        step(20, "shot spare", (mc, s) -> shot(mc, "lamps-south"));
        step(20, "close north", (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, 4, 1.05), face(Direction.NORTH, 4, 0))));
        step(20, "shot north", (mc, s) -> shot(mc, "lamps-north"));
        step(20, "angle", (mc, s) -> s.execute(() -> look(s, at(3.2, 4.6, 0.6), at(1.5, 3.5, 2.5))));
        step(20, "shot angle", (mc, s) -> shot(mc, "chassis-angle"));
    }

    /** Aims at the page's button labelled {@code name} and does a real use click on it. */
    private static void click(String name) {
        int[] b = new int[1];
        step(20, "aim " + name, (mc, s) -> {
            b[0] = slotOf(name);
            check(b[0] >= 0, name + " is on the panel's page, labels " + labels);
            int at = Math.max(0, b[0]);
            s.execute(() -> look(s, face(Direction.NORTH, at, 1.3), face(Direction.NORTH, at, 0)));
        });
        press(name);
    }

    private static void clickButton(int button, String name) {
        step(20, "aim " + name, (mc, s) -> s.execute(() -> look(s, face(Direction.NORTH, button, 1.3), face(Direction.NORTH, button, 0))));
        press(name);
    }

    private static void press(String name) {
        step(15, "click " + name, (mc, s) -> {
            Transit.LOG.info("TRANSIT_PANEL use click on {} (crosshair on {}, button {})", name,
                    mc.hitResult instanceof BlockHitResult h ? h.getBlockPos() + " " + h.getDirection() : mc.hitResult, lookedButton(mc));
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        step(3, "snapshot " + name, (mc, s) -> s.execute(() -> snap(s)));
    }

    /**
     * A real use click on the entrance from beside it (out of its intake, so stepping in does not start the trip
     * first), then the trip, which must end at {@code stop}.
     */
    private static void ride(String name, BlockPos stop) {
        step(25, "beside entrance", (mc, s) -> {
            mc.options.hideGui = false;
            s.execute(() -> look(s, at(3.7, 4.8, 2.5), at(2.5, 4.0, 2.5)));
        });
        step(0, "not riding yet " + name, (mc, s) -> s.execute(() -> check(!TubeTravel.travelling(player(s)),
                "no trip starts before the click on the entrance")));
        step(4, "ride click " + name, (mc, s) -> {
            Transit.LOG.info("TRANSIT_PANEL use click on the entrance (crosshair on {})", mc.hitResult instanceof BlockHitResult h ? h.getBlockPos() + " " + h.getDirection() : mc.hitResult);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        step(6, "riding " + name, (mc, s) -> s.execute(() -> {
            travelling = TubeTravel.travelling(player(s));
            check(travelling, "the use click on the entrance started a trip to " + name);
        }));
        step(4, "ride shot " + name, (mc, s) -> shot(mc, "ride-" + name.toLowerCase(java.util.Locale.ROOT)));
        await(0, 600, "trip to " + name + " ends", (mc, s) -> { }, () -> {
            MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
            if (s != null) {
                s.execute(() -> {
                    travelling = TubeTravel.travelling(player(s));
                    riderAt = player(s).position();
                });
            }
            return !travelling;
        });
        step(10, "where " + name, (mc, s) -> s.execute(() -> riderAt = player(s).position()));
        step(3, "arrived " + name, (mc, s) -> {
            Vec3 want = Vec3.atCenterOf(abs(stop)).add(0, 0.5, 0);
            Vec3 at = riderAt;
            boolean ok = Math.abs(at.x - want.x) < 0.8 && Math.abs(at.z - want.z) < 0.8 && Math.abs(at.y - want.y) < 1.2;
            check(ok, "the rider came out at " + name + " (" + String.format("%.1f %.1f %.1f", at.x, at.y, at.z) + ", stop top at "
                    + String.format("%.1f %.1f %.1f", want.x, want.y, want.z) + ")");
            shot(mc, "arrived-" + name.toLowerCase(java.util.Locale.ROOT));
        });
        step(2, "after ride", (mc, s) -> s.execute(() -> snap(s)));
    }

    /**
     * The label of the panel button under the client's crosshair (worked out from the client's own hit, the way
     * Fieldframe's HUD does it, then looked up in the server's labels), or null.
     */
    private static ButtonLabel looked(Minecraft mc) {
        int b = lookedButton(mc);
        List<ButtonLabel> l = labels;
        return b < 0 || b >= l.size() ? null : l.get(b);
    }

    private static int lookedButton(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult h) || h.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !h.getBlockPos().equals(chassis) || h.getDirection().getAxis() == Direction.Axis.Y) {
            return -1;
        }
        Vec3 p = h.getLocation().subtract(Vec3.atLowerCornerOf(h.getBlockPos()));
        return StopPanel.GRID.hit(WorldDir.valueOf(h.getDirection().name()), p.x, p.y, p.z);
    }

    private static String text(ButtonLabel l) {
        return Component.translatable(l.key(), l.args().toArray()).getString();
    }

    /** The slot of the button on show labelled {@code name}, or -1. */
    private static int slotOf(String name) {
        List<ButtonLabel> l = labels;
        for (int b = 0; b < l.size(); b++) {
            ButtonLabel x = l.get(b);
            if (x != null && x.key().contains(".stop") && !x.args().isEmpty() && x.args().get(0).equals(name)) {
                return b;
            }
        }
        return -1;
    }

    private static String lampText() {
        StringBuilder b = new StringBuilder("[");
        for (int v : lamps) {
            if (b.length() > 1) {
                b.append(' ');
            }
            b.append(ButtonGrid.isColored(v) ? String.format("#%06X/%d", ButtonGrid.color(v), ButtonGrid.lampState(v)) : String.valueOf(v));
        }
        return b.append(']').toString();
    }

    private static BlockPos bp(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    private static Vec3 at(double x, double y, double z) {
        return new Vec3(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
    }

    private static BlockPos abs(BlockPos rel) {
        return origin.offset(rel);
    }

    /**
     * A point {@code out} blocks in front of the centre of button {@code b} on the chassis's {@code side} face (north
     * or south), so 0 is on the face itself.
     */
    private static Vec3 face(Direction side, int b, double out) {
        float[] cap = StopPanel.GRID.cap(b);
        double u = (cap[0] + cap[2]) / 32.0;
        double v = (cap[1] + cap[3]) / 32.0;
        double y = chassis.getY() + 1 - v;
        if (side == Direction.NORTH) {
            return new Vec3(chassis.getX() + 1 - u, y, chassis.getZ() - out);
        }
        return new Vec3(chassis.getX() + u, y, chassis.getZ() + 1 + out);
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().get(0);
    }

    /** Puts the player's eye at {@code eye}, flying, looking at {@code at}. */
    private static void look(MinecraftServer server, Vec3 eye, Vec3 at) {
        ServerPlayer p = player(server);
        double x = at.x - eye.x;
        double y = at.y - eye.y;
        double z = at.z - eye.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-x, z));
        float pitch = (float) -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(server.overworld(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch, false);
        place = new double[]{eye.x, eye.y - p.getEyeHeight(), eye.z, yaw, pitch};
    }

    private static StopPanel panel(MinecraftServer server) {
        ServerLevel level = server.overworld();
        return StopPanel.at(new WorldPos(level.dimension().identifier().toString(), chassis.getX(), chassis.getY(), chassis.getZ()),
                level.getGameTime());
    }

    private static void snap(MinecraftServer server) {
        StopPanel p = panel(server);
        if (p == null) {
            labels = List.of();
            lamps = new int[0];
            Transit.LOG.info("TRANSIT_PANEL no panel in charge");
            return;
        }
        labels = new ArrayList<>(p.buttonLabels());
        lamps = p.buttonLamps().clone();
    }

    private static void spareCheck(MinecraftServer server) {
        StopPanel p = panel(server);
        check(p != null, "one Stop Panel is still in charge with two on the chassis");
        if (p != null) {
            int[] l = p.buttonLamps();
            check(l.length == 9 && l[8] != 2 && !p.buttonLabels().get(8).key().endsWith(".spare"), "the panel in charge is not the spare, lamps "
                    + java.util.Arrays.toString(l));
        }
    }

    private static BlockState node() {
        return TrContent.TUBE.get().defaultBlockState().setValue(TubeBlock.AXIS, Direction.Axis.X);
    }

    private static BlockState mouth(Direction f) {
        return TrContent.MOUTH.get().defaultBlockState().setValue(TubeMouthBlock.FACING, f);
    }

    private static void lay(ServerLevel level, BlockPos a, Direction da, BlockPos b, Direction db) {
        TubeEnd ea = new TubeEnd(abs(a), da);
        TubeEnd eb = new TubeEnd(abs(b), db);
        TubePlan plan = TubePlan.check(level, ea, eb, false);
        boolean laid = plan.ok() && Tubes.lay(level, ea, eb, 0);
        check(laid, "curve " + a.toShortString() + " " + da + " -> " + b.toShortString() + " " + db + (laid ? " laid" : " refused: " + plan.problem()));
    }

    private static void sign(ServerLevel level, BlockPos at, String name, String color) {
        level.setBlock(abs(at.below()), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(abs(at), Blocks.OAK_SIGN.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(abs(at)) instanceof SignBlockEntity sign) {
            var text = sign.getFrontText().setMessage(0, Component.literal(name));
            if (!color.isEmpty()) {
                text = text.setMessage(1, Component.literal(color));
            }
            sign.setText(text, true);
        }
    }

    /**
     * Entrance A at (2,3,2) facing up, beside the chassis at (1,3,2); nodes at x 6, 12 and 18 (y 1, z 2), each with a
     * stop to the north (z 0) and south (z 4); the line ends at (22,3,2). All in the air above the spawn.
     */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer p = player(server);
        origin = p.blockPosition().offset(2, 8, 2);
        chassis = abs(bp(1, 3, 2));
        level.setBlock(abs(bp(2, 3, 2)), mouth(Direction.UP), Block.UPDATE_ALL);
        for (int k = 0; k < 3; k++) {
            int x = 6 + 6 * k;
            level.setBlock(abs(bp(x, 1, 2)), node(), Block.UPDATE_ALL);
            level.setBlock(abs(bp(x, 3, 0)), mouth(Direction.UP), Block.UPDATE_ALL);
            level.setBlock(abs(bp(x, 3, 4)), mouth(Direction.UP), Block.UPDATE_ALL);
        }
        level.setBlock(abs(bp(22, 3, 2)), mouth(Direction.UP), Block.UPDATE_ALL);
        lay(level, bp(2, 3, 2), Direction.DOWN, bp(6, 1, 2), Direction.WEST);
        for (int k = 0; k < 3; k++) {
            int x = 6 + 6 * k;
            lay(level, bp(x, 1, 2), Direction.NORTH, bp(x, 3, 0), Direction.DOWN);
            lay(level, bp(x, 1, 2), Direction.SOUTH, bp(x, 3, 4), Direction.DOWN);
            if (k < 2) {
                lay(level, bp(x, 1, 2), Direction.EAST, bp(x + 6, 1, 2), Direction.WEST);
            }
            sign(level, bp(x - 1, 3, 0), NORTH[k], NORTH_COLOR[k]);
            sign(level, bp(x - 1, 3, 4), SOUTH[k], SOUTH_COLOR[k]);
        }
        lay(level, bp(18, 1, 2), Direction.EAST, bp(22, 3, 2), Direction.DOWN);
        Block chassisBlock = BuiltInRegistries.BLOCK.getValue(Identifier.parse("fieldframe:chassis"));
        level.setBlock(chassis, chassisBlock.defaultBlockState(), Block.UPDATE_ALL);
        install(server, chassis, Direction.EAST, TubeDrive.ID.toString());
        install(server, chassis, Direction.WEST, "fieldframe:power_terminal");
        install(server, chassis, Direction.NORTH, StopPanel.ID.toString());
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Transit.LOG.info("TRANSIT_PANEL scene built at {}", origin);
    }

    private static void install(MinecraftServer server, BlockPos at, Direction side, String module) {
        ServerLevel level = server.overworld();
        ServerPlayer p = player(server);
        ItemStack stack = new ItemStack(FieldframeForgeApi.moduleItem(FfId.parse(module)));
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 hit = Vec3.atCenterOf(at).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
        level.getBlockState(at).useItemOn(stack, level, p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, at, false));
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static void feed(MinecraftServer server) {
        if (chassis == null) {
            return;
        }
        var energy = server.overworld().getCapability(Capabilities.Energy.BLOCK, chassis, Direction.WEST);
        if (energy != null) {
            try (Transaction tx = Transaction.openRoot()) {
                energy.insert(100_000, tx);
                tx.commit();
            }
        }
    }

    private static void shot(Minecraft mc, String name) {
        String file = "panel-" + name + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), 1, msg -> { });
        Transit.LOG.info("TRANSIT_PANEL screenshot {}", file);
    }

    private static void finish(Minecraft mc, String what) {
        done = true;
        Transit.LOG.info("TRANSIT_PANEL result={} {} ({} pass, {} fail)", fails == 0 ? "PASS" : "FAIL", what, passes, fails);
        mc.setScreen(null);
        if (mc.level != null) {
            mc.disconnectFromWorld(Component.literal("Transit panel check done"));
        }
        mc.stop();
    }
}
