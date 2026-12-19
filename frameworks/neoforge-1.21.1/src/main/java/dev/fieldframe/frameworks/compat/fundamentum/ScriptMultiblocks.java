package dev.fieldframe.frameworks.compat.fundamentum;

import com.fundamentum.multiblock.Multiblocks;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.Frameworks;
import dev.fieldframe.frameworks.api.multiblock.MultiblockDefinition;
import dev.fieldframe.frameworks.multiblock.MultiblockJson;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Pattern machines from scripts. On every data reload the script event runs once, while Fundamentum loads its patterns:
 * inline shapes go into Fundamentum's pattern table as built-in entries (so a datapack file with the same id still
 * wins), and the definitions are applied after the datapack definitions. Loader-neutral; the KubeJS plugin feeds it.
 */
public final class ScriptMultiblocks {
    private ScriptMultiblocks() {
    }

    /** What a script event fills in. */
    public static final class Collector {
        final Map<FfId, JsonObject> definitions = new LinkedHashMap<>();
        final Map<FfId, JsonObject> patterns = new LinkedHashMap<>();
        final List<FfId> removed = new ArrayList<>();

        /** Starts (or replaces) a machine. */
        public Builder create(String id) {
            FfId key = parse(id);
            removed.remove(key);
            Builder b = new Builder(key);
            definitions.put(key, b.def);
            return b;
        }

        public void remove(String id) {
            FfId key = parse(id);
            definitions.remove(key);
            patterns.remove(key);
            removed.add(key);
        }

        /** One machine. Letters in {@link #layer} rows: {@code ' '} any block, {@code '.'} air. The controller is {@code K} (the Pattern Controller unless {@link #controller} names another block). */
        public final class Builder {
            private final FfId id;
            final JsonObject def = new JsonObject();
            private JsonObject shape;
            private String controllerBlock = "fieldframe_frameworks:pattern_controller";

            Builder(FfId id) {
                this.id = id;
                def.addProperty("pattern", id.toString());
            }

            private JsonObject shape() {
                if (shape == null) {
                    shape = new JsonObject();
                    shape.add("layers", new JsonArray());
                    shape.add("key", new JsonObject());
                    shape.getAsJsonObject("key").addProperty("K", controllerBlock);
                    shape.addProperty("controller", "K");
                    shape.addProperty("rotate", true);
                    shape.addProperty("mirror", false);
                    patterns.put(id, shape);
                    def.addProperty("pattern", id.toString());
                }
                return shape;
            }

            private JsonObject key() {
                return shape().getAsJsonObject("key");
            }

            /** One horizontal layer, bottom first; each row runs west to east, rows north to south. */
            public Builder layer(String... rows) {
                JsonArray layer = new JsonArray();
                for (String r : rows) {
                    layer.add(r);
                }
                shape().getAsJsonArray("layers").add(layer);
                return this;
            }

            /** A letter takes this block or {@code #tag}. */
            public Builder where(String letter, String block) {
                key().addProperty(letter(letter), block);
                return this;
            }

            /** A letter takes Frame Casing (or {@code block}) and becomes a module socket. */
            public Builder socket(String letter, String block) {
                where(letter, block);
                addSocket(letter(letter));
                return this;
            }

            /** A letter takes any block with this frame component role ({@code #fieldframe_frameworks:role/<role>}). */
            public Builder role(String letter, String role) {
                String c = letter(letter);
                key().addProperty(c, "#fieldframe_frameworks:role/" + role);
                roleOf.put(c, role);
                return this;
            }

            private final Map<String, String> roleOf = new LinkedHashMap<>();

            /** At least {@code count} blocks of the role a {@link #role} letter stands for, across the shape. */
            public Builder min(String letter, int count) {
                String role = roleOf.get(letter(letter));
                if (role == null) {
                    throw new IllegalArgumentException("min('" + letter + "'): give the letter a role first");
                }
                return minRole(role, count);
            }

            /** At least {@code count} blocks of a frame component role across the shape. */
            public Builder minRole(String role, int count) {
                if (!def.has("roles")) {
                    def.add("roles", new JsonObject());
                }
                def.getAsJsonObject("roles").addProperty(role, count);
                return this;
            }

            /** A letter must be air. */
            public Builder air(String letter) {
                key().addProperty(letter(letter), "minecraft:air");
                return this;
            }

