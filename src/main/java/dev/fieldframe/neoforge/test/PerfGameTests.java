package dev.fieldframe.neoforge.test;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.modules.BuiltinModules;
import dev.fieldframe.core.util.PerfProbe;
import dev.fieldframe.neoforge.Fieldframe;
import dev.fieldframe.neoforge.adapter.McItemVariant;
import dev.fieldframe.neoforge.adapter.NbtBridge;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.network.FfNetwork;
import dev.fieldframe.neoforge.network.InspectorData;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * In-game performance: N working chassis (heater + fuel engine) on a real server, each test in its own environment (so its own batch) so
 * the server tick time is not shared with other tests. Logs FIELDFRAME_PERF lines (see docs/performance.md).
 */
public final class PerfGameTests {
    /** Duration of the previous server tick in ms. */
    static double lastTickMs(GameTestHelper h) {
        var server = h.getLevel().getServer();
        long[] times = server.getTickTimesNanos();
        return times[(server.getTickCount() + times.length - 1) % times.length] / 1e6;
    }

    static int bytes(CompoundTag tag) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(out));
            return out.size();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void run(GameTestHelper h, int n) {
        List<ChassisBlockEntity> all = new ArrayList<>();
        double[] before = {0, 0};
        double[] after = {0, 0};
        // Ticks 5..44: server tick time before the chassis exist. Chassis placed at tick 45.
        // Ticks 105..264: tick time with N working chassis, and the exact cost of exactly those chassis.
        h.onEachTick(() -> {
            long t = h.getTick();
            if (t >= 5 && t < 45) {
                before[0] += lastTickMs(h);
                before[1]++;
            } else if (t >= 105 && t < 265) {
                after[0] += lastTickMs(h);
                after[1]++;
            }
        });
        h.runAtTickTime(45, () -> {
            for (int i = 0; i < n; i++) {
                BlockPos p = new BlockPos(i % 23, 1, i / 23);
                h.setBlock(p, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
                ChassisBlockEntity be = h.getBlockEntity(p, ChassisBlockEntity.class);
                be.core().energy().receive(16_000, false);
                be.core().install(LocalFace.TOP, FieldframeRegistry.module(BuiltinModules.HEATER), null);
                be.core().install(LocalFace.BOTTOM, FieldframeRegistry.module(BuiltinModules.FUEL_ENGINE), null);
                be.core().setBinding(LocalFace.BOTTOM, "fuel", 2);
                be.core().lane(0).insert(McItemVariant.of(new ItemStack(Items.RAW_IRON)), 64, false);
                be.core().lane(2).insert(McItemVariant.of(new ItemStack(Items.COAL)), 64, false);
                all.add(be);
                PerfProbe.TRACKED.add(be);
            }
        });
        long[] updates = {0};
        h.runAtTickTime(105, () -> {
            updates[0] = dev.fieldframe.core.util.MpProbe.CHASSIS_UPDATES.get();
            PerfProbe.reset();
            PerfProbe.enabled = n > 0; // an empty tracked set would time every chassis on the server
        });
        h.runAtTickTime(265, () -> {
            PerfProbe.enabled = false;
            PerfProbe.TRACKED.clear();
            double ns = PerfProbe.NANOS.get() / (double) Math.max(1, PerfProbe.TICKS.get());
            int updateTag = n == 0 ? 0 : bytes(all.get(0).getUpdateTag(h.getLevel().registryAccess()));
            int snapshot = n == 0 ? 0 : bytes(NbtBridge.toTag(InspectorData.build(all.get(0))));
            // Block updates of every chassis on the server in those 160 ticks (other tests' too, so an upper bound).
            double perSecond = n == 0 ? 0 : (dev.fieldframe.core.util.MpProbe.CHASSIS_UPDATES.get() - updates[0]) / (double) n / 8.0;
            double b = before[0] / Math.max(1, before[1]);
            double a = after[0] / Math.max(1, after[1]);
            Fieldframe.LOG.info("FIELDFRAME_PERF edition=neoforge-26.1.2 chassis={} mspt_before={} mspt_with={} mspt_delta={} chassis_ms_per_tick={} "
                            + "ns_per_chassis_tick={} chassis_ticks_timed={} be_update_bytes={} be_updates_per_chassis_second={} be_bytes_per_chassis_second={} "
                            + "inspector_snapshot_bytes={} inspector_bytes_per_second={}",
                    n, String.format("%.3f", b), String.format("%.3f", a), String.format("%.3f", a - b), String.format("%.3f", ns * n / 1e6),
                    Math.round(ns), PerfProbe.TICKS.get(), updateTag, String.format("%.3f", perSecond), Math.round(updateTag * perSecond), snapshot, snapshot * 20 / FfNetwork.SNAPSHOT_INTERVAL);
            h.assertTrue(n == 0 || PerfProbe.TICKS.get() == 160L * n, "timed exactly the test's chassis: " + PerfProbe.TICKS.get());
            h.succeed();
        });
    }

    public static void perfBaseline(GameTestHelper h) {
        run(h, 0);
    }

    public static void perf100(GameTestHelper h) {
        run(h, 100);
    }

    public static void perf500(GameTestHelper h) {
        run(h, 500);
    }

    // ------------------------------------------------------------------ busy factory (queue 15r)

    /** Controller program for the factory's control chassis: lane watches, a power alarm and a counter. */
    static final String FACTORY_PROGRAM = "reg n\n"
            + "when item a > 50% then set ch 1 = 15\n"
            + "when item a <= 50% then set ch 1 = 0\n"
            + "when power < 20% then set ch 2 = 15\n"
            + "when power >= 20% then set ch 2 = 0\n"
            + "when always then inc n\n";

    private static void install(ChassisBlockEntity be, LocalFace face, dev.fieldframe.api.id.FfId id, String key, String value) {
        dev.fieldframe.api.data.FfData cfg = null;
        if (key != null) {
            cfg = FieldframeRegistry.module(id).defaultConfig();
            cfg.putString(key, value);
        }
        var r = be.core().install(face, FieldframeRegistry.module(id), cfg);
        if (!r.ok()) {
            throw new IllegalStateException("install " + id + " failed: " + r);
        }
    }

    private static net.minecraft.world.level.block.entity.ChestBlockEntity chest(GameTestHelper h, BlockPos p, ItemStack fill, int slots) {
        h.setBlock(p, net.minecraft.world.level.block.Blocks.CHEST);
        var c = h.getBlockEntity(p, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        for (int i = 0; i < slots; i++) {
            c.setItem(i, fill.copy());
        }
        return c;
    }

    /**
     * 64 chassis on an 8x8 grid (3 apart, chests north and south of each), four kinds of 16:
     * ore lines (import port from a chest of raw iron and coal, crusher, heater, fuel engine, export port to a chest),
     * generators (fuel engine fed by an import port, solar collector, power terminal with nothing to feed),
     * control chassis (Controller program, resource sensor, signal terminal, indicator panel, import port), and
     * idle lines (an ore line whose input chest is empty). Same windows as {@link #run}; logs FIELDFRAME_PERF_FACTORY
     * plus one FIELDFRAME_PERF_MODULE line per module type: installed module-ticks, ticks it actually ran, ns spent.
     */
    public static void busyFactory(GameTestHelper h) {
        int n = 64;
        List<ChassisBlockEntity> all = new ArrayList<>();
        double[] before = {0, 0};
        double[] after = {0, 0};
        h.onEachTick(() -> {
            long t = h.getTick();
            if (t >= 5 && t < 45) {
                before[0] += lastTickMs(h);
                before[1]++;
            } else if (t >= 105 && t < 265) {
                after[0] += lastTickMs(h);
                after[1]++;
            }
        });
        h.runAtTickTime(45, () -> {
            for (int i = 0; i < n; i++) {
                int gx = i % 8;
                int gz = i / 8;
                BlockPos p = new BlockPos(gx * 3 + 1, 1, gz * 3 + 1);
                h.setBlock(p, FfContent.CHASSIS.get().defaultBlockState().setValue(ChassisBlock.FACING, Direction.NORTH));
                ChassisBlockEntity be = h.getBlockEntity(p, ChassisBlockEntity.class);
                be.core().energy().receive(16_000, false);
                int kind = i % 4;
                if (kind == 0 || kind == 3) {
                    // Ore line; kind 3 is the same line with an empty input chest.
                    if (kind == 0) {
                        var c = chest(h, p.north(), new ItemStack(Items.RAW_IRON, 64), 20);
                        for (int s = 20; s < 27; s++) {
                            c.setItem(s, new ItemStack(Items.COAL, 64));
                        }
                    } else {
                        chest(h, p.north(), ItemStack.EMPTY, 0);
                    }
                    chest(h, p.south(), ItemStack.EMPTY, 0);
                    install(be, LocalFace.FRONT, BuiltinModules.ITEM_PORT, "mode", "import");
                    install(be, LocalFace.TOP, BuiltinModules.CRUSHER, null, null);
                    install(be, LocalFace.LEFT, BuiltinModules.HEATER, null, null);
                    install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE, null, null);
                    install(be, LocalFace.BACK, BuiltinModules.ITEM_PORT, "mode", "export");
                    // Export the crusher's output lane, not the input lane the import port fills.
                    h.assertTrue(be.core().setBinding(LocalFace.BACK, "lane", 1).ok(), "bind export to lane 1");
                } else if (kind == 1) {
                    chest(h, p.north(), new ItemStack(Items.COAL, 64), 27);
                    install(be, LocalFace.FRONT, BuiltinModules.ITEM_PORT, "mode", "import");
                    install(be, LocalFace.BOTTOM, BuiltinModules.FUEL_ENGINE, null, null);
                    install(be, LocalFace.TOP, BuiltinModules.SOLAR, null, null);
                    install(be, LocalFace.BACK, BuiltinModules.POWER_TERMINAL, null, null);
                } else {
                    chest(h, p.north(), new ItemStack(Items.COBBLESTONE, 64), 10);
                    install(be, LocalFace.FRONT, BuiltinModules.ITEM_PORT, "mode", "import");
                    install(be, LocalFace.TOP, BuiltinModules.CONTROLLER, "program", FACTORY_PROGRAM);
                    install(be, LocalFace.LEFT, BuiltinModules.RESOURCE_SENSOR, null, null);
                    install(be, LocalFace.RIGHT, BuiltinModules.SIGNAL_TERMINAL, null, null);
                    install(be, LocalFace.BACK, BuiltinModules.INDICATOR, null, null);
                }
                all.add(be);
                PerfProbe.TRACKED.add(be);
            }
        });
        h.runAtTickTime(105, () -> {
            PerfProbe.reset();
            PerfProbe.enabled = true;
        });
        h.runAtTickTime(265, () -> {
            PerfProbe.enabled = false;
            PerfProbe.TRACKED.clear();
            double ns = PerfProbe.NANOS.get() / (double) Math.max(1, PerfProbe.TICKS.get());
            double b = before[0] / Math.max(1, before[1]);
            double a = after[0] / Math.max(1, after[1]);
            long moduleNanos = 0;
            for (var e : PerfProbe.MODULES.entrySet()) {
                long[] v = e.getValue();
                moduleNanos += v[2];
                Fieldframe.LOG.info("FIELDFRAME_PERF_MODULE edition=neoforge-26.1.2 module={} installed_ticks={} ran_ticks={} ran_pct={} ns_total={} ns_per_installed_tick={} ns_per_run={} woken_early={}",
                        e.getKey(), v[0], v[1], String.format("%.1f", 100.0 * v[1] / Math.max(1, v[0])), v[2], Math.round(v[2] / (double) Math.max(1, v[0])),
                        Math.round(v[2] / (double) Math.max(1, v[1])), v[3]);
            }
            int working = 0;
            for (ChassisBlockEntity be : all) {
                if (be.core().workingMask() != 0) {
                    working++;
                }
            }
            Fieldframe.LOG.info("FIELDFRAME_PERF_FACTORY edition=neoforge-26.1.2 chassis={} working_now={} mspt_before={} mspt_with={} mspt_delta={} "
                            + "chassis_ms_per_tick={} ns_per_chassis_tick={} module_share_pct={} chassis_ticks_timed={}",
                    n, working, String.format("%.3f", b), String.format("%.3f", a), String.format("%.3f", a - b),
                    String.format("%.4f", ns * n / 1e6), Math.round(ns), String.format("%.1f", 100.0 * moduleNanos / Math.max(1, PerfProbe.NANOS.get())),
                    PerfProbe.TICKS.get());
            PerfProbe.MODULES.clear();
            h.assertTrue(PerfProbe.TICKS.get() == 160L * n, "timed exactly the test's chassis: " + PerfProbe.TICKS.get());
            h.succeed();
        });
    }
}
