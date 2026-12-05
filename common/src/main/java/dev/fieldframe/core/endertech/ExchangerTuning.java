package dev.fieldframe.core.endertech;

import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.data.FfJson;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Exchanger limits from datapacks: {@code data/<ns>/fieldframe/exchanger/*.json}. Later files override the fields
 * they name:
 * <pre>
 * { "ticks_per_ring": 10, "fuzzy_default": 50, "fuzzy_step": 10,
 *   "tiers": { "redstone": { "max_radius": 8, "default_radius": 3, "modes": ["plane", "linked", "row", "column"] } } }
 * </pre>
 * A radius of N covers a (2N-1) x (2N-1) square. Radii are capped at {@link #HARD_CAP}.
 */
public final class ExchangerTuning {
    public static final int HARD_CAP = 32;

    public record TierRules(int maxRadius, int defaultRadius, int modeMask) {
        public int clamp(int r) {
            return Math.max(1, Math.min(maxRadius, r));
        }

        public boolean allows(ExchangerMode m) {
            return (modeMask & m.bit()) != 0;
        }
    }

    private record State(int ticksPerRing, int fuzzyDefault, int fuzzyStep, Map<EnderTechRules.Tier, TierRules> tiers) {
    }

    private static volatile State state = defaults();

    private ExchangerTuning() {
    }

    private static State defaults() {
        Map<EnderTechRules.Tier, TierRules> m = new EnumMap<>(EnderTechRules.Tier.class);
        for (EnderTechRules.Tier t : EnderTechRules.Tier.values()) {
            m.put(t, new TierRules(EnderTechRules.EXCHANGER_MAX_RADIUS, EnderTechRules.EXCHANGER_DEFAULT_RADIUS, ExchangerMode.ALL));
        }
        return new State(EnderTechRules.EXCHANGER_TICKS_PER_RING, 50, 10, Map.copyOf(m));
    }

    public static List<String> load(Map<String, String> files) {
        List<String> errors = new ArrayList<>();
        State s = defaults();
        for (Map.Entry<String, String> f : new TreeMap<>(files).entrySet()) {
            try {
                s = apply(s, FfJson.parse(f.getValue()));
            } catch (RuntimeException ex) {
                errors.add(f.getKey() + ": " + ex.getMessage());
            }
        }
        state = s;
        return errors;
    }

    private static State apply(State s, FfData root) {
        int ticks = root.getIntClamped("ticks_per_ring", s.ticksPerRing(), 1, 200);
        int fuzzy = root.getIntClamped("fuzzy_default", s.fuzzyDefault(), 1, 99);
        int step = root.getIntClamped("fuzzy_step", s.fuzzyStep(), 1, 50);
        Map<EnderTechRules.Tier, TierRules> tiers = new EnumMap<>(EnderTechRules.Tier.class);
        tiers.putAll(s.tiers());
        FfData td = root.getData("tiers");
        for (String key : td.keys()) {
            EnderTechRules.Tier tier = null;
            for (EnderTechRules.Tier t : EnderTechRules.Tier.values()) {
                if (t.key.equals(key)) {
                    tier = t;
                }
            }
            if (tier == null) {
                throw new IllegalArgumentException("unknown tier '" + key + "'");
            }
            FfData d = td.getData(key);
            TierRules old = tiers.get(tier);
            int max = d.getIntClamped("max_radius", old.maxRadius(), 1, HARD_CAP);
            int def = d.getIntClamped("default_radius", Math.min(old.defaultRadius(), max), 1, max);
            int mask = old.modeMask();
            if (d.has("modes")) {
                mask = 0;
                for (Object o : d.getList("modes")) {
                    ExchangerMode m = o instanceof String str ? ExchangerMode.byKey(str) : null;
                    if (m == null) {
                        throw new IllegalArgumentException(key + ": unknown mode '" + o + "'");
                    }
                    mask |= m.bit();
                }
                if (mask == 0) {
                    throw new IllegalArgumentException(key + ": modes is empty");
                }
            }
            tiers.put(tier, new TierRules(max, def, mask));
        }
        return new State(ticks, fuzzy, step, Map.copyOf(tiers));
    }

    public static TierRules tier(EnderTechRules.Tier t) {
        return state.tiers().get(t);
    }

    public static int ticksPerRing() {
        return state.ticksPerRing();
    }

    public static int fuzzyDefault() {
        return state.fuzzyDefault();
    }

    public static int fuzzyStep() {
        return state.fuzzyStep();
    }

    /** Back to the built-in values (tests). */
    public static void reset() {
        state = defaults();
    }
}
