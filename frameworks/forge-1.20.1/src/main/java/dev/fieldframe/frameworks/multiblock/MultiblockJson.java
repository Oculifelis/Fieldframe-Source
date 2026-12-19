package dev.fieldframe.frameworks.multiblock;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.api.multiblock.MultiblockDefinition;
import dev.fieldframe.frameworks.api.multiblock.ProcessBehaviour;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Reads a {@code fieldframe_frameworks/multiblocks} file. Throws IllegalArgumentException naming the problem. */
public final class MultiblockJson {
    private MultiblockJson() {
    }

    public static boolean isRemove(JsonObject o) {
        return o.has("remove") && o.get("remove").getAsBoolean();
    }

    public static MultiblockDefinition parse(JsonObject o) {
        FfId pattern = id(o, "pattern");
        if (pattern == null) {
            throw new IllegalArgumentException("no \"pattern\"");
        }
        FfId controller = id(o, "controller");
        Set<Character> sockets = new LinkedHashSet<>();
        if (o.has("sockets")) {
            JsonElement e = o.get("sockets");
            if (e.isJsonArray()) {
                e.getAsJsonArray().forEach(x -> addLetters(sockets, x.getAsString()));
            } else {
                addLetters(sockets, e.getAsString());
            }
        }
        Map<String, Integer> roles = new LinkedHashMap<>();
        if (o.has("roles")) {
            for (Map.Entry<String, JsonElement> r : o.getAsJsonObject("roles").entrySet()) {
                JsonElement v = r.getValue();
                int min;
                if (v.isJsonObject()) {
                    JsonObject ro = v.getAsJsonObject();
                    min = ro.has("min") ? ro.get("min").getAsInt() : 1;
                } else {
                    min = v.getAsInt();
                }
                if (min < 0) {
                    throw new IllegalArgumentException("role " + r.getKey() + ": min below 0");
                }
                roles.put(r.getKey(), min);
            }
        }
        MultiblockDefinition.Storage storage = MultiblockDefinition.Storage.DEFAULT;
        if (o.has("storage")) {
            JsonObject s = o.getAsJsonObject("storage");
            storage = new MultiblockDefinition.Storage(
                    s.has("slots") ? s.get("slots").getAsInt() : storage.slots(),
                    s.has("mb") ? s.get("mb").getAsLong() : storage.mb(),
                    s.has("rf") ? s.get("rf").getAsLong() : storage.rf());
        }
        MultiblockDefinition.Behaviour behaviour = MultiblockDefinition.Behaviour.NONE;
        if (o.has("process")) {
            JsonObject p = o.getAsJsonObject("process");
            FfId family = id(p, "family");
            if (family == null) {
                throw new IllegalArgumentException("process has no \"family\"");
            }
            behaviour = new ProcessBehaviour(family,
                    p.has("speed") ? p.get("speed").getAsDouble() : 1.0,
                    p.has("parallel") ? p.get("parallel").getAsInt() : 1);
        }
        return new MultiblockDefinition(pattern, controller, sockets, roles, storage, behaviour);
    }

    private static void addLetters(Set<Character> out, String s) {
        for (char c : s.toCharArray()) {
            out.add(c);
        }
    }

    private static FfId id(JsonObject o, String key) {
        if (!o.has(key)) {
            return null;
        }
        FfId id = FfId.tryParse(o.get(key).getAsString());
        if (id == null) {
            throw new IllegalArgumentException("\"" + key + "\" is not an id: " + o.get(key));
        }
        return id;
    }
}
