package dev.fieldframe.transit;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.BindingSpec;
import dev.fieldframe.api.module.ButtonGrid;
import dev.fieldframe.api.module.ButtonLabel;
import dev.fieldframe.api.module.Exposure;
import dev.fieldframe.api.module.ModuleBehavior;
import dev.fieldframe.api.module.ModuleCategory;
import dev.fieldframe.api.module.ModuleContext;
import dev.fieldframe.api.module.ModuleDefinition;
import dev.fieldframe.api.module.TickPhase;
import dev.fieldframe.api.status.Status;
import dev.fieldframe.api.world.WorldPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stop Panel: a module with a 3 by 3 grid of buttons that picks where riders from the chassis's Tube Drives go.
 * Buttons 0 to 3 and 5 are the stops on the page on show (nearest first), 4 is Straight on (clears the pick), 6 and 7
 * turn the page and 8 is the status lamp. A press on a stop saves that stop's position, so a new nearer stop never
 * shifts it. Redstone on the panel's face, or its optional {@code stop} signal (the stronger counts), picks stop N of
 * the whole list and beats the hand pick while it is above 0.
 * <p>
 * The panel announces itself every tick under its chassis position ({@link #at}); a drive's entrance mouth looks it up
 * through its drive, offers it the stops its line reaches ({@link #offer}) and asks it where a rider goes
 * ({@link #choose}). A sign beside a stop names it; a {@code #RRGGBB} line on that sign colours the stop's button.
 * A second panel on the same chassis stays idle: the first in side order is in charge.
 */
public final class StopPanel implements ModuleBehavior {
    public static final FfId ID = FfId.of(Transit.MOD_ID, "stop_panel");
    public static final ButtonGrid GRID = new ButtonGrid(3, 3, 1, 1, 5, 4);
    /** Stop buttons in list order. */
    static final int[] SLOTS = {0, 1, 2, 3, 5};
    static final int PAGE = SLOTS.length;
    static final int STRAIGHT = 4;
    static final int PREV = 6;
    static final int NEXT = 7;
    static final int LAMP = 8;
    static final int STALE = 10;
    /** Ticks an entrance's offered stops count for (entrances re-offer every {@link Stops#REFRESH} ticks). */
    static final int OFFER_STALE = 100;
    private static final String K = Transit.MOD_ID + ".panel.";

    private static final Map<WorldPos, StopPanel> PANELS = new ConcurrentHashMap<>();

    /** A stop a line reaches: the mouth's position, the path length, its sign name and colour (-1 none), and where it is. */
    public record Stop(int x, int y, int z, int length, String name, int color, String where) {
        boolean same(int ox, int oy, int oz) {
            return x == ox && y == oy && z == oz;
        }

        /** The sign name, else where it is. */
        String label() {
            return name == null || name.isEmpty() ? where : name;
        }
    }

    /**
     * Where a rider from one entrance goes: a target stop, straight on (no target), or refused ({@code refusal} is a
     * lang key suffix, with its argument after a {@code |}).
     */
    public record Choice(Stop target, String refusal) {
        static final Choice STRAIGHT_ON = new Choice(null, null);
    }

    private record Offer(List<Stop> stops, long time) {
    }

    private final Map<WorldPos, Offer> offers = new HashMap<>();
    private List<Stop> stops = List.of();
    private boolean hasPick;
    private int px, py, pz;
    private String pickName = "";
    private int page;
    private int signal;
    private long lastSeen = Long.MIN_VALUE;
    private LocalFace inCharge;
    private WorldPos front;
    private boolean hasDrive;
    private int[] lamps = new int[GRID.count()];
    private List<ButtonLabel> labels = List.of();

    static void register() {
        FieldframeRegistry.registerModule(ModuleDefinition.builder(ID)
                .category(ModuleCategory.DISPLAY)
                .phase(TickPhase.CONTROL)
                .faces(LocalFace.FRONT, LocalFace.BACK, LocalFace.LEFT, LocalFace.RIGHT)
                .exposes(Exposure.REDSTONE_IN)
                .binding(BindingSpec.signalIn("stop"))
                .buttons(GRID)
                .behavior(def -> new StopPanel())
                .manualEntry(TubeDrive.MANUAL)
                .presentation(new FfData().putString("face_texture", Transit.MOD_ID + ":block/module/stop_panel")
                        .putString("button_tint_texture", Transit.MOD_ID + ":block/module/stop_panel_tint")
                        // The lamps show what it does, so no work glow over the faceplate.
                        .putString("glow_texture", ""))
                .build(), Transit.MOD_ID);
    }

    /** The panel in charge on the chassis at {@code chassis}, if it ticked within the last {@link #STALE} ticks. */
    public static StopPanel at(WorldPos chassis, long gameTime) {
        StopPanel p = chassis == null ? null : PANELS.get(chassis);
        return p != null && gameTime - p.lastSeen <= STALE ? p : null;
    }

    static void clear() {
        PANELS.clear();
    }

    @Override
    public void tick(ModuleContext ctx) {
        WorldPos pos = ctx.world().position();
        long now = ctx.gameTime();
        LocalFace first = null;
        hasDrive = false;
        for (ModuleContext.Peer p : ctx.chassis().peers()) {
            if (p.definition().id().equals(TubeDrive.ID)) {
                hasDrive = true;
            } else if (first == null && p.definition().id().equals(ID)) {
                first = p.face();
            }
        }
        inCharge = first != null && first != ctx.face() ? first : null;
        if (inCharge != null) {
            lamps = new int[GRID.count()];
            lamps[LAMP] = 2;
            labels = spareLabels(inCharge);
            ctx.setStatus(Status.of("STOP_PANEL_SPARE", Status.Severity.IDLE, inCharge.key()));
            if (pos != null && PANELS.get(pos) == this) {
                PANELS.remove(pos);
            }
            return;
        }
        if (pos != null) {
            PANELS.put(pos, this);
            WorldDir dir = ctx.worldDirection();
            front = new WorldPos(pos.dimension(), pos.x() + dir.dx, pos.y() + dir.dy, pos.z() + dir.dz);
        }
        lastSeen = now;
        int red = ctx.world().redstoneInput(ctx.face());
        signal = Math.max(0, Math.max(red, ctx.signal("stop")));
        offers.values().removeIf(o -> now - o.time() > OFFER_STALE);
        stops = merge(offers.values());
        page = Math.max(0, Math.min(page, pages() - 1));
        lamps = lamps();
        labels = labels();
        ctx.setStatus(status());
    }

    @Override
    public void onRemoved(ModuleContext ctx) {
        PANELS.values().removeIf(p -> p == this);
    }

    /** An entrance on this chassis offers the stops its line reaches (nearest first). */
    public void offer(WorldPos mouth, List<Stop> list, long gameTime) {
        offers.put(mouth, new Offer(List.copyOf(list), gameTime));
        stops = merge(offers.values());
        lamps = lamps();
        labels = labels();
    }

    /** True when the entrance at {@code mouth} has not offered its stops lately. */
    public boolean needsOffer(WorldPos mouth) {
        return !offers.containsKey(mouth);
    }

    /**
     * Where a rider leaving by the entrance at {@code mouth} goes. The signal's pick wins, then the hand pick; a pick
     * this entrance's line does not reach while another entrance on the chassis does sends the rider straight on.
     */
    public Choice choose(WorldPos mouth) {
        Offer own = offers.get(mouth);
        if (signal > 0) {
            if (signal > stops.size()) {
                return new Choice(null, "route.signal_none|" + signal);
            }
            Stop s = stops.get(signal - 1);
            return own != null && contains(own.stops(), s.x(), s.y(), s.z()) ? new Choice(s, null) : Choice.STRAIGHT_ON;
        }
        if (!hasPick) {
            return Choice.STRAIGHT_ON;
        }
        if (own != null) {
            for (Stop s : own.stops()) {
                if (s.same(px, py, pz)) {
                    return new Choice(s, null);
                }
            }
        }
        if (contains(stops, px, py, pz)) {
            return Choice.STRAIGHT_ON;
        }
        // Not on any line right now: the route search decides (it refuses stop_gone when it is really gone).
        return new Choice(new Stop(px, py, pz, 0, pickName, -1, pickName), null);
    }

    private static boolean contains(List<Stop> list, int x, int y, int z) {
        for (Stop s : list) {
            if (s.same(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** All offered stops joined, each at its shortest length, nearest first, ties by y, then x, then z. */
    static List<Stop> merge(Iterable<Offer> all) {
        Map<List<Integer>, Stop> best = new HashMap<>();
        for (Offer o : all) {
            for (Stop s : o.stops()) {
                best.merge(List.of(s.x(), s.y(), s.z()), s, (a, b) -> b.length() < a.length() ? b : a);
            }
        }
        List<Stop> out = new ArrayList<>(best.values());
        out.sort(Comparator.comparingInt(Stop::length).thenComparingInt(Stop::y).thenComparingInt(Stop::x).thenComparingInt(Stop::z));
        return out;
    }

    int pages() {
        return Math.max(1, (stops.size() + PAGE - 1) / PAGE);
    }

    private int pickIndex() {
        if (!hasPick) {
            return -1;
        }
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).same(px, py, pz)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean onButton(int button, boolean sneaking) {
        if (inCharge != null) {
            return true;
        }
        if (button == STRAIGHT) {
            hasPick = false;
            pickName = "";
        } else if (button == PREV) {
            page = Math.max(0, page - 1);
        } else if (button == NEXT) {
            page = Math.min(pages() - 1, page + 1);
        } else {
            for (int j = 0; j < SLOTS.length; j++) {
                int i = page * PAGE + j;
                if (SLOTS[j] == button && i < stops.size()) {
                    Stop s = stops.get(i);
                    hasPick = true;
                    px = s.x();
                    py = s.y();
                    pz = s.z();
                    pickName = s.label();
                }
            }
        }
        lamps = lamps();
        labels = labels();
        return true;
    }

    private int[] lamps() {
        int[] l = new int[GRID.count()];
        int pick = pickIndex();
        int sig = signal > 0 && signal <= stops.size() ? signal - 1 : -1;
        for (int j = 0; j < SLOTS.length; j++) {
            int i = page * PAGE + j;
            if (i >= stops.size()) {
                continue;
            }
            int state = i == sig ? 2 : (sig < 0 && i == pick) ? 1 : 0;
            Stop s = stops.get(i);
            l[SLOTS[j]] = s.color() >= 0 ? ButtonGrid.colored(s.color(), state > 0) : state;
        }
        l[STRAIGHT] = !hasPick && signal == 0 ? 1 : 0;
        l[PREV] = page > 0 ? 1 : 0;
        l[NEXT] = page < pages() - 1 ? 1 : 0;
        l[LAMP] = signal > 0 && sig < 0 ? 3 : signal > 0 ? 2 : hasPick && pick < 0 ? 3 : 0;
        return l;
    }

    private List<ButtonLabel> labels() {
        List<ButtonLabel> out = new ArrayList<>();
        for (int b = 0; b < GRID.count(); b++) {
            out.add(null);
        }
        int pick = pickIndex();
        int sig = signal > 0 && signal <= stops.size() ? signal - 1 : -1;
        String count = String.valueOf(stops.size());
        for (int j = 0; j < SLOTS.length; j++) {
            int i = page * PAGE + j;
            if (i >= stops.size()) {
                out.set(SLOTS[j], ButtonLabel.of(K + "empty"));
                continue;
            }
            Stop s = stops.get(i);
            String key = i == sig ? "stop_signal" : (sig < 0 && i == pick) ? "stop_set" : "stop";
            out.set(SLOTS[j], ButtonLabel.of(K + key, s.label(), String.valueOf(i + 1), count, String.valueOf(s.length())));
        }
        out.set(STRAIGHT, ButtonLabel.of(K + (!hasPick && signal == 0 ? "straight_set" : "straight")));
        String pg = String.valueOf(page + 1);
        String all = String.valueOf(pages());
        out.set(PREV, ButtonLabel.of(K + (page > 0 ? "prev" : "prev_none"), pg, all));
        out.set(NEXT, ButtonLabel.of(K + (page < pages() - 1 ? "next" : "next_none"), pg, all));
        out.set(LAMP, lampLabel(pick, sig));
        return out;
    }

    private ButtonLabel lampLabel(int pick, int sig) {
        if (!hasDrive) {
            return ButtonLabel.of(K + "lamp_no_drive");
        }
        if (signal > 0) {
            return sig < 0 ? ButtonLabel.of(K + "lamp_signal_none", String.valueOf(signal), String.valueOf(stops.size()))
                    : ButtonLabel.of(K + "lamp_signal", stops.get(sig).label());
        }
        if (!hasPick) {
            return ButtonLabel.of(K + "lamp_straight");
        }
        return pick < 0 ? ButtonLabel.of(K + "lamp_gone", pickName) : ButtonLabel.of(K + "lamp_to", stops.get(pick).label());
    }

    private static List<ButtonLabel> spareLabels(LocalFace face) {
        List<ButtonLabel> out = new ArrayList<>();
        for (int b = 0; b < GRID.count(); b++) {
            out.add(ButtonLabel.of(K + "spare", face.key()));
        }
        return out;
    }

    private Status status() {
        if (!hasDrive) {
            return Status.of("STOP_PANEL_NO_DRIVE", Status.Severity.IDLE);
        }
        int pick = pickIndex();
        if (signal > 0) {
            if (signal > stops.size()) {
                return Status.of("STOP_PANEL_SIGNAL_NONE", Status.Severity.IDLE, String.valueOf(signal), String.valueOf(stops.size()));
            }
            return Status.of("STOP_PANEL_SIGNAL", Status.Severity.WORKING, stops.get(signal - 1).label());
        }
        if (!hasPick) {
            return Status.of("STOP_PANEL_STRAIGHT", Status.Severity.WORKING);
        }
        if (pick < 0) {
            return Status.of("STOP_PANEL_GONE", Status.Severity.IDLE, pickName);
        }
        Stop s = stops.get(pick);
        return Status.of("STOP_PANEL_TO", Status.Severity.WORKING, s.label(), String.valueOf(pick + 1), String.valueOf(stops.size()),
                String.valueOf(s.length()));
    }

    @Override
    public List<ButtonLabel> buttonLabels() {
        return labels;
    }

    @Override
    public int[] buttonLamps() {
        return lamps;
    }

    /** The stop list on show (for tests). */
    List<Stop> stops() {
        return stops;
    }

    int page() {
        return page;
    }

    /** The block in front of the panel's face, where redstone driving it sits (null before its first tick). */
    WorldPos front() {
        return front;
    }

    int signal() {
        return signal;
    }

    @Override
    public FfData save() {
        FfData d = new FfData().putInt("page", page);
        if (hasPick) {
            d.putBool("pick", true).putInt("px", px).putInt("py", py).putInt("pz", pz).putString("pick_name", pickName);
        }
        return d;
    }

    @Override
    public void load(FfData data) {
        page = Math.max(0, data.getInt("page", 0));
        hasPick = data.getBool("pick", false);
        px = data.getInt("px", 0);
        py = data.getInt("py", 0);
        pz = data.getInt("pz", 0);
        pickName = data.getString("pick_name", "");
    }

    @Override
    public String detail() {
        int pick = pickIndex();
        if (signal > 0 && signal <= stops.size()) {
            return stops.get(signal - 1).label();
        }
        return pick >= 0 ? stops.get(pick).label() : hasPick ? pickName : "";
    }

    /** The colour of a {@code #RRGGBB} line, or -1. */
    static int color(String line) {
        if (line.length() != 7 || line.charAt(0) != '#') {
            return -1;
        }
        try {
            return Integer.parseInt(line.substring(1), 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Where an unnamed stop is from the entrance, such as "38 blocks north-east, 6 up". */
    static String where(int dx, int dy, int dz) {
        int flat = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
        String ns = Math.abs(dz) * 2 >= Math.abs(dx) ? (dz < 0 ? "north" : dz > 0 ? "south" : "") : "";
        String ew = Math.abs(dx) * 2 >= Math.abs(dz) ? (dx > 0 ? "east" : dx < 0 ? "west" : "") : "";
        String dir = ns.isEmpty() ? ew : ew.isEmpty() ? ns : ns + "-" + ew;
        StringBuilder b = new StringBuilder();
        if (flat > 0) {
            b.append(flat).append(flat == 1 ? " block " : " blocks ").append(dir);
        }
        if (dy != 0) {
            if (b.length() > 0) {
                b.append(", ");
            }
            b.append(Math.abs(dy)).append(dy > 0 ? " up" : " down");
        }
        return b.length() == 0 ? "here" : b.toString();
    }
}
