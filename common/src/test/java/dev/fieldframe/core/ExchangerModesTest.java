package dev.fieldframe.core;

import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.core.endertech.EnderTechRules.Tier;
import dev.fieldframe.core.endertech.ExchangeJob;
import dev.fieldframe.core.endertech.ExchangerMode;
import dev.fieldframe.core.endertech.ExchangerSettings;
import dev.fieldframe.core.endertech.ExchangerTuning;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExchangerModesTest {
    @AfterEach
    void reset() {
        ExchangerTuning.reset();
    }

    private static Set<String> keys(List<int[]> offsets) {
        Set<String> s = new HashSet<>();
        for (int[] o : offsets) {
            s.add(o[0] + "," + o[1] + "," + o[2]);
        }
        return s;
    }

    @Test
    void planeRowAndColumnShapes() {
        assertEquals(25, ExchangeJob.preview(WorldDir.UP, 3, ExchangerMode.PLANE, WorldDir.NORTH, o -> true).size());
        assertEquals(Set.of("-2,0,0", "-1,0,0", "0,0,0", "1,0,0", "2,0,0"),
                keys(ExchangeJob.preview(WorldDir.SOUTH, 3, ExchangerMode.ROW, WorldDir.NORTH, o -> true)));
        assertEquals(Set.of("0,-2,0", "0,-1,0", "0,0,0", "0,1,0", "0,2,0"),
                keys(ExchangeJob.preview(WorldDir.SOUTH, 3, ExchangerMode.COLUMN, WorldDir.NORTH, o -> true)));
        // On a floor, COLUMN runs the way the player faces.
        assertEquals(Set.of("-1,0,0", "0,0,0", "1,0,0"),
                keys(ExchangeJob.preview(WorldDir.UP, 2, ExchangerMode.COLUMN, WorldDir.EAST, o -> true)));
        assertEquals(Set.of("0,0,-1", "0,0,0", "0,0,1"),
                keys(ExchangeJob.preview(WorldDir.UP, 2, ExchangerMode.COLUMN, WorldDir.NORTH, o -> true)));
    }

    @Test
    void linkedSkipsBlocksCutOffFromTheClickedOne() {
        // A ring of non-matching blocks at distance 1 (except one gap at +x) and matching blocks at distance 2.
        java.util.function.Predicate<int[]> match = o -> {
            int d = Math.max(Math.abs(o[0]), Math.abs(o[2]));
            return d == 0 || d == 2 || (o[0] == 1 && o[2] == 0);
        };
        List<int[]> plane = ExchangeJob.preview(WorldDir.UP, 3, ExchangerMode.PLANE, WorldDir.NORTH, match);
        List<int[]> linked = ExchangeJob.preview(WorldDir.UP, 3, ExchangerMode.LINKED, WorldDir.NORTH, match);
        assertEquals(1 + 1 + 16, plane.size());
        assertEquals(plane.size(), linked.size(), "the gap links the whole outer ring");
        java.util.function.Predicate<int[]> sealed = o -> {
            int d = Math.max(Math.abs(o[0]), Math.abs(o[2]));
            return d == 0 || d == 2;
        };
        assertEquals(1, ExchangeJob.preview(WorldDir.UP, 3, ExchangerMode.LINKED, WorldDir.NORTH, sealed).size());
    }

    @Test
    void passCountsAsReachedButNotSwapped() {
        ExchangeJob job = new ExchangeJob(WorldDir.UP, 2, ExchangerMode.LINKED, 1, WorldDir.NORTH);
        while (!job.finished()) {
            job.tick((dx, dy, dz, r) -> r == 1 ? ExchangeJob.Swap.PASS : ExchangeJob.Swap.DONE);
        }
        assertEquals(8, job.swapped());
    }

    @Test
    void tuningLoadsAndSettingsFollowIt() {
        List<String> errors = ExchangerTuning.load(Map.of("fieldframe:exchanger/default.json",
                "{\"ticks_per_ring\":4,\"tiers\":{\"redstone\":{\"max_radius\":5,\"default_radius\":2,\"modes\":[\"plane\",\"row\"]}}}"));
        assertTrue(errors.isEmpty(), errors.toString());
        assertEquals(4, ExchangerTuning.ticksPerRing());
        assertEquals(5, ExchangerTuning.tier(Tier.REDSTONE).maxRadius());
        assertEquals(EnderTechRulesDefaults.MAX, ExchangerTuning.tier(Tier.RESONANT).maxRadius());

        Map<String, Integer> m = new HashMap<>();
        ExchangerSettings.Store s = new ExchangerSettings.Store() {
            public boolean has(String k) {
                return m.containsKey(k);
            }

            public int get(String k, int d) {
                return m.getOrDefault(k, d);
            }

            public void put(String k, int v) {
                m.put(k, v);
            }
        };
        assertTrue(ExchangerSettings.stamp(s, Tier.REDSTONE));
        assertFalse(ExchangerSettings.stale(s, Tier.REDSTONE));
        assertEquals(2, ExchangerSettings.radius(s, Tier.REDSTONE));
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.RADIUS_MAX);
        assertEquals(5, ExchangerSettings.radius(s, Tier.REDSTONE));
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.RANGE_CYCLE);
        assertEquals(1, ExchangerSettings.radius(s, Tier.REDSTONE), "range cycle wraps past the max");
        assertEquals(ExchangerMode.PLANE, ExchangerSettings.mode(s, Tier.REDSTONE));
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.MODE_NEXT);
        assertEquals(ExchangerMode.ROW, ExchangerSettings.mode(s, Tier.REDSTONE), "disallowed modes are skipped");
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.OPTION_BASE + 2);
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.OPTION_BASE + 3);
        assertTrue(ExchangerSettings.option(s, ExchangerSettings.VOID));
        assertFalse(ExchangerSettings.option(s, ExchangerSettings.DROP), "void turns drop off");
        ExchangerSettings.apply(s, Tier.REDSTONE, ExchangerSettings.FUZZY_SET_BASE + 30);
        assertEquals(30, ExchangerSettings.fuzzyPct(s));

        assertFalse(ExchangerTuning.load(Map.of("a", "{\"tiers\":{\"gold\":{}}}")).isEmpty());
        assertFalse(ExchangerTuning.load(Map.of("a", "{\"tiers\":{\"redstone\":{\"modes\":[\"spiral\"]}}}")).isEmpty());
    }

    private static final class EnderTechRulesDefaults {
        static final int MAX = dev.fieldframe.core.endertech.EnderTechRules.EXCHANGER_MAX_RADIUS;
    }
}
