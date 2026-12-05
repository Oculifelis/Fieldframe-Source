package dev.fieldframe.core.material;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.process.ProcessRecipe;
import dev.fieldframe.api.resource.ItemVariant;
import dev.fieldframe.api.resource.TagLookup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Recipe folds: another mod's machine recipes read live from the loaded recipes and run in a Fieldframe module, so its
 * own machine is not needed. Each fold names a foreign recipe type and the Fieldframe family that takes it over, from
 * {@code data/<ns>/fieldframe/recipe_folds/*.json} (files apply in id order; a later file replaces a type's whole entry):
 * <pre>
 * { "folds": {
 *     "railcraft:crushing": { "family": "fieldframe:crushing", "default_time": 100, "time_scale": 1.0,
 *                            "energy": 24, "chance_outputs": true },
 *     "railcraft:coking":  { "family": "fieldframe:pyrolysis", "time_scale": 0.5, "energy": 20,
 *                            "fluid_field": "creosoteOutput", "fluid": "railcraft:creosote" },
 *     "railcraft:blasting": { "enabled": false } } }
 * </pre>
 * Optional keys: {@code min_time} / {@code max_time} (ticks, default 20 / 2400), {@code fluid_scale} (default 1),
 * {@code byproduct_field} + {@code byproduct} (an extra item whose count is read from that field),
 * {@code on_conflict}: {@code "skip"} (default; a Fieldframe recipe in the same family that already takes the input wins)
 * or {@code "add"}. Folded recipes get the id {@code fieldframe:<family path>/<namespace>/<path>}: a pack recipe with
 * that id replaces it and {@code fieldframe/recipe_filters} can remove it. Until data loads (a client on a remote
 * server) the built-in {@link #DEFAULTS} apply; they match the shipped {@code recipe_folds/railcraft.json}.
 */
public final class RecipeFolds {
    public enum Conflict { SKIP, ADD }

    public record Fold(String type, FfId family, double timeScale, int defaultTime, int minTime, int maxTime, int energy,
                       boolean chanceOutputs, String fluidField, String fluid, double fluidScale,
                       String byproductField, String byproduct, Conflict conflict) {
        public Fold {
            if (FfId.tryParse(type) == null) {
                throw new IllegalArgumentException("bad recipe type '" + type + "'");
            }
            if (!(timeScale > 0) || timeScale > 100 || !(fluidScale > 0) || fluidScale > 100) {
                throw new IllegalArgumentException(type + ": time_scale and fluid_scale must be in (0, 100]");
            }
            if (minTime < 1 || maxTime < minTime || maxTime > 72_000 || defaultTime < 1) {
                throw new IllegalArgumentException(type + ": bad time limits");
            }
            if (energy < 0 || energy > 1_000_000) {
                throw new IllegalArgumentException(type + ": energy");
            }
            if ((fluidField == null) != (fluid == null) || (byproductField == null) != (byproduct == null)) {
                throw new IllegalArgumentException(type + ": fluid_field needs fluid, byproduct_field needs byproduct");
            }
        }
    }

    /** What the platform knows about the running game while converting. */
    public interface Lookup {
        /** The item id key Fieldframe's recipe results use on this edition ("id" or "item"). */
        String resultKey();

        /** The first item in an item tag, or null when the tag is empty or unknown. */
        String firstInTag(String tag);

        boolean itemExists(String id);

        boolean fluidExists(String id);
    }

    public static final Map<String, Fold> DEFAULTS = defaults();

    private static volatile Map<String, Fold> table = DEFAULTS;

    private RecipeFolds() {
    }

    private static Map<String, Fold> defaults() {
        Map<String, Fold> m = new LinkedHashMap<>();
        m.put("railcraft:crushing", new Fold("railcraft:crushing", FfId.ff("crushing"), 1.0, 100, 20, 2400, 24,
                true, null, null, 1.0, null, null, Conflict.SKIP));
        m.put("railcraft:coking", new Fold("railcraft:coking", FfId.ff("pyrolysis"), 0.5, 1800, 20, 2400, 20,
                true, "creosoteOutput", "railcraft:creosote", 1.0, null, null, Conflict.SKIP));
        m.put("railcraft:blasting", new Fold("railcraft:blasting", FfId.ff("heating"), 0.25, 1280, 20, 2400, 20,
                true, null, null, 1.0, "slagOutput", "railcraft:slag", Conflict.SKIP));
        return java.util.Collections.unmodifiableMap(m);
    }

    /** Loads the data files (id to JSON text); returns one message per file that was skipped. */
    public static List<String> load(Map<String, String> files) {
        Map<String, Fold> next = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        new TreeMap<>(files).forEach((id, json) -> {
            try {
                next.putAll(parse(JsonParser.parseString(json).getAsJsonObject()));
            } catch (RuntimeException ex) {
                errors.add(id + ": " + ex.getMessage());
            }
        });
        table = java.util.Collections.unmodifiableMap(next);
        return errors;
    }

    /** Restores the built-in table (tests, and a client that never received data). */
    public static void reset() {
        table = DEFAULTS;
    }

    /** One file's folds; a type with {@code "enabled": false} maps to null (removes it). */
    public static Map<String, Fold> parse(JsonObject root) {
        Map<String, Fold> out = new LinkedHashMap<>();
        if (!root.has("folds") || !root.get("folds").isJsonObject()) {
            throw new IllegalArgumentException("missing 'folds' object");
        }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("folds").entrySet()) {
            String type = e.getKey();
            JsonObject o = e.getValue().getAsJsonObject();
            if (o.has("enabled") && !o.get("enabled").getAsBoolean()) {
                out.put(type, null);
                continue;
            }
            if (!o.has("family")) {
                throw new IllegalArgumentException(type + ": missing 'family'");
            }
            FfId family = FfId.tryParse(o.get("family").getAsString());
            if (family == null) {
                throw new IllegalArgumentException(type + ": bad family");
            }
            String conflict = str(o, "on_conflict", "skip");
            if (!conflict.equals("skip") && !conflict.equals("add")) {
                throw new IllegalArgumentException(type + ": on_conflict must be 'skip' or 'add'");
            }
            out.put(type, new Fold(type, family, dbl(o, "time_scale", 1.0), integer(o, "default_time", 100),
                    integer(o, "min_time", 20), integer(o, "max_time", 2400), integer(o, "energy", 20),
                    !o.has("chance_outputs") || o.get("chance_outputs").getAsBoolean(),
                    str(o, "fluid_field", null), str(o, "fluid", null), dbl(o, "fluid_scale", 1.0),
                    str(o, "byproduct_field", null), str(o, "byproduct", null),
                    conflict.equals("add") ? Conflict.ADD : Conflict.SKIP));
        }
        return out;
    }

    /** Enabled folds by foreign recipe type. */
    public static List<Fold> all() {
        List<Fold> out = new ArrayList<>();
        table.values().forEach(f -> {
            if (f != null) {
                out.add(f);
            }
        });
        return out;
    }

    /** The Fieldframe id a folded recipe gets. */
    public static FfId foldedId(Fold f, String sourceId) {
        FfId src = FfId.parse(sourceId);
        return FfId.of("fieldframe", f.family().path() + "/" + src.namespace() + "/" + src.path());
    }

    /**
     * Converts one foreign recipe (as JSON, the shape its own codec writes) into a Fieldframe recipe JSON with
     * {@code family}, {@code inputs}, {@code results}, {@code fluid_result}, {@code duration} and {@code energy}.
     * Throws when the recipe has no usable input or result.
     */
    public static JsonObject convert(Fold f, JsonObject src, Lookup lookup) {
        JsonObject ff = new JsonObject();
        ff.addProperty("family", f.family().toString());
        JsonArray ins = new JsonArray();
        List<JsonElement> ingredients = new ArrayList<>();
        if (src.has("ingredient")) {
            ingredients.add(src.get("ingredient"));
        } else if (src.has("ingredients") && src.get("ingredients").isJsonArray()) {
            src.getAsJsonArray("ingredients").forEach(ingredients::add);
        }
        for (JsonElement ing : ingredients) {
            if (ins.size() >= ProcessRecipe.MAX_INPUTS) {
                break;
            }
            JsonObject in = new JsonObject();
            in.add("ingredient", ing);
            in.addProperty("count", 1);
            ins.add(in);
        }
        if (ins.isEmpty()) {
            throw new IllegalArgumentException("no input");
        }
        ff.add("inputs", ins);

        record Out(String id, int count, double chance) {
        }
        List<Out> outs = new ArrayList<>();
        if (src.has("outputs") && src.get("outputs").isJsonArray()) {
            for (JsonElement el : src.getAsJsonArray("outputs")) {
                JsonObject o = el.getAsJsonObject();
                double p = o.has("probability") ? o.get("probability").getAsDouble() : o.has("chance") ? o.get("chance").getAsDouble() : 1.0;
                int count = o.has("count") ? o.get("count").getAsInt() : o.has("quantity") ? o.get("quantity").getAsInt() : 1;
                String id = itemId(o.has("result") ? o.get("result") : o.get("output"), lookup);
                if (id != null && p > 0 && count > 0) {
                    outs.add(new Out(id, Math.min(64, count), Math.min(1.0, p)));
                }
            }
        }
        if (src.has("result")) {
            JsonElement r = src.get("result");
            String id = itemId(r, lookup);
            int count = r.isJsonObject() && r.getAsJsonObject().has("count") ? r.getAsJsonObject().get("count").getAsInt() : 1;
            if (id != null && count > 0) {
                outs.add(0, new Out(id, Math.min(64, count), 1.0));
            }
        }
        if (f.byproductField() != null && src.has(f.byproductField()) && lookup.itemExists(f.byproduct())) {
            int n = src.get(f.byproductField()).getAsInt();
            if (n > 0) {
                outs.add(new Out(f.byproduct(), Math.min(64, n), 1.0));
            }
        }
        if (!f.chanceOutputs()) {
            List<Out> sure = outs.stream().filter(o -> o.chance() >= 1.0).toList();
            outs = new ArrayList<>(sure.isEmpty() && !outs.isEmpty() ? List.of(new Out(outs.get(0).id(), outs.get(0).count(), 1.0)) : sure);
        }
        // Certain products first, then the likeliest; a module holds at most MAX_RESULTS.
        outs.sort(Comparator.comparingDouble((Out o) -> -o.chance()));
        if (outs.size() > ProcessRecipe.MAX_RESULTS) {
            outs = new ArrayList<>(outs.subList(0, ProcessRecipe.MAX_RESULTS));
        }
        JsonArray results = new JsonArray();
        for (Out o : outs) {
            JsonObject r = new JsonObject();
            r.addProperty(lookup.resultKey(), o.id());
            r.addProperty("count", o.count());
            if (o.chance() < 1.0) {
                r.addProperty("chance", (float) Math.max(0.0001, o.chance()));
            }
            results.add(r);
        }

        JsonObject fluidOut = null;
        if (f.fluidField() != null && src.has(f.fluidField()) && lookup.fluidExists(f.fluid())) {
            JsonElement fe = src.get(f.fluidField());
            int raw = fe.isJsonPrimitive() ? fe.getAsInt() : fe.getAsJsonObject().has("amount") ? fe.getAsJsonObject().get("amount").getAsInt() : 0;
            int amount = (int) Math.min(64_000, Math.round(raw * f.fluidScale()));
            if (amount > 0) {
                fluidOut = new JsonObject();
                fluidOut.addProperty("fluid", f.fluid());
                fluidOut.addProperty("amount", amount);
            }
        }
        if (results.isEmpty() && fluidOut == null) {
            throw new IllegalArgumentException("no result");
        }
        ff.add("results", results);
        if (fluidOut != null) {
            ff.add("fluid_result", fluidOut);
        }
        ff.addProperty("duration", duration(f, src));
        ff.addProperty("energy", f.energy());
        return ff;
    }

    /** The foreign recipe's time (cookingTime, processTime, time) scaled and clamped; default_time when it has none. */
    public static int duration(Fold f, JsonObject src) {
        int raw = f.defaultTime();
        for (String k : new String[]{"cookingTime", "cookingtime", "processTime", "process_time", "time", "duration"}) {
            if (src.has(k) && src.get(k).isJsonPrimitive()) {
                raw = src.get(k).getAsInt();
                break;
            }
        }
        long t = Math.round(raw * f.timeScale());
        return (int) Math.max(f.minTime(), Math.min(f.maxTime(), t));
    }

    /** An output as an item id: "ns:id", "#ns:tag", {"item"}, {"id"}, {"tag"} or a list of those (first usable). */
    static String itemId(JsonElement e, Lookup lookup) {
        if (e == null || e.isJsonNull()) {
            return null;
        }
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) {
                String id = itemId(x, lookup);
                if (id != null) {
                    return id;
                }
            }
            return null;
        }
        if (e.isJsonPrimitive()) {
            String s = e.getAsString();
            if (s.startsWith("#")) {
                return lookup.firstInTag(s.substring(1));
            }
            return lookup.itemExists(s) ? s : null;
        }
        JsonObject o = e.getAsJsonObject();
        if (o.has("tag")) {
            return lookup.firstInTag(o.get("tag").getAsString());
        }
        String id = o.has("id") ? o.get("id").getAsString() : o.has("item") ? o.get("item").getAsString() : null;
        return id != null && lookup.itemExists(id) ? id : null;
    }

    /**
     * Whether a recipe already in the family takes any example input of the folded recipe (its first item input),
     * so the folded one would compete with it.
     */
    public static boolean conflicts(ProcessRecipe folded, List<ProcessRecipe> existing, TagLookup tags) {
        if (folded.itemInputs().isEmpty() || existing == null) {
            return false;
        }
        List<ItemVariant> examples = folded.itemInputs().get(0).examples();
        for (ProcessRecipe r : existing) {
            for (ProcessRecipe.ItemInput in : r.itemInputs()) {
                if (!in.consumed()) {
                    continue;
                }
                for (ItemVariant v : examples) {
                    if (in.matcher().test(v, tags)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }

    private static int integer(JsonObject o, String k, int def) {
        return o.has(k) ? o.get(k).getAsInt() : def;
    }

    private static double dbl(JsonObject o, String k, double def) {
        return o.has(k) ? o.get(k).getAsDouble() : def;
    }
}
