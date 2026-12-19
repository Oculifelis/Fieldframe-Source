package dev.fieldframe.frameworks.compat.jade;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Turns report lines into JSON and back, so the server can send them as translation keys and arguments and the client
 * shows them in its own language. Kept apart from {@link FrameworksJadePlugin} so it loads without Jade (GameTests use it).
 */
public final class LineCodec {
    private LineCodec() {
    }

    /** A translatable component becomes {"k": key, "a": [args]}; anything else becomes its text. */
    public static JsonElement encode(Object o) {
        if (o instanceof Component c && c.getContents() instanceof TranslatableContents t) {
            JsonObject j = new JsonObject();
            j.addProperty("k", t.getKey());
            JsonArray a = new JsonArray();
            for (Object arg : t.getArgs()) {
                a.add(encode(arg));
            }
            j.add("a", a);
            return j;
        }
        return new JsonPrimitive(o instanceof Component c ? c.getString() : String.valueOf(o));
    }

    public static Object decode(JsonElement e) {
        if (e.isJsonObject()) {
            JsonObject j = e.getAsJsonObject();
            JsonArray a = j.getAsJsonArray("a");
            Object[] args = new Object[a.size()];
            for (int i = 0; i < args.length; i++) {
                args[i] = decode(a.get(i));
            }
            return Component.translatable(j.get("k").getAsString(), args);
        }
        return e.getAsString();
    }
}
