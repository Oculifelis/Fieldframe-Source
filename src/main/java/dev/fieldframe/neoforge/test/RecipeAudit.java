package dev.fieldframe.neoforge.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Walks every recipe file a namespace ships and reports the ones that would leave a player stuck: a recipe that did
 * not load (unknown item, bad tag) or one that names a tag with nothing in it. Recipes behind a load condition are
 * skipped, since they only load with the mod they need. Addons call this with their own namespace.
 */
public final class RecipeAudit {
    private static final Pattern TAG = Pattern.compile("#[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final String DIR = "recipe";

    private RecipeAudit() {
    }

    /** One line per problem, sorted; empty when every recipe of {@code namespace} loads and resolves. */
    public static List<String> problems(MinecraftServer server, String namespace) {
        Map<String, String> out = new TreeMap<>();
        int checked = 0;
        var files = server.getResourceManager().listResources(DIR,
                rl -> rl.getNamespace().equals(namespace) && rl.getPath().endsWith(".json"));
        for (var e : files.entrySet()) {
            String path = e.getKey().getPath();
            Identifier id = Identifier.fromNamespaceAndPath(namespace, path.substring(DIR.length() + 1, path.length() - 5));
            JsonObject json;
            try (Reader r = e.getValue().openAsReader()) {
                json = JsonParser.parseReader(r).getAsJsonObject();
            } catch (Exception ex) {
                out.put(id.toString(), id + ": unreadable (" + ex.getMessage() + ")");
                continue;
            }
            if (conditional(json)) {
                continue;
            }
            checked++;
            if (!loaded(server, id)) {
                out.put(id.toString(), id + ": did not load");
            }
            List<String> empty = new ArrayList<>();
            walk(json, empty);
            if (!empty.isEmpty()) {
                out.merge(id.toString(), id + ": empty tag " + String.join(", ", empty), (a, b) -> a + "; " + b);
            }
        }
        List<String> list = new ArrayList<>(out.values());
        if (checked == 0) {
            list.add(namespace + ": no recipes found");
        }
        return list;
    }

    /** Number of recipe files {@link #problems} checked, for the log line. */
    public static int count(MinecraftServer server, String namespace) {
        return server.getResourceManager().listResources(DIR,
                rl -> rl.getNamespace().equals(namespace) && rl.getPath().endsWith(".json")).size();
    }

    private static boolean conditional(JsonObject json) {
        for (String k : json.keySet()) {
            if (k.endsWith("conditions")) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean loaded(MinecraftServer server, Identifier id) {
        return server.getRecipeManager().recipeMap().byKey((ResourceKey) ResourceKey.create(Registries.RECIPE, id)) != null;
    }

    private static void walk(JsonElement el, List<String> empty) {
        if (el.isJsonObject()) {
            for (var en : el.getAsJsonObject().entrySet()) {
                String k = en.getKey();
                if (k.equals("type") || k.equals("pattern")) {
                    continue;
                }
                JsonElement v = en.getValue();
                if (k.equals("tag") && v.isJsonPrimitive()) {
                    check(v.getAsString(), empty);
                } else {
                    walk(v, empty);
                }
            }
        } else if (el.isJsonArray()) {
            for (JsonElement x : el.getAsJsonArray()) {
                walk(x, empty);
            }
        } else if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = el.getAsString();
            if (TAG.matcher(s).matches()) {
                check(s.substring(1), empty);
            }
        }
    }

    /** A tag counts if it has an entry in any registry an ingredient can name (items, fluids, blocks). */
    private static void check(String tag, List<String> empty) {
        Identifier t = Identifier.tryParse(tag);
        if (t == null) {
            empty.add("#" + tag + " (bad id)");
            return;
        }
        if (!has(BuiltInRegistries.ITEM, Registries.ITEM, t) && !has(BuiltInRegistries.FLUID, Registries.FLUID, t)
                && !has(BuiltInRegistries.BLOCK, Registries.BLOCK, t)) {
            empty.add("#" + tag);
        }
    }

    private static <T> boolean has(Registry<T> reg, ResourceKey<? extends Registry<T>> key, Identifier id) {
        return reg.getTagOrEmpty(TagKey.create(key, id)).iterator().hasNext();
    }
}
