package dev.fieldframe.frameworks.api.multiblock;

import dev.fieldframe.api.id.FfId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The pattern multiblock machines. Built-in ones are registered in Java; datapacks
 * ({@code data/<ns>/fieldframe_frameworks/multiblocks/<name>.json}) and then contributors (Java addons, scripts) change
 * them on every data reload. Shapes are Fundamentum patterns, so machines only form with Fundamentum installed;
 * registering without it is harmless.
 */
public final class Multiblocks {
    private Multiblocks() {
    }

    /** Changes made after the datapack files on every data reload. */
    public interface Sink {
        void define(FfId id, MultiblockDefinition definition);

        void remove(FfId id);
    }

    private static final Map<FfId, MultiblockDefinition> REGISTERED = new LinkedHashMap<>();
    private static final List<Consumer<Sink>> CONTRIBUTORS = new CopyOnWriteArrayList<>();
    private static volatile Map<FfId, MultiblockDefinition> effective = Map.of();
    private static volatile int revision;

    /** Registers (or replaces) a built-in machine. Takes effect at the next data load. */
    public static synchronized void register(FfId id, MultiblockDefinition definition) {
        REGISTERED.put(id, definition);
    }

    /** Adds a contributor that runs after the datapack files on every data reload. */
    public static void addContributor(Consumer<Sink> contributor) {
        CONTRIBUTORS.add(contributor);
    }

    /** The effective machine with this id, or null. */
    public static MultiblockDefinition get(FfId id) {
        return effective.get(id);
    }

    /** Every effective machine by id. */
    public static Map<FfId, MultiblockDefinition> all() {
        return effective;
    }

    /** The first machine whose pattern is {@code pattern}, or null. */
    public static Map.Entry<FfId, MultiblockDefinition> forPattern(FfId pattern) {
        for (Map.Entry<FfId, MultiblockDefinition> e : effective.entrySet()) {
            if (e.getValue().pattern().equals(pattern)) {
                return e;
            }
        }
        return null;
    }

    /** Goes up by one every time the effective set changes. */
    public static int revision() {
        return revision;
    }

    /**
     * Rebuilds the effective set: built-ins, then the datapack layer (a {@code null} value removes), then contributors.
     * Frameworks calls this on every data reload.
     */
    public static void rebuild(Map<FfId, MultiblockDefinition> data, Consumer<String> log) {
        Map<FfId, MultiblockDefinition> m;
        synchronized (Multiblocks.class) {
            m = new LinkedHashMap<>(REGISTERED);
        }
        data.forEach((id, d) -> {
            if (d == null) {
                m.remove(id);
            } else {
                m.put(id, d);
            }
        });
        Sink sink = new Sink() {
            @Override
            public void define(FfId id, MultiblockDefinition definition) {
                m.put(id, definition);
            }

            @Override
            public void remove(FfId id) {
                m.remove(id);
            }
        };
        for (Consumer<Sink> c : CONTRIBUTORS) {
            try {
                c.accept(sink);
            } catch (RuntimeException e) {
                log.accept("multiblock contributor failed: " + e);
            }
        }
        effective = Collections.unmodifiableMap(m);
        revision++;
    }
}
