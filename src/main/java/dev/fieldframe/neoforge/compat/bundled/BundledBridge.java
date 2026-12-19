package dev.fieldframe.neoforge.compat.bundled;

import dev.fieldframe.neoforge.adapter.Dirs;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bundled cable glue for the Bundled Port, present only with MoreRed or Project Red Transmission. Both mods are reached
 * through reflection so neither is needed to build or run.
 */
public final class BundledBridge {
    private static final Logger LOG = LoggerFactory.getLogger("fieldframe");
    private static final List<Reader> READERS = new CopyOnWriteArrayList<>();
    private static BlockCapability<?, ?> moreRedCap;
    private static Class<?> moreRedSupplier;

    private BundledBridge() {
    }

    /** Reads the 16 colours a cable on {@code side} of {@code pos} feeds in; null when it finds no cable. */
    private interface Reader {
        int[] read(Level level, BlockPos pos, Direction side) throws Exception;
    }

    /** Called from common setup (main thread). */
    public static void init() {
        if (ModList.get().isLoaded("morered")) {
            try {
                initMoreRed();
            } catch (Throwable t) {
                LOG.warn("Bundled Port: MoreRed link failed", t);
            }
        }
        if (ModList.get().isLoaded("projectred_transmission")) {
            try {
                initProjectRed();
            } catch (Throwable t) {
                LOG.warn("Bundled Port: Project Red link failed", t);
            }
        }
    }

    /** Max of every linked mod's cable on that side (16 values, 0..15), or null when none is there. */
    public static int[] input(Level level, BlockPos pos, Direction side) {
        int[] best = null;
        for (Reader r : READERS) {
            int[] v;
            try {
                v = r.read(level, pos, side);
            } catch (Throwable t) {
                v = null;
            }
            if (v == null) {
                continue;
            }
            if (best == null) {
                best = v;
            } else {
                for (int i = 0; i < 16; i++) {
                    best[i] = Math.max(best[i], v[i]);
                }
            }
        }
        return best;
    }

