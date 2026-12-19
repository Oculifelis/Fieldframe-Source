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
 * {@code byproduct_field} + {@code byproduct} (an extra item whose count is read from that field; without
 * {@code byproduct} the field holds the item itself, with {@code byproduct_chance_field} a percent chance),
 * {@code fluid_field} alone (the field holds the fluid and amount). Recipe shapes other than Railcraft's are described
 * with field paths ({@code a.b} walks into objects, {@code a|b} takes the first one present): {@code inputs} (consumed
 * item inputs, an array field gives one input per entry), {@code catalysts} (kept inputs) with
 * {@code catalysts_consumed_if} ({@code {"mode":"press"}}: consumed when the recipe's field has that value),
 * {@code fluid_input}, {@code outputs} (lists of chance outputs), {@code results} (single certain outputs) and
 * {@code time_field}. Shaped recipes ({@code key} + {@code pattern}) count each key's uses as its input count.
 * {@code on_conflict}: {@code "skip"} (default; a Fieldframe recipe in the same family that already takes the input wins)
 * or {@code "add"}. Folded recipes get the id {@code fieldframe:<family path>/<namespace>/<path>}: a pack recipe with
 * that id replaces it and {@code fieldframe/recipe_filters} can remove it. Until data loads (a client on a remote
 * server) the built-in {@link #DEFAULTS} apply; they match the shipped {@code recipe_folds/railcraft.json}.
 */
public final class RecipeFolds {
    public enum Conflict { SKIP, ADD }

    public record Fold(String type, FfId family, double timeScale, int defaultTime, int minTime, int maxTime, int energy,
                       boolean chanceOutputs, String fluidField, String fluid, double fluidScale,
                       String byproductField, String byproduct, Conflict conflict, Shape shape) {
        public Fold(String type, FfId family, double timeScale, int defaultTime, int minTime, int maxTime, int energy,
                    boolean chanceOutputs, String fluidField, String fluid, double fluidScale,
                    String byproductField, String byproduct, Conflict conflict) {
            this(type, family, timeScale, defaultTime, minTime, maxTime, energy, chanceOutputs, fluidField, fluid, fluidScale,
                    byproductField, byproduct, conflict, Shape.NONE);
        }

        public Fold {
            shape = shape == null ? Shape.NONE : shape;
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
            if ((fluid != null && fluidField == null) || (byproduct != null && byproductField == null)) {
                throw new IllegalArgumentException(type + ": fluid needs fluid_field, byproduct needs byproduct_field");
            }
        }
    }

    /** Where a recipe shape keeps its parts; empty lists and nulls mean the Railcraft shape. */
    public record Shape(List<String> inputs, List<String> catalysts, Map<String, String> catalystsConsumedIf,
                        String fluidInput, List<String> outputs, List<String> results, String byproductChanceField,
                        String timeField) {
        public static final Shape NONE = new Shape(List.of(), List.of(), Map.of(), null, List.of(), List.of(), null, null);

        public Shape {
            inputs = List.copyOf(inputs);
            catalysts = List.copyOf(catalysts);
            catalystsConsumedIf = Map.copyOf(catalystsConsumedIf);
            outputs = List.copyOf(outputs);
            results = List.copyOf(results);
        }
    }

    /** How this edition's Fieldframe recipes write an ingredient. */
    public enum IngredientStyle {
        /** Leave the foreign recipe's ingredient JSON as it is. */
        PASS,
        /** 1.20.1: {@code {"item"}} / {@code {"tag"}}, with {@code forge:partial_nbt} when the source has nbt. */
        LEGACY,
        /** 1.21.1: {@code {"item"}} / {@code {"tag"}}. */
        OBJECT,
        /** 26.x: {@code "ns:id"} / {@code "#ns:tag"}. */
        STRING
    }

    /** What the platform knows about the running game while converting. */
    public interface Lookup {
        /** The item id key Fieldframe's recipe results use on this edition ("id" or "item"). */
        String resultKey();

        /** The first item in an item tag, or null when the tag is empty or unknown. */
        String firstInTag(String tag);

        boolean itemExists(String id);

        boolean fluidExists(String id);

        /** How ingredients are written on this edition. */
        default IngredientStyle ingredientStyle() {
            return IngredientStyle.PASS;
        }
    }

    public static final Map<String, Fold> DEFAULTS = defaults();

    private static volatile Map<String, Fold> table = DEFAULTS;

    private RecipeFolds() {
    }

    /** Every shipped {@code recipe_folds} file merged; RecipeFoldsTest checks the two stay equal. */
    private static final String SHIPPED = """
            {"folds":{
             "railcraft:crushing":{"family":"fieldframe:crushing","default_time":100,"time_scale":1.0,"energy":24,"chance_outputs":true},
             "railcraft:crusher":{"family":"fieldframe:crushing","default_time":100,"time_scale":1.0,"energy":24,"chance_outputs":true},
             "railcraft:coking":{"family":"fieldframe:pyrolysis","default_time":1800,"time_scale":0.5,"energy":20,
               "fluid_field":"creosoteOutput","fluid":"railcraft:creosote"},
             "railcraft:blasting":{"family":"fieldframe:heating","default_time":1280,"time_scale":0.25,"energy":20,
               "byproduct_field":"slagOutput","byproduct":"railcraft:slag"},
             "railcraft:rolling":{"family":"fieldframe:rolling","default_time":100,"energy":20,"results":["result"]},
             "occultism:crushing":{"family":"fieldframe:crushing","default_time":200,"energy":24,"time_field":"crushing_time",
               "results":["result"]},
             "complicated_bees:centrifuge":{"family":"fieldframe:separating","default_time":100,"energy":20,
               "inputs":["input"],"outputs":["outputs"]},
             "ae2:inscriber":{"family":"fieldframe:pressing","default_time":100,"energy":40,"inputs":["ingredients.middle"],
               "catalysts":["ingredients.top","ingredients.bottom"],"catalysts_consumed_if":{"mode":"press"},"results":["result"]},
             "evilcraft:blood_infuser":{"family":"fieldframe:transposing","default_time":200,"energy":20,
               "inputs":["input_item|item"],"fluid_input":"input_fluid|fluid","results":["output_item|result"]},
             "integrateddynamics:mechanical_squeezer":{"family":"fieldframe:pressing","default_time":40,"energy":20,
               "inputs":["input_item|item"],"outputs":["output_items|result.items"],"fluid_field":"output_fluid|result.fluid"},
             "growthcraft_cellar:fruit_press_recipe":{"family":"fieldframe:pressing","default_time":600,"time_scale":0.25,
               "energy":20,"time_field":"processing_time","inputs":["input_item"],"fluid_field":"output_fluid",
               "byproduct_field":"by_product","byproduct_chance_field":"by_product_chance"},
             "growthcraft_milk:cheese_press_recipe":{"family":"fieldframe:pressing","default_time":6000,"time_scale":0.1,
               "energy":20,"time_field":"processing_time","inputs":["ingredient"],"results":["result_item"]},
             "growthcraft_cellar:brew_kettle_recipe":{"family":"fieldframe:brewing","default_time":600,"time_scale":0.5,
               "energy":20,"time_field":"processing_time","inputs":["input_item"],"fluid_input":"input_fluid",
               "fluid_field":"output_fluid","byproduct_field":"by_product","byproduct_chance_field":"by_product_chance"}
            }}""";

    private static Map<String, Fold> defaults() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(parse(JsonParser.parseString(SHIPPED).getAsJsonObject())));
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
                    conflict.equals("add") ? Conflict.ADD : Conflict.SKIP, shape(o)));
        }
        return out;
    }

    private static Shape shape(JsonObject o) {
        Map<String, String> consumedIf = new LinkedHashMap<>();
        if (o.has("catalysts_consumed_if")) {
            o.getAsJsonObject("catalysts_consumed_if").entrySet().forEach(e -> consumedIf.put(e.getKey(), e.getValue().getAsString()));
        }
        return new Shape(strings(o, "inputs"), strings(o, "catalysts"), consumedIf, str(o, "fluid_input", null),
                strings(o, "outputs"), strings(o, "results"), str(o, "byproduct_chance_field", null), str(o, "time_field", null));
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (o.has(k)) {
            JsonElement e = o.get(k);
            if (e.isJsonArray()) {
                e.getAsJsonArray().forEach(x -> out.add(x.getAsString()));
            } else {
                out.add(e.getAsString());
            }
        }
        return out;
    }

    /** The value at a field path: {@code a.b} walks into objects, {@code a|b} takes the first present. */
    public static JsonElement at(JsonObject src, String path) {
        if (path == null) {
            return null;
        }
        for (String alt : path.split("\\|")) {
            JsonElement cur = src;
            for (String part : alt.split("\\.")) {
                if (cur == null || !cur.isJsonObject() || !cur.getAsJsonObject().has(part)) {
                    cur = null;
                    break;
                }
                cur = cur.getAsJsonObject().get(part);
            }
            if (cur != null && !cur.isJsonNull()) {
                return cur;
            }
        }
        return null;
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
     * {@code family}, {@code inputs}, {@code fluid_input}, {@code results}, {@code fluid_result}, {@code duration} and
     * {@code energy}. Throws when the recipe has no usable input or result.
     */
    public static JsonObject convert(Fold f, JsonObject src, Lookup lookup) {
        Shape sh = f.shape();
        JsonObject ff = new JsonObject();
        ff.addProperty("family", f.family().toString());
        JsonArray ins = new JsonArray();
        if (!sh.inputs().isEmpty()) {
            for (String path : sh.inputs()) {
                JsonElement e = at(src, path);
                if (e != null && e.isJsonArray() && !looksLikeAlternatives(e.getAsJsonArray())) {
                    e.getAsJsonArray().forEach(x -> addInput(ins, x, 1, false, lookup));
                } else {
                    addInput(ins, e, 1, false, lookup);
                }
            }
        } else if (src.has("key") && src.has("pattern") && src.get("pattern").isJsonArray()) {
            Map<String, Integer> uses = new LinkedHashMap<>();
            for (JsonElement row : src.getAsJsonArray("pattern")) {
                for (char c : row.getAsString().toCharArray()) {
                    if (c != ' ') {
                        uses.merge(String.valueOf(c), 1, Integer::sum);
                    }
                }
            }
            JsonObject key = src.getAsJsonObject("key");
            uses.forEach((k, n) -> {
                if (!key.has(k)) {
                    throw new IllegalArgumentException("pattern key '" + k + "' undefined");
                }
                addInput(ins, key.get(k), n, false, lookup);
            });
        } else if (src.has("ingredient")) {
            addInput(ins, src.get("ingredient"), 1, false, lookup);
        } else if (src.has("ingredients") && src.get("ingredients").isJsonArray()) {
            src.getAsJsonArray("ingredients").forEach(x -> addInput(ins, x, 1, false, lookup));
        }
        if (ins.isEmpty()) {
            throw new IllegalArgumentException("no input");
        }
        boolean consumeCatalysts = !sh.catalystsConsumedIf().isEmpty() && sh.catalystsConsumedIf().entrySet().stream()
                .allMatch(e -> { JsonElement v = at(src, e.getKey()); return v != null && v.isJsonPrimitive() && v.getAsString().equals(e.getValue()); });
        for (String path : sh.catalysts()) {
            addInput(ins, at(src, path), 1, !consumeCatalysts, lookup);
        }
        if (ins.size() > ProcessRecipe.MAX_INPUTS) {
            throw new IllegalArgumentException("more than " + ProcessRecipe.MAX_INPUTS + " inputs");
        }
        ff.add("inputs", ins);

        if (sh.fluidInput() != null) {
            JsonElement fe = at(src, sh.fluidInput());
            JsonObject fin = fluidStack(fe, lookup);
            if (fin == null) {
                throw new IllegalArgumentException("unknown input fluid");
            }
            ff.add("fluid_input", fin);
        }

        List<Out> outs = new ArrayList<>();
        List<String> outputPaths = sh.outputs().isEmpty() ? List.of("outputs") : sh.outputs();
        for (String path : outputPaths) {
            JsonElement e = at(src, path);
            if (e == null) {
                continue;
            }
            for (JsonElement el : e.isJsonArray() ? e.getAsJsonArray() : List.of(e)) {
                Out o = readOut(el, lookup);
                if (o != null) {
                    outs.add(o);
                }
            }
        }
        List<String> resultPaths = sh.results().isEmpty() ? List.of("result") : sh.results();
        int front = 0;
        for (String path : resultPaths) {
            JsonElement r = at(src, path);
            String id = itemId(r, lookup);
            int count = countOf(r);
            if (id != null && count > 0) {
                outs.add(front++, new Out(id, Math.min(64, count), 1.0));
            }
        }
        if (f.byproductField() != null) {
            JsonElement b = at(src, f.byproductField());
            double chance = 1.0;
            if (sh.byproductChanceField() != null) {
                JsonElement c = at(src, sh.byproductChanceField());
                chance = c != null && c.isJsonPrimitive() ? c.getAsDouble() / 100.0 : 1.0;
            }
            if (b != null && f.byproduct() != null) {
                int n = b.isJsonPrimitive() ? b.getAsInt() : 0;
                if (n > 0 && lookup.itemExists(f.byproduct())) {
                    outs.add(new Out(f.byproduct(), Math.min(64, n), Math.min(1.0, chance)));
                }
            } else if (b != null) {
                String id = itemId(b, lookup);
                int n = countOf(b);
                if (id != null && n > 0 && chance > 0) {
                    outs.add(new Out(id, Math.min(64, n), Math.min(1.0, chance)));
                }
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
        if (f.fluidField() != null) {
            JsonElement fe = at(src, f.fluidField());
            if (f.fluid() != null) {
                if (fe != null && lookup.fluidExists(f.fluid())) {
                    int raw = fe.isJsonPrimitive() ? fe.getAsInt() : fe.isJsonObject() && fe.getAsJsonObject().has("amount") ? fe.getAsJsonObject().get("amount").getAsInt() : 0;
                    fluidOut = fluid(f.fluid(), raw, f);
                }
            } else {
                JsonObject stack = fluidStack(fe, lookup);
                if (stack != null && stack.has("fluid")) {
                    fluidOut = fluid(stack.get("fluid").getAsString(), stack.get("amount").getAsInt(), f);
                }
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

    private record Out(String id, int count, double chance) {
    }

    private static JsonObject fluid(String id, int raw, Fold f) {
        int amount = (int) Math.min(64_000, Math.round(raw * f.fluidScale()));
        if (amount <= 0) {
            return null;
        }
        JsonObject o = new JsonObject();
        o.addProperty("fluid", id);
        o.addProperty("amount", amount);
        return o;
    }

    /** A list of plain ids or tags is one ingredient with alternatives; a list of objects with counts is several inputs. */
    private static boolean looksLikeAlternatives(JsonArray a) {
        for (JsonElement e : a) {
            if (!e.isJsonPrimitive() && !(e.isJsonObject() && !e.getAsJsonObject().has("count") && !e.getAsJsonObject().has("ingredient"))) {
                return false;
            }
        }
        return true;
    }

    /** An output entry: {@code {result|output|item, count|quantity, chance|probability}}, or a bare item. */
    private static Out readOut(JsonElement el, Lookup lookup) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        double p = 1.0;
        int count = 1;
        JsonElement item = el;
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            p = o.has("probability") ? o.get("probability").getAsDouble() : o.has("chance") ? o.get("chance").getAsDouble() : 1.0;
            JsonElement inner = o.has("result") ? o.get("result") : o.has("output") ? o.get("output")
                    : o.has("item") && o.get("item").isJsonObject() ? o.get("item") : null;
            if (inner != null) {
                item = inner;
            }
            count = o.has("count") ? o.get("count").getAsInt() : o.has("quantity") ? o.get("quantity").getAsInt() : countOf(item);
        }
        String id = itemId(item, lookup);
        return id != null && p > 0 && count > 0 ? new Out(id, Math.min(64, count), Math.min(1.0, p)) : null;
    }

    private static int countOf(JsonElement e) {
        if (e != null && e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("count")) {
                return o.get("count").getAsInt();
            }
            if (o.has("item") && o.get("item").isJsonObject()) {
                return countOf(o.get("item"));
            }
        }
        return 1;
    }

    /** A fluid stack ({@code fluid|id|FluidName}, or {@code tag}, plus {@code amount}) as a Fieldframe fluid input. */
    private static JsonObject fluidStack(JsonElement e, Lookup lookup) {
        if (e == null || !e.isJsonObject()) {
            return null;
        }
        JsonObject o = e.getAsJsonObject();
        JsonElement amt = o.has("amount") ? o.get("amount") : o.get("Amount");
        int amount = amt == null ? 1000 : amt.getAsInt();
        if (amount <= 0) {
            return null;
        }
        JsonObject out = new JsonObject();
        JsonElement idEl = o.has("fluid") ? o.get("fluid") : o.has("id") ? o.get("id") : o.get("FluidName");
        if (idEl != null && idEl.isJsonObject()) {
            return fluidStack(idEl, lookup);
        }
        if (idEl != null) {
            String id = idEl.getAsString();
            if (!lookup.fluidExists(id)) {
                return null;
            }
            out.addProperty("fluid", id);
        } else if (o.has("tag")) {
            out.addProperty("tag", o.get("tag").getAsString());
        } else {
            return null;
        }
        out.addProperty("amount", Math.min(64_000, amount));
        return out;
    }

    private static final java.util.Set<String> SIMPLE_KEYS = java.util.Set.of("item", "id", "tag", "count", "nbt");

    /** Adds one input written the way this edition reads ingredients; absent or empty ingredients are skipped. */
    private static void addInput(JsonArray ins, JsonElement e, int count, boolean catalyst, Lookup lookup) {
        if (e == null || e.isJsonNull() || (e.isJsonArray() && e.getAsJsonArray().isEmpty())) {
            return;
        }
        if (e.isJsonObject() && e.getAsJsonObject().has("ingredient")
                && e.getAsJsonObject().keySet().stream().allMatch(k -> k.equals("ingredient") || k.equals("count"))) {
            JsonObject o = e.getAsJsonObject();
            count = o.has("count") ? o.get("count").getAsInt() : count;
            e = o.get("ingredient");
        } else if (e.isJsonObject() && e.getAsJsonObject().has("count") && SIMPLE_KEYS.containsAll(e.getAsJsonObject().keySet())) {
            count = Math.max(count, e.getAsJsonObject().get("count").getAsInt());
        }
        JsonObject in = new JsonObject();
        in.add("ingredient", ingredient(e, lookup.ingredientStyle()));
        in.addProperty("count", Math.max(1, Math.min(64, count)));
        if (catalyst) {
            in.addProperty("catalyst", true);
        }
        ins.add(in);
    }

    /** Rewrites a simple ingredient (an id, a tag, or an object of item/id/tag/count/nbt) in the given style. */
    static JsonElement ingredient(JsonElement e, IngredientStyle style) {
        if (style == IngredientStyle.PASS) {
            if (e.isJsonObject() && e.getAsJsonObject().has("count") && SIMPLE_KEYS.containsAll(e.getAsJsonObject().keySet())) {
                JsonObject copy = e.getAsJsonObject().deepCopy();
                copy.remove("count");
                return copy;
            }
            return e;
        }
        if (e.isJsonArray()) {
            JsonArray out = new JsonArray();
            e.getAsJsonArray().forEach(x -> out.add(ingredient(x, style)));
            return out;
        }
        String id = null;
        String tag = null;
        JsonElement nbt = null;
        if (e.isJsonPrimitive()) {
            String s = e.getAsString();
            if (s.startsWith("#")) {
                tag = s.substring(1);
            } else {
                id = s;
            }
        } else if (e.isJsonObject() && SIMPLE_KEYS.containsAll(e.getAsJsonObject().keySet())) {
            JsonObject o = e.getAsJsonObject();
            JsonElement idEl = o.has("item") ? o.get("item") : o.get("id");
            if (idEl != null && idEl.isJsonPrimitive()) {
                id = idEl.getAsString();
            } else if (o.has("tag") && o.get("tag").isJsonPrimitive()) {
                tag = o.get("tag").getAsString();
            }
            nbt = o.get("nbt");
        }
        if (id == null && tag == null) {
            return e;
        }
        if (style == IngredientStyle.STRING) {
            return new com.google.gson.JsonPrimitive(tag != null ? "#" + tag : id);
        }
        JsonObject out = new JsonObject();
        if (tag != null) {
            out.addProperty("tag", tag);
        } else {
            if (nbt != null && style == IngredientStyle.LEGACY) {
                out.addProperty("type", "forge:partial_nbt");
                out.add("nbt", nbt);
            }
            out.addProperty("item", id);
        }
        return out;
    }

    /** The foreign recipe's time (time_field, else cookingTime, processTime, time...) scaled and clamped; default_time when it has none. */
    public static int duration(Fold f, JsonObject src) {
        int raw = f.defaultTime();
        JsonElement t0 = at(src, f.shape().timeField());
        if (t0 != null && t0.isJsonPrimitive()) {
            raw = t0.getAsInt();
        } else {
            for (String k : new String[]{"cookingTime", "cookingtime", "processTime", "process_time", "processing_time",
                    "crushing_time", "time", "duration"}) {
                if (src.has(k) && src.get(k).isJsonPrimitive()) {
                    raw = src.get(k).getAsInt();
                    break;
                }
            }
        }
        long t = Math.round(raw * f.timeScale());
        return (int) Math.max(f.minTime(), Math.min(f.maxTime(), t));
    }

    /** An output as an item id: "ns:id", "#ns:tag", {"item"}, {"id"}, {"tag"}, nested {"item":{...}} or a list (first usable). */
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
        JsonElement idEl = o.has("id") ? o.get("id") : o.get("item");
        if (idEl != null && idEl.isJsonObject()) {
            return itemId(idEl, lookup);
        }
        String id = idEl != null && idEl.isJsonPrimitive() ? idEl.getAsString() : null;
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
