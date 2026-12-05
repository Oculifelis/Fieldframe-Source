package dev.fieldframe.core.endertech;

/**
 * Exchanger settings kept on the tool (radius, mode, options), shared by every loader. The server stamps the tier's
 * limits from {@link ExchangerTuning} onto the tool ({@link #stamp}) so clients show the same limits.
 */
public final class ExchangerSettings {
    /** Int storage on the tool; loaders adapt their item data to it. */
    public interface Store {
        boolean has(String key);

        int get(String key, int def);

        void put(String key, int value);
    }

    public static final String RADIUS = "radius", MODE = "mode", DIRECTIONAL = "dir", FUZZY = "fuzzy",
            FUZZY_PCT = "fuzzy_pct", DROP = "drop", VOID = "void", MAX = "max_r", MODES = "modes", DEF = "def_r";

    /** Options in button order (actions 21..24). */
    public static final String[] OPTIONS = {DIRECTIONAL, FUZZY, DROP, VOID};

    public static final int RADIUS_UP = 10, RADIUS_DOWN = 11, RADIUS_MAX = 12, RADIUS_MIN = 13, RANGE_CYCLE = 14,
            MODE_NEXT = 15, MODE_PREV = 16, OPTION_BASE = 21, FUZZY_SET_BASE = 1000;

    private ExchangerSettings() {
    }

    /** True when {@code action} is an Exchanger settings action. */
    public static boolean isAction(int action) {
        return (action >= RADIUS_UP && action <= MODE_PREV) || (action >= OPTION_BASE && action < OPTION_BASE + OPTIONS.length)
                || (action >= FUZZY_SET_BASE && action <= FUZZY_SET_BASE + 100);
    }

    /** Writes the tier's current limits onto the tool when they differ. Returns true when anything changed. */
    public static boolean stamp(Store s, EnderTechRules.Tier tier) {
        ExchangerTuning.TierRules r = ExchangerTuning.tier(tier);
        boolean changed = false;
        if (s.get(MAX, -1) != r.maxRadius()) {
            s.put(MAX, r.maxRadius());
            changed = true;
        }
        if (s.get(MODES, -1) != r.modeMask()) {
            s.put(MODES, r.modeMask());
            changed = true;
        }
        if (s.get(DEF, -1) != r.defaultRadius()) {
            s.put(DEF, r.defaultRadius());
            changed = true;
        }
        return changed;
    }

    /** True when the tool's stamped limits differ from the tier's current ones. */
    public static boolean stale(Store s, EnderTechRules.Tier tier) {
        ExchangerTuning.TierRules r = ExchangerTuning.tier(tier);
        return s.get(MAX, -1) != r.maxRadius() || s.get(MODES, -1) != r.modeMask() || s.get(DEF, -1) != r.defaultRadius();
    }

    public static int maxRadius(Store s, EnderTechRules.Tier tier) {
        return Math.max(1, Math.min(ExchangerTuning.HARD_CAP, s.get(MAX, ExchangerTuning.tier(tier).maxRadius())));
    }

    public static int modeMask(Store s, EnderTechRules.Tier tier) {
        int m = s.get(MODES, ExchangerTuning.tier(tier).modeMask()) & ExchangerMode.ALL;
        return m == 0 ? ExchangerMode.PLANE.bit() : m;
    }

    public static int radius(Store s, EnderTechRules.Tier tier) {
        int max = maxRadius(s, tier);
        int def = s.get(DEF, ExchangerTuning.tier(tier).defaultRadius());
        return Math.max(1, Math.min(max, s.has(RADIUS) ? s.get(RADIUS, def) : def));
    }

    /** Side length of the square a radius covers. */
    public static int size(int radius) {
        return 2 * radius - 1;
    }

    public static ExchangerMode mode(Store s, EnderTechRules.Tier tier) {
        ExchangerMode m = ExchangerMode.byIndex(s.get(MODE, 0));
        int mask = modeMask(s, tier);
        return (mask & m.bit()) != 0 ? m : m.step(mask, 1);
    }

    public static boolean option(Store s, String key) {
        return s.get(key, 0) != 0;
    }

    public static int fuzzyPct(Store s) {
        return Math.max(1, Math.min(99, s.get(FUZZY_PCT, ExchangerTuning.fuzzyDefault())));
    }

    /** Applies one settings action. Returns true when it was an Exchanger action. */
    public static boolean apply(Store s, EnderTechRules.Tier tier, int action) {
        int max = maxRadius(s, tier);
        int r = radius(s, tier);
        if (action >= RADIUS_UP && action <= RANGE_CYCLE) {
            int next = switch (action) {
                case RADIUS_UP -> r + 1;
                case RADIUS_DOWN -> r - 1;
                case RADIUS_MAX -> max;
                case RADIUS_MIN -> 1;
                default -> r >= max ? 1 : r + 1;
            };
            s.put(RADIUS, Math.max(1, Math.min(max, next)));
            return true;
        }
        if (action == MODE_NEXT || action == MODE_PREV) {
            s.put(MODE, mode(s, tier).step(modeMask(s, tier), action == MODE_NEXT ? 1 : -1).ordinal());
            return true;
        }
        if (action >= OPTION_BASE && action < OPTION_BASE + OPTIONS.length) {
            String key = OPTIONS[action - OPTION_BASE];
            boolean on = !option(s, key);
            s.put(key, on ? 1 : 0);
            if (on && key.equals(DROP)) {
                s.put(VOID, 0);
            } else if (on && key.equals(VOID)) {
                s.put(DROP, 0);
            }
            return true;
        }
        if (action >= FUZZY_SET_BASE && action <= FUZZY_SET_BASE + 100) {
            s.put(FUZZY_PCT, Math.max(1, Math.min(99, action - FUZZY_SET_BASE)));
            return true;
        }
        return false;
    }
}
