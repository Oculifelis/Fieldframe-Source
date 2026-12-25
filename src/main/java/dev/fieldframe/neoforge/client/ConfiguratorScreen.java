package dev.fieldframe.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.face.Orientation;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.resource.ItemFilter;
import dev.fieldframe.core.gui.SidePick;
import dev.fieldframe.core.gui.TextFit;
import dev.fieldframe.core.gui.WorkshopArt;
import dev.fieldframe.neoforge.network.FfNetwork;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The full machine editor (the Configurator, or the machine screen's Full editor button), drawn in the machine screen's
 * steel style. Left: the chassis unfolded flat (top above the front; left, front, right and back across; bottom below)
 * with the picked side outlined, then the three storages and three tanks. Right: four tabs for the picked side.
 * Connections (what the module does, how it is doing, where it takes from and puts into), Signals (on/off and channel
 * wiring, what a comparator reads), Settings (every setting, speed and power numbers) and Bays (service bays and recent
 * activity). Every edit is a request; the server validates it and sends a fresh snapshot.
 * Keys: 1-6 choose a side, Tab next side, A or T next tab, H opens the manual, P pauses. The mouse wheel scrolls a long tab.
 */
public final class ConfiguratorScreen extends Screen {
    private static final int MAX_W = 392;
    private static final int MAX_H = 232;
    /** Sides in reading order, as pairs: top/bottom, front/back, left/right (keys 1-6). */
    private static final LocalFace[] SIDE_ORDER = {LocalFace.TOP, LocalFace.BOTTOM, LocalFace.FRONT, LocalFace.BACK, LocalFace.LEFT, LocalFace.RIGHT};
    /** Orange, green, purple: the storage and tank colours (same order as lanes 0..2). */
    public static final int[] LANE_COLOURS = {0xFFE58A3A, 0xFF5DBB63, 0xFFA77BDB};
    /** Width of the left column (chassis card, storage, tanks). */
    private static final int LEFT_W = 132;
    /** Connection, signal and setting rows: label, then the control after this many pixels. */
    private static final int LABEL_W = 70;
    private static final int ROW = 14;

    private enum Tab {
        CONNECTIONS("fieldframe.gui.connections", WorkshopArt.TAB_ROUTING),
        SIGNALS("fieldframe.gui.signals", WorkshopArt.TAB_REDSTONE),
        SETTINGS("fieldframe.gui.settings", WorkshopArt.TAB_SETTINGS),
        BAYS("fieldframe.gui.bays_short", WorkshopArt.TAB_BAYS);

        final String key;
        final int colour;

        Tab(String key, int colour) {
            this.key = key;
            this.colour = colour;
        }

        String tip() {
            return "fieldframe.gui.tab_tip." + name().toLowerCase(Locale.ROOT);
        }
    }

    private final BlockPos pos;
    private int face;
    private FfData data;
    private Tab tab = Tab.CONNECTIONS;
    private int scroll;
    private int contentEnd;
    private int x0, y0, w, h;

    /** Everything this screen draws is laid out by {@link #rebuild()} into these lists, then drawn from them. */
    private final List<Hit> hits = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<Picker> pickers = new ArrayList<>();
    private final List<Btn> buttons = new ArrayList<>();
    private final List<Icon> icons = new ArrayList<>();
    private final List<Object[]> textBoxes = new ArrayList<>();
    private Dropdown dropdown;
    /** The side picked here, kept until a snapshot for it arrives. */
    private final SidePick pick = new SidePick();

    private record Hit(int x, int y, int w, int h, Runnable click, List<Component> tooltip) {
        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Label(int x, int y, String text, int colour, boolean shadow) {
    }

    private record Picker(int x, int y, int w, int chip, String text) {
    }

    /** A drawn button; glyph 0 is text, the others are the header's drawn icons. */
    private record Btn(int x, int y, int w, int h, String text, int colour, int glyph) {
    }

    private record Icon(ItemStack stack, int x, int y, String count) {
    }

    private record Option(String text, int colour, int value) {
    }

    private record Dropdown(int x, int y, int w, List<Option> options, IntConsumer pick) {
        static final int ROW = 11;

        int height() {
            return options.size() * ROW + 2;
        }
    }

    private static final int GLYPH_NONE = 0, GLYPH_HELP = 1, GLYPH_PAUSE = 2, GLYPH_PLAY = 3, GLYPH_NOTE = 4, GLYPH_NOTE_OFF = 5, GLYPH_LANES = 6;

    public ConfiguratorScreen(BlockPos pos, int face, FfData data) {
        super(Component.translatable("fieldframe.gui.machine"));
        this.pos = pos;
        this.face = face;
        this.data = data;
        pick.picked(face, System.currentTimeMillis());
    }

    /** Opens on the Signals tab (automated client check). */
    public ConfiguratorScreen showAdvanced() {
        tab = Tab.SIGNALS;
        return this;
    }

    /** Opens on a tab by name: connections, signals, settings or bays (automated client check). */
    public ConfiguratorScreen showTab(String name) {
        tab = Tab.valueOf(name.toUpperCase(Locale.ROOT));
        scroll = 0;
        if (minecraft != null) {
            rebuild();
        }
        return this;
    }

    public BlockPos pos() {
        return pos;
    }

    public void update(int face, FfData data) {
        String before = sideModule();
        this.data = data;
        this.face = pick.settle(face, System.currentTimeMillis());
        if (!before.equals(sideModule())) {
            dropdown = null; // its choices belong to the side or module it opened on
        }
        rebuild();
    }

    /** The shown side and its module: an open list or a half-typed setting only carries over while this stays the same. */
    private String sideModule() {
        FfData fd = faceData();
        return face + " " + (fd == null ? "" : fd.getString("module", ""));
    }

    @Override
    protected void init() {
        if (childOpen) {
            // back from a filter, pattern or program editor: opening it closed the live view on the server
            childOpen = false;
            pick.picked(face, System.currentTimeMillis());
            FfNetwork.Action.send(pos, revision(), "select_face", face, "", 0, null);
        }
        rebuild();
    }

    @Override
    public void removed() {
        if (minecraft != null && minecraft.getConnection() != null) {
            FfNetwork.Close.send();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private long revision() {
        return data.getLong("revision", 0);
    }

    private FfData faceData(LocalFace f) {
        return data.getData("faces").getDataOrNull(f.key());
    }

    private FfData faceData() {
        return faceData(LocalFace.ALL[face]);
    }

    private void select(int f) {
        FfNetwork.Action.send(pos, revision(), "select_face", f, "", 0, null);
        pick.picked(f, System.currentTimeMillis());
        this.face = f;
        dropdown = null;
        scroll = 0;
        rebuild();
    }

    private void selectTab(Tab t) {
        tab = t;
        dropdown = null;
        scroll = 0;
        rebuild();
    }

    // ------------------------------------------------------------------ names

    static String sideName(LocalFace f) {
        return I18n.get("fieldframe.face." + f.key());
    }

    static String laneName(int i) {
        return I18n.get("fieldframe.lane." + i);
    }

    static String tankName(int i) {
        return I18n.get("fieldframe.tank." + i);
    }

    static String roleName(String key, String kind) {
        String k = "fieldframe.binding." + key;
        if (has(k)) {
            return I18n.get(k);
        }
        return key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1).replace('_', ' ');
    }

    static String moduleName(FfData fd) {
        return fd == null ? I18n.get("fieldframe.gui.empty") : I18n.get(fd.getString("name", fd.getString("module", "?")));
    }

    static ItemStack stackOf(String id) {
        Identifier rl = Identifier.tryParse(id);
        var item = rl == null ? null : BuiltInRegistries.ITEM.getValue(rl);
        return item == null || item == Items.AIR ? Schematic.safeStack(Items.BARRIER) : Schematic.safeStack(item);
    }

    /** An item's display name, or a tidy form of its id when the game cannot name it (never throws). */
    static String itemName(String id) {
        try {
            ItemStack st = stackOf(id);
            if (!st.isEmpty() && !st.is(Items.BARRIER)) {
                return st.getHoverName().getString();
            }
        } catch (RuntimeException e) {
            // fall through to the id
        }
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    static String fluidName(String id) {
        Identifier rl = Identifier.tryParse(id);
        if (rl == null) {
            return id;
        }
        var fluid = BuiltInRegistries.FLUID.getValue(rl);
        try {
            return fluid == null ? id : fluid.getFluidType().getDescription().getString();
        } catch (RuntimeException e) {
            return id;
        }
    }

    private static ItemStack moduleStack(FfData fd) {
        FfId id = fd == null ? null : FfId.tryParse(fd.getString("module", ""));
        var item = id == null ? null : FfContent.moduleItem(id);
        return item == null ? Schematic.safeStack(Items.BARRIER) : Schematic.safeStack(item);
    }

    /** Contents of a storage lane, merged by item: id -> count, in first-seen order. */
    private Map<String, Long> laneContents(int lane) {
        Map<String, Long> out = new LinkedHashMap<>();
        List<Object> lanes = data.getList("lanes");
        if (lane >= 0 && lane < lanes.size() && lanes.get(lane) instanceof FfData ld) {
            for (Object o : ld.getList("items")) {
                if (o instanceof FfData it) {
                    out.merge(it.getString("id", "minecraft:air"), (long) it.getInt("count", 0), Long::sum);
                }
            }
        }
        return out;
    }

    private String laneSummary(int lane) {
        Map<String, Long> c = laneContents(lane);
        if (c.isEmpty()) {
            return I18n.get("fieldframe.gui.empty");
        }
        var first = c.entrySet().iterator().next();
        String s = I18n.get("fieldframe.gui.lane_items", itemName(first.getKey()), first.getValue());
        return c.size() > 1 ? s + " " + I18n.get("fieldframe.gui.lane_more", c.size() - 1) : s;
    }

    private String tankSummary(int tank) {
        List<Object> tanks = data.getList("tanks");
        if (tank < 0 || tank >= tanks.size() || !(tanks.get(tank) instanceof FfData td) || td.getLong("amount", 0) <= 0) {
            return I18n.get("fieldframe.gui.tank_empty");
        }
        return I18n.get("fieldframe.gui.tank_amount", String.format("%,d", td.getLong("amount", 0)), fluidName(td.getString("fluid", "?")));
    }

    /** "Heater (Takes from)" for every module connected to this storage (kind ITEM_LANE) or tank (FLUID_LANE). */
    private List<String> usedBy(String kind, int index) {
        List<String> out = new ArrayList<>();
        for (LocalFace f : LocalFace.ALL) {
            FfData fd = faceData(f);
            if (fd == null) {
                continue;
            }
            for (Object o : fd.getList("bindings")) {
                if (o instanceof FfData b && kind.equals(b.getString("kind", "")) && b.getInt("index", -1) == index) {
                    out.add(moduleName(fd) + " (" + roleName(b.getString("key", ""), kind).toLowerCase(Locale.ROOT) + ")");
                }
            }
        }
        return out;
    }

    private String targetText(String kind, int index) {
        return targetText(kind, index, "");
    }

    private String targetText(String kind, int index, String key) {
        if (index < 0) {
            return I18n.get(kind.startsWith("SIGNAL") ? ("enable".equals(key) ? "fieldframe.gui.always_on" : "fieldframe.gui.no_signal")
                    : "fieldframe.gui.not_connected");
        }
        return switch (kind) {
            case "ITEM_LANE" -> laneName(index) + " — " + laneSummary(index);
            case "FLUID_LANE" -> tankName(index) + " — " + tankSummary(index);
            default -> I18n.get("fieldframe.gui.signal_n", index + 1);
        };
    }

    private static int targetColour(String kind, int index) {
        if (index >= 0 && kind.startsWith("SIGNAL")) {
            return 0xFFC03028;
        }
        return index >= 0 && index < 3 && (kind.equals("ITEM_LANE") || kind.equals("FLUID_LANE")) ? LANE_COLOURS[index] : Schematic.STEEL;
    }

    static String comparatorText(String source) {
        if (source.startsWith("storage_")) {
            return laneName(source.charAt(8) - '0');
        }
        if (source.startsWith("tank_")) {
            return tankName(source.charAt(5) - '0');
        }
        return I18n.get(source.equals("energy") ? "fieldframe.gui.comparator.energy" : "fieldframe.gui.comparator.off");
    }

    static int comparatorColour(String source) {
        if (source.startsWith("storage_")) {
            return LANE_COLOURS[source.charAt(8) - '0'];
        }
        if (source.startsWith("tank_")) {
            return LANE_COLOURS[source.charAt(5) - '0'];
        }
        return Schematic.STEEL;
    }

    /** The module's one-paragraph description, or null when it has none. */
    private static String moduleDesc(FfData fd) {
        FfId id = FfId.tryParse(fd.getString("module", ""));
        String key = id == null ? "" : "module." + id.namespace() + "." + id.path() + ".desc";
        return id != null && has(key) ? I18n.get(key) : null;
    }

    /** The status in words: what is happening, then what to do about it (empty when nothing). */
    private static String[] statusWords(FfData fd) {
        String code = fd.getString("status", "IDLE").toLowerCase(Locale.ROOT);
        Object[] args = strings(fd.getList("args")).stream().map(ConfiguratorScreen::prettyArg).toArray();
        String key = "fieldframe.status." + code;
        String explain = has(key) ? I18n.get(key, args) : code;
        String fix = has(key + ".fix") ? I18n.get(key + ".fix", args) : "";
        return new String[]{explain, fix};
    }

    private static int statusColour(String severity) {
        return switch (severity) {
            case "WORKING" -> WorkshopArt.OK;
            case "BLOCKED" -> WorkshopArt.WARN;
            case "FAULT" -> WorkshopArt.BAD;
            default -> WorkshopArt.SUB;
        };
    }

    // ------------------------------------------------------------------ layout

    private int rightX() {
        return x0 + LEFT_W + 14;
    }

    private int rightW() {
        return w - LEFT_W - 22;
    }

    /** The right card's inside, where tab content scrolls. */
    private int bodyTop() {
        return y0 + 39;
    }

    private int bodyBottom() {
        return y0 + h - 29;
    }

    private boolean shown(int y, int hh) {
        return y >= bodyTop() && y + hh <= bodyBottom();
    }

    // A text setting being typed in survives the snapshot rebuilds (every half second): its text and focus carry over.
    private String keepBoxKey;
    private String keepBoxValue;
    private String keepBoxSide;
    private int keepBoxCursor;
    private int keepBoxMark;
    // Set while a filter, pattern or program editor is open over this screen; on return the screen subscribes again.
    private boolean childOpen;

    private void rebuild() {
        layout();
        int max = Math.max(0, contentEnd + scroll - bodyBottom());
        if (scroll > max) {
            scroll = max;
            layout();
        }
    }

    private void layout() {
        keepBoxKey = null;
        for (Object[] tb : textBoxes) {
            EditBox b = (EditBox) tb[0];
            if (b.isFocused()) {
                keepBoxKey = (String) tb[1];
                keepBoxValue = b.getValue();
                keepBoxCursor = b.getCursorPosition();
                // the selection's other end: the box only tells the selected text, which lies right after or before the cursor
                String marked = b.getHighlighted();
                keepBoxMark = keepBoxCursor + (keepBoxValue.startsWith(marked, keepBoxCursor) ? marked.length() : -marked.length());
                keepBoxSide = (String) tb[2]; // the side it was typed on: the shown side may have changed already
            }
        }
        if (getFocused() instanceof EditBox) {
            setFocused(null);
        }
        clearWidgets();
        hits.clear();
        labels.clear();
        pickers.clear();
        buttons.clear();
        icons.clear();
        textBoxes.clear();
        w = Math.min(MAX_W, width - 8);
        h = Math.min(MAX_H, height - 8);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2;
        int titleRoom = buildHeader();
        buildTitle(titleRoom);
        buildChassis();
        buildStorage();
        buildTabs();
        int y = bodyTop() + 2 - scroll;
        switch (tab) {
            case CONNECTIONS -> y = buildConnections(y);
            case SIGNALS -> y = buildSignals(y);
            case SETTINGS -> y = buildSettings(y);
            case BAYS -> y = buildBays(y);
        }
        contentEnd = y;
        buildBottom();
    }

    /** Sound, pause, manual (and a Field Kit's lanes) buttons, then the power gauge; returns the room left for the title. */
    private int buildHeader() {
        int bx = x0 + w - 8 - 14;
        button(bx, y0 + 4, 14, 14, "", WorkshopArt.TAB_OFF_HI, GLYPH_HELP, this::openHelp, List.of(Component.translatable("fieldframe.gui.help")));
        bx -= 16;
        boolean paused = data.getBool("paused", false);
        button(bx, y0 + 4, 14, 14, "", WorkshopArt.TAB_OFF_HI, paused ? GLYPH_PLAY : GLYPH_PAUSE, this::togglePause,
                List.of(Component.translatable(paused ? "fieldframe.gui.resume_machine" : "fieldframe.gui.pause_machine")));
        bx -= 16;
        boolean quiet = data.getBool("quiet", false);
        button(bx, y0 + 4, 14, 14, "", WorkshopArt.TAB_OFF_HI, quiet ? GLYPH_NOTE_OFF : GLYPH_NOTE,
                () -> FfNetwork.Action.send(pos, revision(), "set_quiet", face, "", quiet ? 0 : 1, null),
                List.of(Component.translatable(quiet ? "fieldframe.gui.sounds_off" : "fieldframe.gui.sounds_on")));
        if (data.getBool("field_kit", false)) {
            // A Field Kit has no Lane Access Panel: its lanes open from here.
            bx -= 16;
            button(bx, y0 + 4, 14, 14, "", WorkshopArt.TAB_OFF_HI, GLYPH_LANES,
                    () -> FfNetwork.Action.send(pos, revision(), "open_lanes", face, "", 0, null), List.of(Component.translatable("fieldframe.gui.kit_lanes")));
        }
        long e = data.getLong("energy", 0);
        long cap = Math.max(1, data.getLong("energyCap", 1));
        String rf = String.format("%,d / %,d RF", e, cap);
        int right = bx - 4;
        // the numbers are the first thing to go on a narrow screen; the gauge's tooltip still has them
        if (right - font.width(rf) - 82 - x0 >= 120) {
            labels.add(new Label(right - font.width(rf), y0 + 7, rf, WorkshopArt.SUB, false));
            right -= font.width(rf) + 6;
        }
        gaugeX = right - 56;
        hits.add(new Hit(gaugeX - 1, y0 + 5, 58, 11, null, List.of(Component.translatable("fieldframe.gui.power"),
                Component.literal(rf).withStyle(ChatFormatting.GRAY))));
        return gaugeX - 20 - (x0 + 8);
    }

    private int gaugeX;

    /** "Machine", its tier, and whether it is bolted to other chassis; what does not fit is in the title's tooltip. */
    private void buildTitle(int room) {
        String title = this.title.getString();
        List<Component> tip = new ArrayList<>();
        tip.add(Component.literal(title));
        int x = x0 + 8;
        labels.add(new Label(x, y0 + 7, TextFit.fit(title, room, font::width), WorkshopArt.TITLE, false));
        x += font.width(title) + 6;
        boolean cut = font.width(title) > room;
        int tierLevel = data.getInt("tier_level", 0);
        if (tierLevel > 0) {
            FfId tid = FfId.tryParse(data.getString("tier", ""));
            String tier = I18n.get("fieldframe.gui.tier", tid == null ? "?" : I18n.get("tier." + tid.namespace() + "." + tid.path()));
            tip.add(Component.literal(tier).withStyle(ChatFormatting.AQUA));
            int left = x0 + 8 + room - x;
            if (left > 20) {
                String fit = TextFit.fit(tier, left, font::width);
                labels.add(new Label(x, y0 + 7, fit, WorkshopArt.SUB, false));
                cut |= !fit.equals(tier);
            } else {
                cut = true;
            }
        }
        int parts = data.getInt("bolt_parts", 1);
        boolean waiting = data.getBool("bolt_waiting", false);
        if (parts > 1 || waiting) {
            String bolt = waiting ? I18n.get("fieldframe.gui.bolt_waiting") : I18n.get("fieldframe.gui.bolted", parts);
            String fit = TextFit.fit(bolt, LEFT_W, font::width);
            labels.add(new Label(x0 + 8, y0 + h - 12, fit, waiting ? WorkshopArt.WARN : 0xFF6FD3E0, false));
            if (!fit.equals(bolt)) {
                hits.add(new Hit(x0 + 8, y0 + h - 13, LEFT_W, 10, null, List.of(Component.literal(bolt))));
            }
        }
        if (cut) {
            hits.add(new Hit(x0 + 8, y0 + 6, room, 10, null, tip));
        }
    }

    /** Chassis net: top above front; left, front, right and back across; bottom below (as on the machine screen). */
    private static final int[][] NET = {{1, 0}, {1, 2}, {1, 1}, {3, 1}, {0, 1}, {2, 1}};

    private static int netIndex(LocalFace f) {
        return switch (f) {
            case TOP -> 0;
            case BOTTOM -> 1;
            case FRONT -> 2;
            case BACK -> 3;
            case LEFT -> 4;
            case RIGHT -> 5;
        };
    }

    private int netCellX(LocalFace f) {
        return x0 + 7 + (LEFT_W - 88) / 2 + NET[netIndex(f)][0] * 22 + 2;
    }

    private int netCellY(LocalFace f) {
        return y0 + 41 + NET[netIndex(f)][1] * 22 + 2;
    }

    private void buildChassis() {
        icons.add(new Icon(new ItemStack(FfContent.CHASSIS_ITEM.get()), x0 + 11, y0 + 23, null));
        labels.add(new Label(x0 + 30, y0 + 27, TextFit.fit(I18n.get("fieldframe.ws.tab.chassis"), LEFT_W - 28, font::width), WorkshopArt.HEAD, true));
        Orientation o = new Orientation(WorldDir.valueOf(data.getString("front", "NORTH")));
        for (LocalFace f : LocalFace.ALL) {
            FfData fd = faceData(f);
            int cx = netCellX(f), cy = netCellY(f);
            if (fd != null) {
                icons.add(new Icon(moduleStack(fd), cx + 1, cy + 1, null));
            }
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(sideName(f) + " — " + moduleName(fd)));
            tip.add(Component.translatable("fieldframe.gui.faces_dir", o.toWorld(f).name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
            if (f.ordinal() != face) {
                tip.add(Component.translatable("fieldframe.gui.choose").withStyle(ChatFormatting.DARK_AQUA));
            }
            hits.add(new Hit(cx - 1, cy - 1, 20, 20, () -> select(f.ordinal()), tip));
        }
        LocalFace sel = LocalFace.ALL[face];
        String line = I18n.get("fieldframe.gui.side_module", sideName(sel), moduleName(faceData()));
        String fit = TextFit.fit(line, LEFT_W - 12, font::width);
        labels.add(new Label(x0 + 13, y0 + 108, fit, WorkshopArt.TITLE, false));
        if (!fit.equals(line)) {
            hits.add(new Hit(x0 + 13, y0 + 107, LEFT_W - 12, 10, null, List.of(Component.literal(line))));
        }
    }

    private void buildStorage() {
        int x = x0 + 9;
        labels.add(new Label(x0 + 8, y0 + 125, I18n.get("fieldframe.gui.storage"), WorkshopArt.HEAD, false));
        int cells = (LEFT_W - 2 - 42) / 18;
        for (int l = 0; l < 3; l++) {
            int ly = y0 + 137 + l * 22;
            labels.add(new Label(x, ly + 5, TextFit.fit(I18n.get("fieldframe.colour." + l), 38, font::width), LANE_COLOURS[l], false));
            int cx = x + 40;
            Map<String, Long> c = laneContents(l);
            int k = 0;
            for (var e : c.entrySet()) {
                if (k == cells - 1 && c.size() > cells) {
                    String more = "+" + (c.size() - k);
                    labels.add(new Label(cx + k * 18 + (16 - font.width(more)) / 2, ly + 5, more, WorkshopArt.DIM, false));
                    break;
                }
                ItemStack st = stackOf(e.getKey());
                icons.add(new Icon(st.copyWithCount((int) Math.min(99, Math.max(1, e.getValue()))), cx + k * 18, ly,
                        e.getValue() > 99 ? "99+" : null));
                k++;
            }
            if (c.isEmpty()) {
                labels.add(new Label(cx + 4, ly + 5, I18n.get("fieldframe.gui.empty"), WorkshopArt.SUB, false));
            }
            List<Component> tip = new ArrayList<>();
            tip.add(coloured(laneName(l), LANE_COLOURS[l]));
            if (c.isEmpty()) {
                tip.add(Component.translatable("fieldframe.gui.empty").withStyle(ChatFormatting.GRAY));
            }
            int n = 0;
            for (var e : c.entrySet()) {
                if (n++ >= 8) {
                    tip.add(Component.literal("…").withStyle(ChatFormatting.GRAY));
                    break;
                }
                tip.add(Component.literal(itemName(e.getKey()) + " ×" + e.getValue()).withStyle(ChatFormatting.GRAY));
            }
            tip.add(usedByLine("ITEM_LANE", l));
            hits.add(new Hit(x, ly - 2, LEFT_W - 2, 20, null, tip));
        }
        labels.add(new Label(x0 + 8, y0 + 207, I18n.get("fieldframe.gui.tanks"), WorkshopArt.HEAD, false));
        for (int t = 0; t < 3; t++) {
            List<Component> tip = new ArrayList<>();
            tip.add(coloured(tankName(t), LANE_COLOURS[t]));
            tip.add(Component.literal(tankSummary(t)).withStyle(ChatFormatting.GRAY));
            tip.add(usedByLine("FLUID_LANE", t));
            hits.add(new Hit(tankX(t) - 2, y0 + 207, 28, 10, null, tip));
        }
    }

    private int tankX(int t) {
        return x0 + 44 + t * 32;
    }

    private Component usedByLine(String kind, int index) {
        List<String> users = usedBy(kind, index);
        return (users.isEmpty() ? Component.translatable("fieldframe.gui.used_by_none")
                : Component.translatable("fieldframe.gui.used_by", String.join(", ", users))).withStyle(ChatFormatting.DARK_AQUA);
    }

    /** Tab widths: each name plus padding, all shortened evenly when the strip would not fit. */
    private int[] tabWidths() {
        Tab[] all = Tab.values();
        int[] tw = new int[all.length];
        int total = 0;
        for (int i = 0; i < all.length; i++) {
            tw[i] = font.width(I18n.get(all[i].key)) + 12;
            total += tw[i] + 2;
        }
        if (total - 2 > rightW()) {
            int each = (rightW() - 2 * (all.length - 1)) / all.length;
            for (int i = 0; i < all.length; i++) {
                tw[i] = Math.min(tw[i], each);
            }
        }
        return tw;
    }

    private void buildTabs() {
        int[] tw = tabWidths();
        int tx = rightX();
        for (Tab t : Tab.values()) {
            int width = tw[t.ordinal()];
            String name = I18n.get(t.key);
            String fit = TextFit.fit(name, width - 8, font::width);
            boolean on = t == tab;
            labels.add(new Label(tx + (width - font.width(fit)) / 2, on ? y0 + 24 : y0 + 25, fit, on ? WorkshopArt.HEAD : WorkshopArt.shade(WorkshopArt.WHITE, 0.75), true));
            List<Component> tip = new ArrayList<>();
            if (!fit.equals(name)) {
                tip.add(Component.literal(name));
            }
            tip.add(Component.translatable(t.tip()).withStyle(ChatFormatting.GRAY));
            hits.add(new Hit(tx, on ? y0 + 20 : y0 + 22, width, on ? 16 : 14, on ? null : () -> selectTab(t), tip));
            tx += width + 2;
        }
    }

    private void buildBottom() {
        int by = y0 + h - 21;
        int rx = rightX(), rw = rightW();
        int closeW = Math.min(60, (rw - 8) / 3);
        int helpW = Math.min(78, (rw - 8) / 3);
        int removeW = Math.min(60, (rw - 8) / 3);
        button(rx, by, helpW, 14, I18n.get("fieldframe.gui.how_it_works"), 0xFF2E5878, GLYPH_NONE, this::openHelp,
                List.of(Component.translatable("fieldframe.gui.help")));
        if (faceData() != null) { // a module whose mod is gone can be taken out too
            button(rx + helpW + 4, by, removeW, 14, I18n.get("fieldframe.gui.remove_module"), 0xFF8A3A30, GLYPH_NONE,
                    () -> FfNetwork.Action.send(pos, revision(), "remove_module", face, "", 0, null),
                    List.of(Component.translatable("fieldframe.gui.remove_module"),
                            Component.translatable("fieldframe.gui.remove_module.tip").withStyle(ChatFormatting.GRAY)));
        }
        button(rx + rw - closeW, by, closeW, 14, I18n.get("fieldframe.gui.close"), WorkshopArt.TAB_OFF_HI, GLYPH_NONE, this::onClose, List.of());
    }

    // ------------------------------------------------------------------ tabs

    private int buildConnections(int y) {
        int ix = rightX() + 7, iw = rightW() - 14;
        LocalFace f = LocalFace.ALL[face];
        FfData fd = faceData();
        if (fd == null) {
            y = textBlock(I18n.get("fieldframe.gui.side_empty_title", sideName(f).toLowerCase(Locale.ROOT)), ix, y, iw, WorkshopArt.HEAD);
            y = textBlock(I18n.get("fieldframe.gui.side_empty_hint"), ix, y + 3, iw, WorkshopArt.DIM);
            return textBlock(I18n.get("fieldframe.gui.storage_hint"), ix, y + 3, iw, WorkshopArt.DIM);
        }
        if (fd.getBool("missing", false)) {
            return textBlock(I18n.get("fieldframe.gui.missing_hint", fd.getString("module", "?")), ix, y, iw, WorkshopArt.BAD);
        }
        // name and side
        String side = I18n.get("fieldframe.ws.side", sideName(f));
        String name = moduleName(fd);
        int nameRoom = iw - font.width(side) - 6;
        String nameFit = TextFit.fit(name, nameRoom, font::width);
        if (shown(y, 9)) {
            labels.add(new Label(ix, y, nameFit, WorkshopArt.TITLE, false));
            labels.add(new Label(ix + iw - font.width(side), y, side, WorkshopArt.SUB, false));
            if (!nameFit.equals(name)) {
                hits.add(new Hit(ix, y - 1, nameRoom, 10, null, List.of(Component.literal(name))));
            }
        }
        y += 12;
        // description: two lines, dots and a tooltip when longer
        String desc = moduleDesc(fd);
        if (desc != null) {
            List<String> lines = TextFit.wrap(desc, iw, 2, font::width);
            for (int i = 0; i < lines.size(); i++) {
                if (shown(y + i * 9, 9)) {
                    labels.add(new Label(ix, y + i * 9, lines.get(i), WorkshopArt.DIM, false));
                }
            }
            if (TextFit.cut(desc, iw, 2, font::width) && shown(y, 9)) {
                hits.add(new Hit(ix, y - 1, iw, lines.size() * 9 + 1, null, wrapTip(desc, WorkshopArt.WHITE)));
            }
            y += lines.size() * 9 + 4;
        }
        // status strip: the real progress arrow, what is happening, then what to do about it (or progress and power)
        String severity = fd.getString("severity", "IDLE");
        int sc = statusColour(severity);
        String[] words = statusWords(fd);
        double p = fd.getDouble("progress", -1);
        long used = fd.getLong("rfUsed", 0), made = fd.getLong("rfMade", 0);
        String meter = (p >= 0 ? I18n.get("fieldframe.gui.progress", Math.round(p * 100)) : "");
        if (used > 0 || made > 0) {
            meter = (meter.isEmpty() ? "" : meter + "   ") + (made > 0 ? I18n.get("fieldframe.gui.rf_make", made) : I18n.get("fieldframe.gui.rf_use", used));
        }
        String second = words[1].isEmpty() ? meter : words[1];
        if (shown(y, 20)) {
            strip = new int[]{ix + 1, y, iw - 2, p < 0 ? 0 : (int) Math.round(Math.min(1, p) * 24), sc};
            String a = TextFit.fit(words[0], iw - 38, font::width);
            String b = TextFit.fit(second, iw - 38, font::width);
            labels.add(new Label(ix + 35, y + 2, a, sc, false));
            labels.add(new Label(ix + 35, y + 11, b, WorkshopArt.SUB, false));
            if (!a.equals(words[0]) || !b.equals(second) || (!words[1].isEmpty() && !meter.isEmpty())) {
                List<Component> tip = new ArrayList<>(wrapTip(words[0], sc));
                if (!words[1].isEmpty()) {
                    tip.addAll(wrapTip(words[1], WorkshopArt.SUB));
                }
                if (!meter.isEmpty()) {
                    tip.add(Component.literal(meter).withStyle(ChatFormatting.GRAY));
                }
                hits.add(new Hit(ix + 1, y, iw - 2, 20, null, tip));
            }
        }
        y += 26;
        // connections (storages and tanks)
        for (Object o : fd.getList("bindings")) {
            if (o instanceof FfData b && !b.getString("kind", "").startsWith("SIGNAL")) {
                bindingRow(b, ix, y, iw);
                y += ROW;
            }
        }
        // What can it make? Opens JEI on this processor's recipes (only with JEI installed).
        FfId moduleId = FfId.tryParse(fd.getString("module", ""));
        var def = moduleId == null ? null : dev.fieldframe.api.FieldframeRegistry.module(moduleId);
        if (def != null && def.processFamily() != null && jeiHas(def.processFamily())) {
            FfId family = def.processFamily();
            y += 2;
            if (shown(y, 14)) {
                int bw = Math.min(iw, font.width(I18n.get("fieldframe.gui.recipes")) + 16);
                button(ix + iw - bw, y, bw, 14, I18n.get("fieldframe.gui.recipes"), 0xFF4E4466, GLYPH_NONE, () -> jeiShow(family),
                        List.of(Component.translatable("fieldframe.gui.recipes.tip")));
            }
            y += 16;
        }
        // recent activity, as much as fits under the rest (all of it is on the Bays tab)
        int room = (bodyBottom() - (y + 6 + 11)) / 9;
        if (scroll == 0 && room >= 2 && !data.getList("trace").isEmpty()) {
            y = trace(ix, y + 6, iw, room, false);
        }
        return y;
    }

    private int[] strip;

    private int buildSignals(int y) {
        int ix = rightX() + 7, iw = rightW() - 14;
        FfData fd = faceData();
        boolean any = false;
        if (fd != null && !fd.getBool("missing", false)) {
            for (Object o : fd.getList("bindings")) {
                if (o instanceof FfData b && b.getString("kind", "").startsWith("SIGNAL")) {
                    bindingRow(b, ix, y, iw);
                    y += ROW;
                    any = true;
                }
            }
        }
        if (!any) {
            y = textBlock(I18n.get(fd == null ? "fieldframe.gui.side_empty_title" : "fieldframe.ws.no_signals",
                    sideName(LocalFace.ALL[face]).toLowerCase(Locale.ROOT)), ix, y, iw, WorkshopArt.DIM);
        }
        y += 6;
        // whole machine: what a comparator reads
        if (shown(y, 9)) {
            labels.add(new Label(ix, y, I18n.get("fieldframe.gui.whole_machine"), WorkshopArt.HEAD, false));
        }
        y += 11;
        String current = data.getString("comparator", dev.fieldframe.core.chassis.ChassisCore.DEFAULT_COMPARATOR);
        List<Option> options = new ArrayList<>();
        List<String> sources = dev.fieldframe.core.chassis.ChassisCore.COMPARATOR_SOURCES;
        for (int i = 0; i < sources.size(); i++) {
            options.add(new Option(comparatorText(sources.get(i)), comparatorColour(sources.get(i)), i));
        }
        controlRow(I18n.get("fieldframe.gui.comparator"), ix, y, iw);
        picker(ix + LABEL_W, y, iw - LABEL_W, comparatorColour(current), comparatorText(current), options,
                v -> FfNetwork.Action.send(pos, revision(), "set_comparator", face, "", v, null),
                List.of(Component.translatable("fieldframe.gui.comparator"),
                        Component.translatable("fieldframe.gui.comparator.tip").withStyle(ChatFormatting.GRAY)));
        return y + ROW;
    }

    private int buildSettings(int y) {
        int ix = rightX() + 7, iw = rightW() - 14;
        FfData fd = faceData();
        if (fd == null || fd.getBool("missing", false)) {
            return textBlock(I18n.get("fieldframe.gui.no_settings"), ix, y, iw, WorkshopArt.DIM);
        }
        boolean any = false;
        for (Object o : fd.getList("config")) {
            if (o instanceof FfData c) {
                configRow(c, fd, ix, y, iw);
                y += ROW;
                any = true;
            }
        }
        if (!any) {
            y = textBlock(I18n.get("fieldframe.gui.no_settings"), ix, y, iw, WorkshopArt.DIM);
        }
        List<Object> tun = fd.getList("tunables");
        if (!tun.isEmpty()) {
            y += 6;
            if (shown(y, 9)) {
                labels.add(new Label(ix, y, I18n.get("fieldframe.gui.speed_settings"), WorkshopArt.HEAD, false));
            }
            y += 11;
            for (Object o : tun) {
                if (o instanceof FfData t) {
                    String line = t.getString("key", "").replace('_', ' ') + "  " + trim(t.getDouble("value", 0)) + t.getString("unit", "");
                    String fit = TextFit.fit(line, iw, font::width);
                    if (shown(y, 9)) {
                        labels.add(new Label(ix, y, fit, WorkshopArt.DIM, false));
                        if (!fit.equals(line)) {
                            hits.add(new Hit(ix, y - 1, iw, 10, null, List.of(Component.literal(line))));
                        }
                    }
                    y += 9;
                }
            }
        }
        return y;
    }

    private int buildBays(int y) {
        int ix = rightX() + 7, iw = rightW() - 14;
        List<Object> ups = data.getList("upgrades");
        int perRow = Math.max(1, (iw + 4) / 20);
        for (int i = 0; i < ups.size(); i++) {
            int bx = ix + 1 + (i % perRow) * 20, by = y + 1 + (i / perRow) * 20;
            if (!shown(by - 1, 18)) {
                continue;
            }
            bays.add(new int[]{bx, by});
            String id = String.valueOf(ups.get(i));
            FfId fid = id.isEmpty() ? null : FfId.tryParse(id);
            if (fid == null) {
                hits.add(new Hit(bx - 1, by - 1, 18, 18, null, List.of(Component.translatable("fieldframe.ws.bay_empty"))));
                continue;
            }
            var item = FfContent.upgradeItem(fid);
            if (item != null) {
                icons.add(new Icon(new ItemStack(item), bx, by, null));
            }
            int bay = i;
            String name = I18n.get("upgrade." + fid.namespace() + "." + fid.path());
            hits.add(new Hit(bx - 1, by - 1, 18, 18, () -> FfNetwork.Action.send(pos, revision(), "remove_upgrade", face, "", bay, null),
                    List.of(Component.literal(name), Component.translatable("fieldframe.ws.click_remove").withStyle(ChatFormatting.DARK_AQUA))));
        }
        if (!ups.isEmpty()) {
            y += ((ups.size() + perRow - 1) / perRow) * 20 + 2;
        }
        double oc = data.getDouble("overclock", 0);
        String effect = ups.isEmpty() ? I18n.get("fieldframe.ws.no_bays")
                : oc > 0 ? I18n.get("fieldframe.ws.overclock", String.format(Locale.ROOT, "%.1f", 1 + oc), Math.round(data.getDouble("heat", 0)))
                : I18n.get("fieldframe.ws.bays_hint");
        y = textBlock(effect, ix, y, iw, data.getBool("overheated", false) ? WorkshopArt.BAD : WorkshopArt.DIM);
        return trace(ix, y + 6, iw, Integer.MAX_VALUE, true);
    }

    private final List<int[]> bays = new ArrayList<>();

    /** "Recent activity" and the newest trace lines that fit (all of them, scrolling, when {@code all}). */
    private int trace(int ix, int y, int iw, int room, boolean all) {
        List<Object> lines = data.getList("trace");
        if (shown(y, 9)) {
            labels.add(new Label(ix, y, I18n.get("fieldframe.gui.trace_toggle"), WorkshopArt.HEAD, false));
        }
        y += 11;
        if (lines.isEmpty()) {
            if (shown(y, 9)) {
                labels.add(new Label(ix, y, I18n.get("fieldframe.gui.trace_none"), WorkshopArt.SUB, false));
            }
            return y + 9;
        }
        int from = all ? 0 : Math.max(0, lines.size() - room);
        for (int i = from; i < lines.size(); i++) {
            String line = traceText(String.valueOf(lines.get(i)));
            String cut = TextFit.fit(line, iw, font::width);
            if (shown(y, 9)) {
                labels.add(new Label(ix, y, cut, 0xFFB8B8B8, false));
                if (!cut.equals(line)) {
                    hits.add(new Hit(ix, y - 1, iw, 9, null, wrapTip(line, WorkshopArt.WHITE)));
                }
            }
            y += 9;
        }
        return y;
    }

    /** Wrapped text inside the tab; returns the y under it. */
    private int textBlock(String text, int x, int y, int width, int colour) {
        for (String line : TextFit.wrap(text, width, font::width)) {
            if (shown(y, 9)) {
                labels.add(new Label(x, y, line, colour, false));
            }
            y += 9;
        }
        return y;
    }

    private List<Component> wrapTip(String text, int colour) {
        List<Component> out = new ArrayList<>();
        for (String l : TextFit.wrap(text, 220, font::width)) {
            if (!l.isEmpty()) {
                out.add(coloured(l, colour));
            }
        }
        return out;
    }

    /** A row's label, shortened with dots (full text in a tooltip) to leave room for its control. */
    private void controlRow(String label, int ix, int y, int iw) {
        if (!shown(y, 11)) {
            return;
        }
        String cut = TextFit.fit(label, LABEL_W - 4, font::width);
        labels.add(new Label(ix, y + 2, cut, WorkshopArt.DIM, false));
        if (!cut.equals(label)) {
            hits.add(new Hit(ix, y, LABEL_W - 4, 11, null, List.of(Component.literal(label))));
        }
    }

    /** "Takes from  [■ Orange storage — Raw Iron ×12]": the picker lists every storage with its contents. */
    private void bindingRow(FfData b, int ix, int y, int iw) {
        String key = b.getString("key", "");
        String kind = b.getString("kind", "ITEM_LANE");
        int idx = b.getInt("index", -1);
        boolean optional = b.getBool("optional", false);
        controlRow(roleName(key, kind), ix, y, iw);
        List<Option> options = new ArrayList<>();
        if (optional || kind.startsWith("SIGNAL")) {
            options.add(new Option(targetText(kind, -1, key), Schematic.STEEL, -1));
        }
        int max = kind.endsWith("LANE") ? 2 : dev.fieldframe.api.chassis.ChassisSpec.CHANNELS - 1;
        for (int i = 0; i <= max; i++) {
            options.add(new Option(targetText(kind, i), targetColour(kind, i), i));
        }
        picker(ix + LABEL_W, y, iw - LABEL_W, targetColour(kind, idx), targetText(kind, idx, key), options,
                v -> FfNetwork.Action.send(pos, revision(), "set_binding", face, key, v, null),
                List.of(Component.literal(roleName(key, kind)), Component.literal(targetText(kind, idx, key)).withStyle(ChatFormatting.GRAY)));
    }

    private void configRow(FfData c, FfData fd, int ix, int y, int iw) {
        String key = c.getString("key", "");
        String type = c.getString("type", "");
        String label = I18n.get("fieldframe.config." + key);
        controlRow(label, ix, y, iw);
        if (!shown(y, 12)) {
            return;
        }
        int cx = ix + LABEL_W;
        int cw = iw - LABEL_W;
        switch (type) {
            case "BOOL" -> {
                boolean v = c.getBool("value", false);
                button(cx, y, cw, 12, I18n.get(v ? "fieldframe.ws.on" : "fieldframe.ws.off"), v ? 0xFF3E6A3E : 0xFF4A4A4A, GLYPH_NONE,
                        () -> editConfig(cfg -> cfg.putBool(key, !v)), List.of(Component.literal(label)));
            }
            case "ENUM" -> {
                List<String> opts = strings(c.getList("options"));
                String v = c.getString("value", opts.isEmpty() ? "" : opts.get(0));
                List<Option> options = new ArrayList<>();
                for (int i = 0; i < opts.size(); i++) {
                    options.add(new Option(I18n.get("fieldframe.option." + opts.get(i)), Schematic.STEEL, i));
                }
                picker(cx, y, cw, Schematic.STEEL, I18n.get("fieldframe.option." + v), options,
                        i -> editConfig(cfg -> cfg.putString(key, opts.get(i))), List.of(Component.literal(label)));
            }
            case "INT" -> {
                long v = c.getLong("value", 0);
                long min = c.getLong("min", 0);
                long max = c.getLong("max", 0);
                button(cx, y, 12, 12, "-", 0xFF4E4466, GLYPH_NONE,
                        () -> editConfig(cfg -> cfg.putLong(key, Math.max(min, v - (shift() ? 10 : 1)))), List.of(Component.literal("Shift: -10")));
                button(cx + cw - 12, y, 12, 12, "+", 0xFF4E4466, GLYPH_NONE,
                        () -> editConfig(cfg -> cfg.putLong(key, Math.min(max, v + (shift() ? 10 : 1)))), List.of(Component.literal("Shift: +10")));
                String s = String.valueOf(v);
                labels.add(new Label(cx + cw / 2 - font.width(s) / 2, y + 2, s, WorkshopArt.WHITE, false));
            }
            case "ITEM_FILTER" -> {
                ItemFilter f = ItemFilter.fromData(c.getDataOrNull("value"));
                String desc = f.isAny() ? I18n.get("fieldframe.gui.filter_any") : f.entries().size() + " " + I18n.get("fieldframe.gui.filter_entries");
                button(cx, y, cw, 12, desc, 0xFF4E4466, GLYPH_NONE, () -> open(new FilterScreen(this, key, c.getDataOrNull("value"))),
                        List.of(Component.translatable("fieldframe.gui.filter_hint")));
            }
            case "TEXT" -> {
                String value = c.getString("value", "");
                if ("pattern".equals(key) && dev.fieldframe.core.modules.BuiltinModules.RECIPE_ASSEMBLER.toString().equals(fd.getString("module", ""))) {
                    button(cx, y, cw, 12, I18n.get("fieldframe.gui.edit_pattern"), 0xFF4E4466, GLYPH_NONE, () -> open(new PatternScreen(this, key, value)), List.of());
                    return;
                }
                if (c.getLong("max", 24) > 128) {
                    int limit = (int) c.getLong("max", 4096);
                    button(cx, y, cw, 12, I18n.get("fieldframe.gui.edit_program"), 0xFF4E4466, GLYPH_NONE,
                            () -> open(new ProgramEditorScreen(this, key, value, limit)), List.of());
                    return;
                }
                EditBox box = new EditBox(font, cx, y, cw, 12, Component.literal(label));
                box.setMaxLength((int) Math.max(1, c.getLong("max", 24)));
                box.setValue(value);
                addRenderableWidget(box);
                textBoxes.add(new Object[]{box, key, sideModule()});
                if (key.equals(keepBoxKey) && sideModule().equals(keepBoxSide)) {
                    box.setValue(keepBoxValue);
                    box.setCursorPosition(keepBoxCursor);
                    box.setHighlightPos(keepBoxMark);
                    setFocused(box);
                    box.setFocused(true);
                }
            }
            default -> {
            }
        }
    }

    private void button(int x, int y, int bw, int bh, String text, int colour, int glyph, Runnable click, List<Component> tip) {
        buttons.add(new Btn(x, y, bw, bh, TextFit.fit(text, bw - 4, font::width), colour, glyph));
        List<Component> t = tip;
        if (glyph == GLYPH_NONE && !TextFit.fit(text, bw - 4, font::width).equals(text)) {
            t = new ArrayList<>();
            t.add(Component.literal(text));
            t.addAll(tip);
        }
        hits.add(new Hit(x, y, bw, bh, click, t));
    }

    private void picker(int x, int y, int pw, int chip, String text, List<Option> options, IntConsumer pick, List<Component> tip) {
        if (!shown(y, 11)) {
            return;
        }
        pickers.add(new Picker(x, y, pw, chip, text));
        int listH = options.size() * Dropdown.ROW + 2;
        // a list that would run off the bottom of the screen opens upward instead
        int ddY = y + 11 + listH <= height - 2 ? y + 11 : Math.max(2, y - listH);
        Dropdown dd = new Dropdown(x, ddY, pw, options, pick);
        List<Component> t = new ArrayList<>(tip);
        if (!TextFit.fit(text, pw - 18, font::width).equals(text) && (t.isEmpty() || !t.get(t.size() - 1).getString().equals(text))) {
            t.add(Component.literal(text).withStyle(ChatFormatting.GRAY));
        }
        t.add(Component.translatable("fieldframe.gui.choose").withStyle(ChatFormatting.DARK_AQUA));
        hits.add(new Hit(x, y, pw, 11, () -> dropdown = dropdown != null && dropdown.x() == x && dropdown.y() == dd.y() ? null : dd, t));
    }

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        pickers.clear();
        bays.clear();
        strip = null;
    }

    private FfData currentConfig(FfData fd) {
        FfData out = new FfData();
        for (Object o : fd.getList("config")) {
            if (o instanceof FfData c && c.has("value")) {
                out.putAny(c.getString("key", "x"), c.getRaw("value"));
            }
        }
        return out;
    }

    /** Called by the filter editor. */
    void sendFilter(String key, FfData filter) {
        FfData fd = faceData();
        if (fd != null) {
            sendConfig(currentConfig(fd).put(key, filter));
        }
    }

    /** Called by the program editor and the pattern screen. */
    void sendProgram(String key, String text) {
        FfData fd = faceData();
        if (fd != null) {
            sendConfig(currentConfig(fd).putString(key, text));
        }
    }

    /** Changes one setting on top of the newest settings, so a list left open does not undo someone else's change. */
    private void editConfig(Consumer<FfData> change) {
        FfData fd = faceData();
        if (fd != null) {
            FfData cfg = currentConfig(fd);
            change.accept(cfg);
            sendConfig(cfg);
        }
    }

    private void sendConfig(FfData cfg) {
        FfNetwork.Action.send(pos, revision(), "set_config", face, "", 0, cfg);
    }

    private void togglePause() {
        FfNetwork.Action.send(pos, revision(), "pause", face, "", data.getBool("paused", false) ? 0 : 1, null);
    }

    private void openHelp() {
        FfData fd = faceData();
        FfId entry = fd != null && FfId.tryParse(fd.getString("manual", "")) != null ? FfId.parse(fd.getString("manual", ""))
                : FfId.ff("basics/configurator");
        FfClient.openManual(entry);
    }

    // ------------------------------------------------------------------ input

    private boolean click(double mx, double my, int button) {
        if (dropdown != null) {
            Dropdown dd = dropdown;
            dropdown = null;
            if (mx >= dd.x() && mx < dd.x() + dd.w() && my >= dd.y() && my < dd.y() + dd.height()) {
                int row = (int) ((my - dd.y() - 1) / Dropdown.ROW);
                if (row >= 0 && row < dd.options().size()) {
                    dd.pick().accept(dd.options().get(row).value());
                }
            }
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.click() != null && hit.over(mx, my)) {
                    hit.click().run();
                    return true;
                }
            }
        }
        return false;
    }

    private boolean scrolled(double mx, double my, double amount) {
        if (dropdown != null || mx < rightX() || mx >= rightX() + rightW() || my < bodyTop() - 4 || my >= bodyBottom() + 4) {
            return false;
        }
        int before = scroll;
        scroll = Math.max(0, scroll - (int) Math.signum(amount) * 18);
        if (scroll != before) {
            rebuild();
        }
        return true;
    }

    private boolean key(int key) {
        if (key == InputConstants.KEY_ESCAPE && dropdown != null) {
            dropdown = null;
            return true;
        }
        if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_6) {
            select(SIDE_ORDER[key - InputConstants.KEY_1].ordinal());
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            select((face + 1) % 6);
            return true;
        }
        if (key == InputConstants.KEY_A || key == InputConstants.KEY_T) {
            selectTab(Tab.values()[(tab.ordinal() + 1) % Tab.values().length]);
            return true;
        }
        if (key == InputConstants.KEY_H) {
            openHelp();
            return true;
        }
        if (key == InputConstants.KEY_P) {
            togglePause();
            return true;
        }
        return false;
    }

    /** Enter in a text setting sends it. */
    private boolean enterInBox(int key) {
        for (Object[] tb : textBoxes) {
            EditBox box = (EditBox) tb[0];
            if (box.isFocused()) {
                if (key == InputConstants.KEY_RETURN) {
                    FfData fd = faceData();
                    if (fd != null) {
                        sendConfig(currentConfig(fd).putString((String) tb[1], box.getValue()));
                    }
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    private boolean boxFocused() {
        for (Object[] tb : textBoxes) {
            if (((EditBox) tb[0]).isFocused()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ drawing (version free, through the glue below)

    private void drawPanel(GuiGraphicsExtractor g, int mx, int my) {
        int pw = w, ph = h;
        blit(g, GuiTex.get("cfg_panel_" + pw + "x" + ph, pw, ph, () -> {
            int[] px = new int[pw * ph];
            WorkshopArt.frame(px, pw, ph, 0, 0, pw, ph, WorkshopArt.PANEL_BG, WorkshopArt.PANEL_HI, WorkshopArt.PANEL_LO, true);
            return px;
        }), x0, y0, 0, 0, pw, ph, pw, ph);
        // power gauge: the machine screen's charge bar, lying down
        long cap = Math.max(1, data.getLong("energyCap", 1));
        double frac = Math.min(1, data.getLong("energy", 0) / (double) cap);
        int level = (int) Math.round(frac * 56);
        inset(g, gaugeX, y0 + 6, 56, 9, 0xFF160A0D);
        blit(g, GuiTex.strip("cfg_energy_" + level, 56, 9, WorkshopArt.FRAMES, f -> lyingDown(WorkshopArt.energyBar(9, 56, level / 56.0, f), 9, 56)),
                gaugeX, y0 + 6, 0, frameNow() * 9, 56, 9, 56, 9 * WorkshopArt.FRAMES);
        blit(g, GuiTex.get("ws_bolt", 16, 16, () -> WorkshopArt.BOLT), gaugeX - 18, y0 + 2, 0, 0, 16, 16, 16, 16);
        // chassis card and the unfolded chassis
        card(g, x0 + 7, y0 + 20, LEFT_W, 100, WorkshopArt.TAB_CHASSIS);
        for (LocalFace f : LocalFace.ALL) {
            int cx = netCellX(f), cy = netCellY(f);
            boolean sel = f.ordinal() == face;
            boolean hover = mx >= cx - 1 && mx < cx + 19 && my >= cy - 1 && my < cy + 19;
            inset(g, cx, cy, 18, 18, sel ? WorkshopArt.SLOT_FILL : hover ? 0xFF2A4C55 : 0xFF1D3A41);
        }
        // storage lanes and tanks
        int cells = (LEFT_W - 2 - 42) / 18;
        for (int l = 0; l < 3; l++) {
            int cx = x0 + 49, ly = y0 + 137 + l * 22;
            rim(g, cx, ly, cells * 18 - 2, 16, LANE_COLOURS[l]);
            for (int k = 1; k < cells; k++) {
                g.fill(cx + k * 18 - 2, ly, cx + k * 18, ly + 16, WorkshopArt.shade(LANE_COLOURS[l], 0.35));
            }
        }
        List<Object> tanks = data.getList("tanks");
        for (int t = 0; t < 3; t++) {
            int tx = tankX(t), ty = y0 + 209;
            rim(g, tx, ty, 24, 6, LANE_COLOURS[t]);
            long amount = 0, capacity = 1;
            String fluid = "";
            if (t < tanks.size() && tanks.get(t) instanceof FfData td) {
                amount = td.getLong("amount", 0);
                capacity = Math.max(1, td.getLong("capacity", 1));
                fluid = td.getString("fluid", "");
            }
            int fill = (int) Math.round(24 * Math.min(1, amount / (double) capacity));
            int col = fluid.contains("lava") ? 0xFFD8641E : fluid.contains("water") ? 0xFF3F6FE0 : 0xFF6FA0C8;
            if (fill > 0) {
                g.fill(tx, ty, tx + fill, ty + 6, col);
                g.fill(tx, ty, tx + fill, ty + 1, WorkshopArt.shade(col, 1.3));
            }
        }
        // tab strip and the open tab's card
        int[] tw = tabWidths();
        int tx = rightX();
        int openX = tx, openW = 0;
        for (Tab t : Tab.values()) {
            int width = tw[t.ordinal()];
            if (t == tab) {
                openX = tx;
                openW = width;
            } else {
                boolean hover = mx >= tx && mx < tx + width && my >= y0 + 22 && my < y0 + 36;
                card(g, tx, y0 + 22, width, 14, WorkshopArt.shade(t.colour, hover ? 0.8 : 0.62));
            }
            tx += width + 2;
        }
        card(g, rightX(), y0 + 35, rightW(), h - 61, tab.colour);
        card(g, openX, y0 + 20, openW, 16, tab.colour);
        g.fill(openX + 1, y0 + 34, openX + openW - 1, y0 + 37, tab.colour);
        g.fill(openX + 2, y0 + 34, openX + openW - 2, y0 + 35, WorkshopArt.shade(tab.colour, 1.35));
        if (strip != null) {
            int sx = strip[0], sy = strip[1], sw = strip[2];
            inset(g, sx, sy, sw, 20, 0xFF232628);
            g.fill(sx, sy, sx + 2, sy + 20, strip[4]);
            blit(g, GuiTex.strip("ws_arrow", 24, 16, 25, f -> WorkshopArt.arrow(f / 24.0)), sx + 5, sy + 2, 0, strip[3] * 16, 24, 16, 24, 16 * 25);
        }
        for (int[] b : bays) {
            inset(g, b[0], b[1], 16, 16, WorkshopArt.SLOT_FILL);
        }
        // scroll marks when the tab holds more than shows
        int rx = rightX() + rightW() - 8;
        if (scroll > 0) {
            arrow(g, rx, bodyTop() - 1, true);
        }
        if (contentEnd > bodyBottom()) {
            arrow(g, rx, bodyBottom() - 3, false);
        }
        for (Btn b : buttons) {
            drawButton(g, b, mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + b.h());
        }
        for (Picker p : pickers) {
            boolean hover = mx >= p.x() && mx < p.x() + p.w() && my >= p.y() && my < p.y() + 11;
            drawPicker(g, p, hover);
        }
        for (Icon i : icons) {
            item(g, i.stack(), i.x(), i.y());
            if (i.count() != null || i.stack().getCount() > 1) {
                itemCount(g, i.stack(), i.x(), i.y(), i.count());
            }
        }
        // empty sides dimmed, status dots, the picked side outlined
        for (LocalFace f : LocalFace.ALL) {
            int cx = netCellX(f), cy = netCellY(f);
            FfData fd = faceData(f);
            if (fd != null && !fd.getBool("missing", false)) {
                int c = Schematic.severityColor(fd.getString("severity", "IDLE"));
                g.fill(cx + 15, cy, cx + 18, cy + 3, WorkshopArt.shade(c, 0.6));
                g.fill(cx + 15, cy, cx + 17, cy + 2, c);
            }
            if (f.ordinal() == face) {
                outline(g, cx - 2, cy - 2, 22, 22, WorkshopArt.WHITE);
            }
        }
        for (Label l : labels) {
            text(g, l.text(), l.x(), l.y(), l.colour(), l.shadow());
        }
    }

    private void drawButton(GuiGraphicsExtractor g, Btn b, boolean hover) {
        int x = b.x(), y = b.y(), bw = b.w(), bh = b.h();
        int col = hover ? WorkshopArt.shade(b.colour(), 1.2) : b.colour();
        g.fill(x, y, x + bw, y + bh, WorkshopArt.EDGE);
        g.fill(x + 1, y + 1, x + bw - 1, y + bh - 1, col);
        g.fill(x + 1, y + 1, x + bw - 1, y + 2, WorkshopArt.shade(col, 1.45));
        g.fill(x + 1, y + 1, x + 2, y + bh - 1, WorkshopArt.shade(col, 1.45));
        g.fill(x + 1, y + bh - 2, x + bw - 1, y + bh - 1, WorkshopArt.shade(col, 0.6));
        g.fill(x + bw - 2, y + 2, x + bw - 1, y + bh - 1, WorkshopArt.shade(col, 0.6));
        int wh = WorkshopArt.WHITE;
        switch (b.glyph()) {
            case GLYPH_HELP -> text(g, "?", x + 5, y + 3, wh, true);
            case GLYPH_PAUSE -> {
                g.fill(x + 4, y + 4, x + 6, y + 10, wh);
                g.fill(x + 8, y + 4, x + 10, y + 10, wh);
            }
            case GLYPH_PLAY -> {
                for (int i = 0; i < 4; i++) {
                    g.fill(x + 5 + i, y + 3 + i, x + 6 + i, y + 11 - i, wh);
                }
            }
            case GLYPH_NOTE, GLYPH_NOTE_OFF -> {
                g.fill(x + 7, y + 3, x + 8, y + 9, wh);
                g.fill(x + 8, y + 3, x + 10, y + 4, wh);
                g.fill(x + 5, y + 8, x + 8, y + 11, wh);
                if (b.glyph() == GLYPH_NOTE_OFF) {
                    for (int i = 0; i < 9; i++) {
                        g.fill(x + 3 + i, y + 11 - i, x + 4 + i, y + 12 - i, WorkshopArt.BAD);
                    }
                }
            }
            case GLYPH_LANES -> {
                for (int i = 0; i < 4; i++) {
                    int gx = x + 3 + (i % 2) * 4, gy = y + 3 + (i / 2) * 4;
                    g.fill(gx, gy, gx + 3, gy + 3, LANE_COLOURS[Math.min(2, i)]);
                }
            }
            default -> text(g, b.text(), x + (bw - font.width(b.text())) / 2, y + (bh - 8) / 2 + 1, wh, true);
        }
    }

    private void drawPicker(GuiGraphicsExtractor g, Picker p, boolean hover) {
        int x = p.x(), y = p.y(), pw = p.w(), ph = 11;
        g.fill(x, y, x + pw, y + ph, hover ? 0xFF2A2D30 : 0xFF1C1C1C);
        g.fill(x, y, x + pw, y + 1, 0xFF0A0A0A);
        g.fill(x, y, x + 1, y + ph, 0xFF0A0A0A);
        g.fill(x, y + ph - 1, x + pw, y + ph, 0xFF8B8B8B);
        g.fill(x + pw - 1, y, x + pw, y + ph, 0xFF8B8B8B);
        g.fill(x + 1, y + 1, x + 4, y + 10, p.chip());
        text(g, TextFit.fit(p.text(), pw - 18, font::width), x + 7, y + 2, 0xFFF0F0F0, false);
        for (int i = 0; i < 3; i++) {
            g.fill(x + pw - 8 + i, y + 4 + i, x + pw - 3 - i, y + 5 + i, 0xFFD0D0D0);
        }
    }

    private void drawDropdown(GuiGraphicsExtractor g, int mx, int my) {
        Dropdown dd = dropdown;
        int dh = dd.height();
        g.fill(dd.x(), dd.y(), dd.x() + dd.w(), dd.y() + dh, 0xFF000000);
        g.fill(dd.x() + 1, dd.y() + 1, dd.x() + dd.w() - 1, dd.y() + dh - 1, 0xFF202326);
        for (int i = 0; i < dd.options().size(); i++) {
            Option o = dd.options().get(i);
            int oy = dd.y() + 1 + i * Dropdown.ROW;
            if (mx >= dd.x() && mx < dd.x() + dd.w() && my >= oy && my < oy + Dropdown.ROW) {
                g.fill(dd.x() + 1, oy, dd.x() + dd.w() - 1, oy + Dropdown.ROW, 0xFF3A4046);
            }
            g.fill(dd.x() + 2, oy + 1, dd.x() + 5, oy + 10, o.colour());
            text(g, TextFit.fit(o.text(), dd.w() - 10, font::width), dd.x() + 8, oy + 2, 0xFFF0F0F0, false);
        }
    }

    /** Tooltip of whatever the mouse is over (the last laid out wins, as for clicks); null when none. */
    private List<Component> tooltipAt(int mx, int my) {
        if (dropdown != null) {
            return null;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.over(mx, my)) {
                return hit.tooltip() == null || hit.tooltip().isEmpty() ? null : hit.tooltip();
            }
        }
        return null;
    }

    /** A coloured card with a black cut-corner rim (the machine screen's side tab body, both ends free). */
    private static void card(GuiGraphicsExtractor g, int x, int y, int cw, int ch, int col) {
        int e = WorkshopArt.EDGE, hi = WorkshopArt.shade(col, 1.35), lo = WorkshopArt.shade(col, 0.6);
        g.fill(x + 1, y + 1, x + cw - 1, y + ch - 1, col);
        g.fill(x + 2, y, x + cw - 2, y + 1, e);
        g.fill(x + 2, y + ch - 1, x + cw - 2, y + ch, e);
        g.fill(x, y + 2, x + 1, y + ch - 2, e);
        g.fill(x + cw - 1, y + 2, x + cw, y + ch - 2, e);
        g.fill(x + 1, y + 1, x + 2, y + 2, e);
        g.fill(x + cw - 2, y + 1, x + cw - 1, y + 2, e);
        g.fill(x + 1, y + ch - 2, x + 2, y + ch - 1, e);
        g.fill(x + cw - 2, y + ch - 2, x + cw - 1, y + ch - 1, e);
        g.fill(x + 2, y + 1, x + cw - 2, y + 2, hi);
        g.fill(x + 1, y + 2, x + 2, y + ch - 2, hi);
        g.fill(x + 2, y + ch - 2, x + cw - 2, y + ch - 1, lo);
        g.fill(x + cw - 2, y + 2, x + cw - 1, y + ch - 2, lo);
    }

    /** A box with a colour rim around a recessed inset (storage lanes and tanks). */
    private static void rim(GuiGraphicsExtractor g, int x, int y, int rw, int rh, int c) {
        g.fill(x - 2, y - 2, x + rw + 2, y + rh + 2, WorkshopArt.shade(c, 0.72));
        g.fill(x - 1, y + rh + 1, x + rw + 2, y + rh + 2, WorkshopArt.shade(c, 1.25));
        g.fill(x + rw + 1, y - 1, x + rw + 2, y + rh + 2, WorkshopArt.shade(c, 1.25));
        inset(g, x, y, rw, rh, WorkshopArt.SLOT_FILL);
    }

    /** Recessed box; (x, y, w, h) is the inner area, its border 1 px outside. */
    private static void inset(GuiGraphicsExtractor g, int x, int y, int iw, int ih, int fill) {
        g.fill(x - 1, y - 1, x + iw, y, WorkshopArt.SLOT_DARK);
        g.fill(x - 1, y - 1, x, y + ih, WorkshopArt.SLOT_DARK);
        g.fill(x, y + ih, x + iw + 1, y + ih + 1, WorkshopArt.SLOT_LIGHT);
        g.fill(x + iw, y, x + iw + 1, y + ih + 1, WorkshopArt.SLOT_LIGHT);
        g.fill(x, y, x + iw, y + ih, fill);
    }

    private static void outline(GuiGraphicsExtractor g, int x, int y, int ow, int oh, int col) {
        g.fill(x, y, x + ow, y + 1, col);
        g.fill(x, y + oh - 1, x + ow, y + oh, col);
        g.fill(x, y, x + 1, y + oh, col);
        g.fill(x + ow - 1, y, x + ow, y + oh, col);
    }

    private static void arrow(GuiGraphicsExtractor g, int x, int y, boolean up) {
        for (int i = 0; i < 3; i++) {
            int row = up ? y + i : y + 2 - i;
            g.fill(x + 2 - i, row, x + 3 + i, row + 1, WorkshopArt.HEAD);
        }
    }

    /** A w x h bar (filling from the bottom) turned a quarter clockwise, so it fills from the left. */
    private static int[] lyingDown(int[] px, int bw, int bh) {
        int[] out = new int[bw * bh];
        for (int y = 0; y < bh; y++) {
            for (int x = 0; x < bw; x++) {
                out[x * bh + (bh - 1 - y)] = px[y * bw + x];
            }
        }
        return out;
    }

    private static int frameNow() {
        return (int) ((System.currentTimeMillis() / 100) % WorkshopArt.FRAMES);
    }

    /** Item, fluid and block ids in a status or activity line become their names ("minecraft:iron_ingot" -> "Iron Ingot"); words lose underscores. */
    public static String prettyArg(String arg) {
        return named(arg, true);
    }

    /** An activity line with its ids as names; every other word stays as written (scripts and faults use underscores). */
    static String traceText(String line) {
        return named(line, false);
    }

    private static String named(String arg, boolean tidyWords) {
        StringBuilder out = new StringBuilder();
        for (String word : arg.split(" ")) {
            if (out.length() > 0) {
                out.append(' ');
            }
            Identifier rl = word.indexOf(':') > 0 ? Identifier.tryParse(word) : null;
            if (rl != null && BuiltInRegistries.ITEM.containsKey(rl)) {
                out.append(itemName(word));
            } else if (rl != null && BuiltInRegistries.FLUID.containsKey(rl)) {
                out.append(fluidName(word));
            } else if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) {
                out.append(BuiltInRegistries.BLOCK.getValue(rl).getName().getString());
            } else {
                out.append(tidyWords ? word.replace('_', ' ') : word);
            }
        }
        return out.toString();
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.2f", d);
    }

    static List<String> strings(List<Object> l) {
        List<String> out = new ArrayList<>();
        for (Object o : l) {
            out.add(String.valueOf(o));
        }
        return out;
    }

    // ------------------------------------------------------------------ version glue (the only part that differs between editions)

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {
        super.extractBackground(g, mx, my, partial);
        drawPanel(g, mx, my);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        super.extractRenderState(g, mx, my, partial);
        if (dropdown != null) {
            g.nextStratum();
            drawDropdown(g, mx, my);
            return;
        }
        List<Component> tip = tooltipAt(mx, my);
        if (tip != null) {
            g.setComponentTooltipForNextFrame(font, tip, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return click(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        return scrolled(mx, my, sy) || super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (boxFocused() || getFocused() instanceof EditBox) {
            return enterInBox(event.key()) || super.keyPressed(event);
        }
        return key(event.key()) || super.keyPressed(event);
    }

    private void text(GuiGraphicsExtractor g, String s, int x, int y, int col, boolean shadow) {
        g.text(font, s, x, y, col, shadow);
    }

    private void item(GuiGraphicsExtractor g, ItemStack st, int x, int y) {
        g.item(st, x, y);
    }

    private void itemCount(GuiGraphicsExtractor g, ItemStack st, int x, int y, String count) {
        g.itemDecorations(font, st, x, y, count);
    }

    private static void blit(GuiGraphicsExtractor g, Identifier tex, int x, int y, int u, int v, int bw, int bh, int texW, int texH) {
        GuiTex.blit(g, tex, x, y, u, v, bw, bh, texW, texH);
    }

    private void open(Screen s) {
        childOpen = true;
        minecraft.gui.setScreen(s);
    }

    private static boolean has(String key) {
        return Language.getInstance().has(key);
    }

    private static boolean shift() {
        return Schematic.shift();
    }

    private static Component coloured(String s, int col) {
        return Component.literal(s).withColor(col);
    }

    private static boolean jeiHas(FfId family) {
        return net.neoforged.fml.ModList.get().isLoaded("jei") && dev.fieldframe.neoforge.compat.jei.FieldframeJeiPlugin.hasFamily(family);
    }

    private static void jeiShow(FfId family) {
        dev.fieldframe.neoforge.compat.jei.FieldframeJeiPlugin.showFamily(family);
    }
}