    static int[] output(BlockGetter level, BlockPos pos, Direction side) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof ChassisBlockEntity c)) {
            return null;
        }
        return c.core().bundledOutput(Dirs.toWorld(side));
    }

    static boolean hasPort(BlockGetter level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof ChassisBlockEntity c && c.core().hasBundledPort(Dirs.toWorld(side));
    }

    // ------------------------------------------------------------------ MoreRed (power 0..31 per colour)

    private static void initMoreRed() throws Exception {
        Class<?> api = Class.forName("commoble.morered.api.MoreRedAPI");
        moreRedCap = (BlockCapability<?, ?>) api.getField("CHANNELED_POWER_CAPABILITY").get(null);
        moreRedSupplier = Class.forName("commoble.morered.api.ChanneledPowerSupplier");
        Class<?> connector = Class.forName("commoble.morered.api.WireConnector");
        // canConnectToAdjacentWire(world, thisPos, thisState, wirePos, wireState, wireFace, directionToWire)
        Object conn = Proxy.newProxyInstance(connector.getClassLoader(), new Class<?>[]{connector}, (p, m, a) -> {
            if (m.getDeclaringClass() == Object.class) {
                return objectMethod(p, m, a);
            }
            return a != null && a.length == 7 && hasPort((BlockGetter) a[0], (BlockPos) a[1], (Direction) a[6]);
        });
        @SuppressWarnings("unchecked")
        Map<Block, Object> registry = (Map<Block, Object>) api.getMethod("getCableConnectabilityRegistry").invoke(null);
        registry.put(FfContent.CHASSIS.get(), conn);
        Method get = moreRedSupplier.getMethod("getPowerOnChannel", Level.class, BlockPos.class, BlockState.class, Direction.class, int.class);
        READERS.add((level, pos, side) -> {
            BlockPos np = pos.relative(side);
            if (!level.isLoaded(np)) {
                return null;
            }
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object sup = level.getCapability((BlockCapability) moreRedCap, np, side.getOpposite());
            if (sup == null) {
                return null;
            }
            BlockState state = level.getBlockState(pos);
            int[] v = new int[16];
            for (int ch = 0; ch < 16; ch++) {
                int raw = (Integer) get.invoke(sup, level, pos, state, null, ch);
                v[ch] = Math.max(0, Math.min(15, (raw - 1) / 2));
            }
            return v;
        });
        LOG.info("Bundled Port: linked to MoreRed");
    }

    /** Offers the MoreRed capability on chassis sides that hold a Bundled Port. Runs only when MoreRed linked. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void registerCapabilities(RegisterCapabilitiesEvent e) {
        if (!ModList.get().isLoaded("morered")) {
            return;
        }
        try {
            if (moreRedCap == null) {
                Class<?> api = Class.forName("commoble.morered.api.MoreRedAPI");
                moreRedCap = (BlockCapability<?, ?>) api.getField("CHANNELED_POWER_CAPABILITY").get(null);
                moreRedSupplier = Class.forName("commoble.morered.api.ChanneledPowerSupplier");
            }
            e.registerBlockEntity((BlockCapability) moreRedCap, FfContent.CHASSIS_BE.get(),
                    (be, side) -> supplier((ChassisBlockEntity) be, (Direction) side));
        } catch (Throwable t) {
            LOG.warn("Bundled Port: MoreRed capability failed", t);
        }
    }

    private static Object supplier(ChassisBlockEntity be, Direction side) {
        if (side == null || be.getLevel() == null || be.getLevel().isClientSide || !be.core().hasBundledPort(Dirs.toWorld(side))) {
            return null;
        }
        return Proxy.newProxyInstance(moreRedSupplier.getClassLoader(), new Class<?>[]{moreRedSupplier}, (p, m, a) -> {
            if (m.getDeclaringClass() == Object.class) {
                return objectMethod(p, m, a);
            }
            int ch = (Integer) a[4];
            int[] out = be.isRemoved() ? null : be.core().bundledOutput(Dirs.toWorld(side));
            int v = out == null || ch < 0 || ch >= 16 ? 0 : out[ch];
            // The cable takes one off whatever a neighbour supplies, so full strength reads back as 15.
            return v <= 0 ? 0 : v * 2 + 1;
        });
    }

    // ------------------------------------------------------------------ Project Red (0..255 per colour)

    private static void initProjectRed() throws Exception {
        Class<?> api = Class.forName("mrtjp.projectred.api.ProjectRedAPI");
        Object transmission = api.getField("transmissionAPI").get(null);
        if (transmission == null) {
            LOG.warn("Bundled Port: Project Red transmission API missing");
            return;
        }
        Class<?> tApi = Class.forName("mrtjp.projectred.api.ITransmissionAPI");
        Class<?> interaction = Class.forName("mrtjp.projectred.api.IBundledTileInteraction");
        // Each method takes (level, pos of this block, side of this block facing the cable).
        Object hook = Proxy.newProxyInstance(interaction.getClassLoader(), new Class<?>[]{interaction}, (p, m, a) -> {
            if (m.getDeclaringClass() == Object.class) {
                return objectMethod(p, m, a);
            }
            Level level = (Level) a[0];
            BlockPos pos = (BlockPos) a[1];
            Direction side = (Direction) a[2];
            return switch (m.getName()) {
                case "isValidInteractionFor" -> level.getBlockEntity(pos) instanceof ChassisBlockEntity;
                case "canConnectBundled" -> hasPort(level, pos, side);
                case "getBundledSignal" -> {
                    int[] out = output(level, pos, side);
                    if (out == null) {
                        yield null;
                    }
                    byte[] b = new byte[16];
                    for (int i = 0; i < 16; i++) {
                        b[i] = (byte) (Math.max(0, Math.min(15, out[i])) * 17);
                    }
                    yield b;
                }
                default -> null;
            };
        });
        tApi.getMethod("registerBundledTileInteraction", interaction).invoke(transmission, hook);
        Method in = tApi.getMethod("getBundledInput", Level.class, BlockPos.class, Direction.class);
        READERS.add((level, pos, side) -> {
            if (!level.isLoaded(pos.relative(side))) {
                return null;
            }
            byte[] b = (byte[]) in.invoke(transmission, level, pos, side);
            if (b == null) {
                return null;
            }
            int[] v = new int[16];
            for (int i = 0; i < 16 && i < b.length; i++) {
                v[i] = ((b[i] & 0xFF) + 16) / 17;
            }
            return v;
        });
        LOG.info("Bundled Port: linked to Project Red");
    }

    private static Object objectMethod(Object proxy, Method m, Object[] a) {
        return switch (m.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == a[0];
            default -> "FieldframeBundledPort";
        };
    }
}