            /** The controller's letter (default {@code K}). */
            public Builder controllerLetter(String letter) {
                JsonObject key = key();
                key.remove(shape.get("controller").getAsString());
                shape.addProperty("controller", letter(letter));
                key.addProperty(letter, controllerBlock);
                return this;
            }

            /** A named controller block instead of the shared Pattern Controller. */
            public Builder controller(String block) {
                def.addProperty("controller", block);
                controllerBlock = block;
                if (shape != null) {
                    key().addProperty(shape.get("controller").getAsString(), block);
                }
                return this;
            }

            /** Whether the shape may be built facing any way (default yes) or mirrored (default no). */
            public Builder turns(boolean rotate, boolean mirror) {
                shape().addProperty("rotate", rotate);
                shape().addProperty("mirror", mirror);
                return this;
            }

            /** Uses an existing Fundamentum pattern instead of an inline shape. */
            public Builder pattern(String patternId) {
                patterns.remove(id);
                shape = null;
                def.addProperty("pattern", parse(patternId).toString());
                return this;
            }

            /** Letters of an existing pattern that become sockets. */
            public Builder sockets(String letters) {
                for (char c : letters.toCharArray()) {
                    addSocket(String.valueOf(c));
                }
                return this;
            }

            private void addSocket(String c) {
                if (!def.has("sockets")) {
                    def.add("sockets", new JsonArray());
                }
                JsonArray a = def.getAsJsonArray("sockets");
                for (int i = 0; i < a.size(); i++) {
                    if (a.get(i).getAsString().equals(c)) {
                        return;
                    }
                }
                a.add(c);
            }

            /** Runs this process family's recipes. {@code speed} and {@code parallel} may be null. */
            public Builder process(String family, Number speed, Number parallel) {
                JsonObject p = new JsonObject();
                p.addProperty("family", family);
                if (speed != null) {
                    p.addProperty("speed", speed.doubleValue());
                }
                if (parallel != null) {
                    p.addProperty("parallel", parallel.intValue());
                }
                def.add("process", p);
                return this;
            }

            public Builder process(String family) {
                return process(family, null, null);
            }

            /** As {@link #process(String, Number, Number)} with a script object {@code {speed, parallel}}. */
            public Builder process(String family, Map<?, ?> options) {
                Object speed = options == null ? null : options.get("speed");
                Object parallel = options == null ? null : options.get("parallel");
                return process(family, speed instanceof Number n ? n : null, parallel instanceof Number n ? n : null);
            }

            /** Base shared storage: slots per lane (1..27), mB per tank, RF. */
            public Builder storage(int slots, long mb, long rf) {
                JsonObject s = new JsonObject();
                s.addProperty("slots", slots);
                s.addProperty("mb", mb);
                s.addProperty("rf", rf);
                def.add("storage", s);
                return this;
            }
        }
    }

    private static String letter(String s) {
        if (s == null || s.length() != 1) {
            throw new IllegalArgumentException("a pattern letter is one character, not '" + s + "'");
        }
        return s;
    }

    private static FfId parse(String id) {
        FfId f = FfId.tryParse(id);
        if (f == null) {
            throw new IllegalArgumentException("not an id: " + id);
        }
        return f;
    }

    private static volatile Collector last = new Collector();
    private static boolean installed;

    /**
     * Hooks scripts in. {@code event} posts the script event into a collector; it runs once per data reload on the
     * reload thread. Frameworks owns Fundamentum's built-in pattern slot for this.
     */
    public static synchronized void install(Consumer<Collector> event) {
        if (installed) {
            return;
        }
        installed = true;
        Multiblocks.TABLE.builtins(() -> {
            Collector c = new Collector();
            try {
                event.accept(c);
            } catch (RuntimeException e) {
                Frameworks.LOG.warn("Multiblock script failed: {}", e.toString());
            }
            last = c;
            Map<ResourceLocation, JsonObject> out = new LinkedHashMap<>();
            c.patterns.forEach((id, json) -> out.put(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()), json));
            return out;
        });
        dev.fieldframe.frameworks.api.multiblock.Multiblocks.addContributor(sink -> {
            Collector c = last;
            c.removed.forEach(sink::remove);
            c.definitions.forEach((id, json) -> {
                try {
                    MultiblockDefinition d = MultiblockJson.parse(json);
                    FundamentumMultiblocks.check(d);
                    sink.define(id, d);
                } catch (RuntimeException e) {
                    Frameworks.LOG.warn("Skipping script multiblock {}: {}", id, e.getMessage());
                }
            });
        });
    }
}
