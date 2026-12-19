package dev.fieldframe.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.process.ProcessRecipe;
import dev.fieldframe.api.resource.ItemVariant;
import dev.fieldframe.api.resource.TagLookup;
import dev.fieldframe.core.material.RecipeFolds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recipe folds: the shipped table, and the conversion of each folded mod's recipe shapes on every edition. */
class RecipeFoldsTest {
    private static final Path DIR = Path.of("..", "shared", "data", "fieldframe", "fieldframe", "recipe_folds");
    private static final Path SHIPPED = DIR.resolve("railcraft.json");

    private static final Set<String> ITEMS = Set.of("railcraft:abyssal_cobblestone", "railcraft:steel_ingot", "railcraft:slag",
            "minecraft:charcoal", "railcraft:coal_coke", "railcraft:crushed_obsidian", "minecraft:obsidian", "railcraft:obsidian_dust",
            "minecraft:gold_nugget", "minecraft:emerald", "railcraft:sulfur_dust", "railcraft:saltpeter_dust", "example:apatite",
            "railcraft:advanced_rail", "complicated_bees:beeswax", "complicated_bees:honey_droplet", "minecraft:amethyst_shard",
            "ae2:calculation_processor", "evilcraft:blood_orb_filled", "integrateddynamics:crystalized_chorus_chunk",
            "growthcraft_apiary:honey_comb_empty", "minecraft:bone_meal", "growthcraft_milk:appenzeller_cheese", "example:iron_dust");
    private static final Set<String> FLUIDS = Set.of("railcraft:creosote", "evilcraft:blood", "integrateddynamics:liquid_chorus",
            "minecraft:water", "growthcraft_apiary:honey_mead_must_fluid_source", "growthcraft_apiary:honey_fluid_source");

    private static RecipeFolds.Lookup lookup(String key, boolean creosote) {
        return lookup(key, creosote, RecipeFolds.IngredientStyle.PASS);
    }

    private static RecipeFolds.Lookup lookup(String key, boolean creosote, RecipeFolds.IngredientStyle style) {
        return new RecipeFolds.Lookup() {
            @Override
            public RecipeFolds.IngredientStyle ingredientStyle() {
                return style;
            }

            @Override
            public String resultKey() {
                return key;
            }

            @Override
            public String firstInTag(String tag) {
                return tag.equals("c:gems/apatite") ? "example:apatite" : tag.equals("c:dusts/iron") ? "example:iron_dust" : null;
            }

            @Override
            public boolean itemExists(String id) {
                return ITEMS.contains(id);
            }

            @Override
            public boolean fluidExists(String id) {
                return FLUIDS.contains(id) && (creosote || !id.equals("railcraft:creosote"));
            }
        };
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    private static RecipeFolds.Fold fold(String type) {
        return RecipeFolds.DEFAULTS.get(type);
    }

    @AfterEach
    void reset() {
        RecipeFolds.reset();
    }

    @Test
    void shippedTableMatchesTheBuiltInDefaults() throws Exception {
        Map<String, String> files = new java.util.TreeMap<>();
        Map<String, RecipeFolds.Fold> parsed = new java.util.HashMap<>();
        try (var list = Files.list(DIR)) {
            for (Path p : list.toList()) {
                String text = Files.readString(p, StandardCharsets.UTF_8);
                files.put("fieldframe:" + p.getFileName().toString().replace(".json", ""), text);
                parsed.putAll(RecipeFolds.parse(json(text)));
            }
        }
        assertEquals(List.of(), RecipeFolds.load(files));
        assertEquals(RecipeFolds.DEFAULTS, parsed);
        assertEquals(RecipeFolds.DEFAULTS.size(), RecipeFolds.all().size());
        assertEquals(13, RecipeFolds.DEFAULTS.size());
    }

    @Test
    void laterFileDisablesOrReplacesAType() throws Exception {
        String text = Files.readString(SHIPPED, StandardCharsets.UTF_8);
        List<String> errors = RecipeFolds.load(Map.of(
                "fieldframe:railcraft", text,
                "zpack:railcraft", "{\"folds\":{\"railcraft:coking\":{\"enabled\":false},"
                        + "\"railcraft:blasting\":{\"family\":\"fieldframe:alloying\",\"time_scale\":0.1}}}",
                "apack:broken", "{\"nope\":1}"));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).startsWith("apack:broken"));
        List<RecipeFolds.Fold> all = RecipeFolds.all();
        assertEquals(4, all.size());
        assertTrue(all.stream().noneMatch(f -> f.type().equals("railcraft:coking")));
        RecipeFolds.Fold blasting = all.stream().filter(f -> f.type().equals("railcraft:blasting")).findFirst().orElseThrow();
        assertEquals(FfId.ff("alloying"), blasting.family());
        assertNull(blasting.byproduct());
    }

    @Test
    void badEntriesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.parse(json("{\"folds\":{\"railcraft:crushing\":{}}}")));
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.parse(json(
                "{\"folds\":{\"railcraft:crushing\":{\"family\":\"fieldframe:crushing\",\"time_scale\":0}}}")));
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.parse(json(
                "{\"folds\":{\"railcraft:crushing\":{\"family\":\"fieldframe:crushing\",\"on_conflict\":\"maybe\"}}}")));
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.parse(json(
                "{\"folds\":{\"railcraft:coking\":{\"family\":\"fieldframe:pyrolysis\",\"fluid\":\"railcraft:creosote\"}}}")));
    }

    @Test
    void crusherKeepsChanceOutputsInEveryEditionShape() {
        // 26.1.2: plain strings and tags.
        JsonObject modern = RecipeFolds.convert(fold("railcraft:crushing"), json("""
                {"ingredient":"#c:ores/apatite","outputs":[{"count":4,"probability":1.0,"result":"#c:gems/apatite"},
                 {"probability":0.85,"result":"#c:gems/apatite"},{"probability":0.2,"result":"railcraft:sulfur_dust"},
                 {"probability":0.05,"result":"railcraft:saltpeter_dust"},{"probability":0.5,"result":"#c:empty"}]}"""), lookup("id", true));
        assertEquals("fieldframe:crushing", modern.get("family").getAsString());
        assertEquals("#c:ores/apatite", modern.getAsJsonArray("inputs").get(0).getAsJsonObject().get("ingredient").getAsString());
        var results = modern.getAsJsonArray("results");
        assertEquals(4, results.size(), "the empty tag output is dropped");
        assertEquals("example:apatite", results.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(4, results.get(0).getAsJsonObject().get("count").getAsInt());
        assertFalse(results.get(0).getAsJsonObject().has("chance"));
        assertEquals(0.85f, results.get(1).getAsJsonObject().get("chance").getAsFloat(), 1e-6);
        assertEquals(100, modern.get("duration").getAsInt());
        assertEquals(24, modern.get("energy").getAsInt());

        // 1.21.1 / 1.20.1: item objects; nine outputs are cut to the six likeliest, certain ones first.
        JsonObject older = RecipeFolds.convert(fold("railcraft:crushing"), json("""
                {"ingredient":[{"item":"railcraft:personal_world_spike"},{"item":"railcraft:world_spike"}],"processTime":200,
                 "outputs":[{"probability":1.0,"result":{"item":"railcraft:crushed_obsidian"}},
                 {"probability":0.5,"result":{"item":"railcraft:crushed_obsidian"}},{"probability":0.25,"result":{"item":"minecraft:obsidian"}},
                 {"probability":0.25,"result":{"item":"railcraft:obsidian_dust"}},{"count":16,"probability":1.0,"result":{"item":"minecraft:gold_nugget"}},
                 {"count":8,"probability":0.5,"result":{"item":"minecraft:gold_nugget"}},{"count":8,"probability":0.5,"result":{"item":"minecraft:gold_nugget"}},
                 {"count":4,"probability":0.5,"result":{"item":"minecraft:gold_nugget"}},{"probability":0.5,"result":{"item":"minecraft:emerald"}}]}"""),
                lookup("item", true));
        var r2 = older.getAsJsonArray("results");
        assertEquals(ProcessRecipe.MAX_RESULTS, r2.size());
        assertEquals("railcraft:crushed_obsidian", r2.get(0).getAsJsonObject().get("item").getAsString());
        assertEquals(16, r2.get(1).getAsJsonObject().get("count").getAsInt());
        assertEquals(200, older.get("duration").getAsInt());
    }

    @Test
    void crusherWithoutChanceOutputsKeepsOnlyCertainProducts() {
        RecipeFolds.Fold f = RecipeFolds.parse(json(
                "{\"folds\":{\"railcraft:crushing\":{\"family\":\"fieldframe:crushing\",\"chance_outputs\":false}}}")).get("railcraft:crushing");
        JsonObject out = RecipeFolds.convert(f, json("""
                {"ingredient":"railcraft:abyssal_brick_slab","outputs":[{"probability":0.5,"result":"railcraft:abyssal_cobblestone"}]}"""), lookup("id", true));
        var results = out.getAsJsonArray("results");
        assertEquals(1, results.size(), "a recipe with only chance outputs keeps its first product, made certain");
        assertFalse(results.get(0).getAsJsonObject().has("chance"));
    }

    @Test
    void cokeOvenGivesCreosoteWhenTheFluidExists() {
        JsonObject withFluid = RecipeFolds.convert(fold("railcraft:coking"), json("""
                {"cookingTime":300,"creosoteOutput":250,"ingredient":{"tag":"minecraft:logs"},"result":{"count":1,"id":"minecraft:charcoal"}}"""),
                lookup("id", true));
        assertEquals("fieldframe:pyrolysis", withFluid.get("family").getAsString());
        assertEquals("railcraft:creosote", withFluid.getAsJsonObject("fluid_result").get("fluid").getAsString());
        assertEquals(250, withFluid.getAsJsonObject("fluid_result").get("amount").getAsInt());
        assertEquals(150, withFluid.get("duration").getAsInt());
        assertEquals("minecraft:charcoal", withFluid.getAsJsonArray("results").get(0).getAsJsonObject().get("id").getAsString());

        // No cookingTime: Railcraft's default (1800) halved. No creosote fluid registered: item only.
        JsonObject itemOnly = RecipeFolds.convert(fold("railcraft:coking"), json("""
                {"creosoteOutput":500,"ingredient":"minecraft:coal","result":{"id":"railcraft:coal_coke"}}"""), lookup("id", false));
        assertFalse(itemOnly.has("fluid_result"));
        assertEquals(900, itemOnly.get("duration").getAsInt());
    }

    @Test
    void blastFurnaceGivesSteelAndSlag() {
        JsonObject out = RecipeFolds.convert(fold("railcraft:blasting"), json("""
                {"cookingTime":1200,"experience":0.0,"ingredient":{"item":"minecraft:bucket"},"result":{"count":3,"item":"railcraft:steel_ingot"},"slagOutput":3}"""),
                lookup("item", true));
        assertEquals("fieldframe:heating", out.get("family").getAsString());
        var results = out.getAsJsonArray("results");
        assertEquals(2, results.size());
        assertEquals("railcraft:steel_ingot", results.get(0).getAsJsonObject().get("item").getAsString());
        assertEquals(3, results.get(0).getAsJsonObject().get("count").getAsInt());
        assertEquals("railcraft:slag", results.get(1).getAsJsonObject().get("item").getAsString());
        assertEquals(300, out.get("duration").getAsInt());
        assertEquals(20, out.get("energy").getAsInt());
    }

    @Test
    void recipesWithNothingUsableAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.convert(fold("railcraft:crushing"),
                json("{\"outputs\":[{\"result\":\"minecraft:emerald\"}]}"), lookup("id", true)));
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.convert(fold("railcraft:crushing"),
                json("{\"ingredient\":\"minecraft:stone\",\"outputs\":[{\"result\":\"missing:item\"}]}"), lookup("id", true)));
    }

    @Test
    void foldedIdsAndConflicts() {
        assertEquals(FfId.parse("fieldframe:heating/railcraft/blast_furnace/blasting_bucket"),
                RecipeFolds.foldedId(fold("railcraft:blasting"), "railcraft:blast_furnace/blasting_bucket"));
        ItemVariant coal = ItemVariant.Simple.of("minecraft:coal");
        ItemVariant log = ItemVariant.Simple.of("minecraft:oak_log");
        ProcessRecipe own = recipe("fieldframe:pyrolysis/coal_coke", coal, true);
        ProcessRecipe catalystOnly = recipe("fieldframe:pyrolysis/other", log, false);
        assertTrue(RecipeFolds.conflicts(recipe("fieldframe:pyrolysis/railcraft/coal", coal, true), List.of(own), TagLookup.NONE));
        assertFalse(RecipeFolds.conflicts(recipe("fieldframe:pyrolysis/railcraft/log", log, true), List.of(own, catalystOnly), TagLookup.NONE));
    }

    private static JsonObject in(JsonObject out, int i) {
        return out.getAsJsonArray("inputs").get(i).getAsJsonObject();
    }

    private static JsonObject res(JsonObject out, int i) {
        return out.getAsJsonArray("results").get(i).getAsJsonObject();
    }

    @Test
    void rollingMachineCountsShapedKeys() {
        JsonObject modern = RecipeFolds.convert(fold("railcraft:rolling"), json("""
                {"key":{"a":"#c:dusts/redstone","b":"#c:ingots/gold"},"pattern":["a b","a b","a b"],"result":{"count":8,"id":"railcraft:advanced_rail"}}"""),
                lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("fieldframe:rolling", modern.get("family").getAsString());
        assertEquals("#c:dusts/redstone", in(modern, 0).get("ingredient").getAsString());
        assertEquals(3, in(modern, 0).get("count").getAsInt());
        assertEquals(3, in(modern, 1).get("count").getAsInt());
        assertEquals(8, res(modern, 0).get("count").getAsInt());
        JsonObject legacy = RecipeFolds.convert(fold("railcraft:rolling"), json("""
                {"key":{"a":{"tag":"forge:dusts/redstone"},"b":{"item":"minecraft:gold_ingot"}},"pattern":["a b","a b","a b"],
                 "processTime":200,"result":{"count":8,"item":"railcraft:advanced_rail"}}"""), lookup("item", true, RecipeFolds.IngredientStyle.LEGACY));
        assertEquals("forge:dusts/redstone", in(legacy, 0).getAsJsonObject("ingredient").get("tag").getAsString());
        assertEquals("railcraft:advanced_rail", res(legacy, 0).get("item").getAsString());
        assertEquals(200, legacy.get("duration").getAsInt());
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.convert(fold("railcraft:rolling"), json("""
                {"key":{"a":"x:a","b":"x:b","c":"x:c","d":"x:d","e":"x:e"},"pattern":["abc","de "],"result":{"id":"railcraft:advanced_rail"}}"""),
                lookup("id", true)));
    }

    @Test
    void occultismCrushingResolvesTagResults() {
        JsonObject out = RecipeFolds.convert(fold("occultism:crushing"), json("""
                {"ignore_crushing_multiplier":true,"ingredient":"#c:ingots/iron","result":{"type":"occultism:tag","count":2,"tag":"c:dusts/iron"}}"""),
                lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("fieldframe:crushing", out.get("family").getAsString());
        assertEquals("#c:ingots/iron", in(out, 0).get("ingredient").getAsString());
        assertEquals("example:iron_dust", res(out, 0).get("id").getAsString());
        assertEquals(2, res(out, 0).get("count").getAsInt());
        assertEquals(200, out.get("duration").getAsInt());
        JsonObject timed = RecipeFolds.convert(fold("occultism:crushing"), json("""
                {"ingredient":{"tag":"forge:ingots/iron"},"crushing_time":100,"result":{"tag":"c:dusts/iron","count":2}}"""),
                lookup("item", true, RecipeFolds.IngredientStyle.LEGACY));
        assertEquals(100, timed.get("duration").getAsInt());
        assertEquals("forge:ingots/iron", in(timed, 0).getAsJsonObject("ingredient").get("tag").getAsString());
    }

    @Test
    void beeCentrifugeKeepsCombTypes() {
        JsonObject modern = RecipeFolds.convert(fold("complicated_bees:centrifuge"), json("""
                {"input":{"components":{"complicated_bees:comb_type":"complicated_bees:amethyst"},"items":"complicated_bees:comb",
                 "neoforge:ingredient_type":"neoforge:components"},"outputs":[{"chance":0.5,"item":"complicated_bees:beeswax"},
                 {"chance":0.3,"item":"complicated_bees:honey_droplet"},{"chance":0.25,"item":"minecraft:amethyst_shard"}]}"""),
                lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("fieldframe:separating", modern.get("family").getAsString());
        assertEquals("neoforge:components", in(modern, 0).getAsJsonObject("ingredient").get("neoforge:ingredient_type").getAsString());
        assertEquals(3, modern.getAsJsonArray("results").size());
        assertEquals(0.5f, res(modern, 0).get("chance").getAsFloat(), 1e-6);
        JsonObject legacy = RecipeFolds.convert(fold("complicated_bees:centrifuge"), json("""
                {"input":{"item":"complicated_bees:comb","nbt":{"comb_type":"complicated_bees:amethyst"}},
                 "outputs":[{"item":"complicated_bees:beeswax","chance":0.5}]}"""), lookup("item", true, RecipeFolds.IngredientStyle.LEGACY));
        JsonObject ing = in(legacy, 0).getAsJsonObject("ingredient");
        assertEquals("forge:partial_nbt", ing.get("type").getAsString());
        assertEquals("complicated_bees:amethyst", ing.getAsJsonObject("nbt").get("comb_type").getAsString());
    }

    @Test
    void inscriberKeepsTemplatesAsCatalysts() {
        JsonObject inscribe = RecipeFolds.convert(fold("ae2:inscriber"), json("""
                {"ingredients":{"middle":"minecraft:redstone","top":"ae2:calculation_processor_press"},"mode":"inscribe",
                 "result":{"id":"ae2:calculation_processor"}}"""), lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("fieldframe:pressing", inscribe.get("family").getAsString());
        assertEquals(2, inscribe.getAsJsonArray("inputs").size());
        assertFalse(in(inscribe, 0).has("catalyst"));
        assertTrue(in(inscribe, 1).get("catalyst").getAsBoolean());
        JsonObject press = RecipeFolds.convert(fold("ae2:inscriber"), json("""
                {"ingredients":{"bottom":{"item":"ae2:printed_silicon"},"middle":{"item":"minecraft:redstone"},"top":{"item":"ae2:printed_calculation_processor"}},
                 "mode":"press","result":{"item":"ae2:calculation_processor"}}"""), lookup("item", true, RecipeFolds.IngredientStyle.OBJECT));
        assertEquals(3, press.getAsJsonArray("inputs").size());
        assertFalse(in(press, 1).has("catalyst"), "press mode uses up the printed circuits");
        assertEquals("ae2:printed_silicon", in(press, 2).getAsJsonObject("ingredient").get("item").getAsString());
    }

    @Test
    void bloodInfuserTakesBloodInBothShapes() {
        JsonObject modern = RecipeFolds.convert(fold("evilcraft:blood_infuser"), json("""
                {"input_item":"evilcraft:blood_orb_empty","input_fluid":{"id":"evilcraft:blood","amount":10000},
                 "output_item":{"id":"evilcraft:blood_orb_filled"},"duration":3000,"xp":2.2,"tier":1}"""),
                lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("fieldframe:transposing", modern.get("family").getAsString());
        assertEquals("evilcraft:blood", modern.getAsJsonObject("fluid_input").get("fluid").getAsString());
        assertEquals(10000, modern.getAsJsonObject("fluid_input").get("amount").getAsInt());
        assertEquals(2400, modern.get("duration").getAsInt());
        JsonObject legacy = RecipeFolds.convert(fold("evilcraft:blood_infuser"), json("""
                {"item":"evilcraft:blood_orb_empty","fluid":{"fluid":"evilcraft:blood","amount":10000},"result":{"item":"evilcraft:blood_orb_filled"},"duration":300}"""),
                lookup("item", true, RecipeFolds.IngredientStyle.LEGACY));
        assertEquals("evilcraft:blood_orb_empty", in(legacy, 0).getAsJsonObject("ingredient").get("item").getAsString());
        assertEquals("evilcraft:blood_orb_filled", res(legacy, 0).get("item").getAsString());
        assertThrows(IllegalArgumentException.class, () -> RecipeFolds.convert(fold("evilcraft:blood_infuser"), json("""
                {"input_item":"x:y","input_fluid":{"id":"missing:fluid","amount":10},"output_item":{"id":"evilcraft:blood_orb_filled"}}"""),
                lookup("id", true)));
    }

    @Test
    void squeezerGivesFluidAndChanceItems() {
        JsonObject modern = RecipeFolds.convert(fold("integrateddynamics:mechanical_squeezer"), json("""
                {"input_item":"minecraft:popped_chorus_fruit","output_fluid":{"id":"integrateddynamics:liquid_chorus","amount":125},
                 "output_items":[{"item":{"id":"integrateddynamics:crystalized_chorus_chunk","count":2}},
                 {"item":{"id":"integrateddynamics:crystalized_chorus_chunk"},"chance":0.5}],"duration":15}"""),
                lookup("id", true, RecipeFolds.IngredientStyle.STRING));
        assertEquals("integrateddynamics:liquid_chorus", modern.getAsJsonObject("fluid_result").get("fluid").getAsString());
        assertEquals(2, res(modern, 0).get("count").getAsInt());
        assertEquals(0.5f, res(modern, 1).get("chance").getAsFloat(), 1e-6);
        assertEquals(20, modern.get("duration").getAsInt());
        JsonObject legacy = RecipeFolds.convert(fold("integrateddynamics:mechanical_squeezer"), json("""
                {"item":"minecraft:popped_chorus_fruit","result":{"fluid":{"fluid":"integrateddynamics:liquid_chorus","amount":125},
                 "items":[{"item":{"item":"integrateddynamics:crystalized_chorus_chunk","count":2}},
                 {"item":"integrateddynamics:crystalized_chorus_chunk","chance":0.5}]},"duration":40}"""),
                lookup("item", true, RecipeFolds.IngredientStyle.LEGACY));
        assertEquals(125, legacy.getAsJsonObject("fluid_result").get("amount").getAsInt());
        assertEquals(2, legacy.getAsJsonArray("results").size());
        assertEquals(40, legacy.get("duration").getAsInt());
    }

    @Test
    void growthcraftPressesAndKettle() {
        RecipeFolds.Lookup l = lookup("id", true, RecipeFolds.IngredientStyle.STRING);
        JsonObject fruit = RecipeFolds.convert(fold("growthcraft_cellar:fruit_press_recipe"), json("""
                {"processing_time":600,"input_item":{"item":"growthcraft_apiary:honey_comb_full","count":1},
                 "output_fluid":{"fluid":"growthcraft_apiary:honey_fluid_source","amount":250},"by_product":{"count":1,"id":"minecraft:bone_meal"}}"""), l);
        assertEquals("fieldframe:pressing", fruit.get("family").getAsString());
        assertEquals("growthcraft_apiary:honey_comb_full", in(fruit, 0).get("ingredient").getAsString());
        assertEquals("growthcraft_apiary:honey_fluid_source", fruit.getAsJsonObject("fluid_result").get("fluid").getAsString());
        assertEquals("minecraft:bone_meal", res(fruit, 0).get("id").getAsString());
        assertEquals(150, fruit.get("duration").getAsInt());
        JsonObject cheese = RecipeFolds.convert(fold("growthcraft_milk:cheese_press_recipe"), json("""
                {"processing_time":6000,"ingredient":{"id":"growthcraft_milk:appenzeller_cheese_curds_drained","count":1},
                 "result_item":{"id":"growthcraft_milk:appenzeller_cheese","count":1},"slice":{"id":"growthcraft_milk:appenzeller_cheese_slice"}}"""), l);
        assertEquals("growthcraft_milk:appenzeller_cheese_curds_drained", in(cheese, 0).get("ingredient").getAsString());
        assertEquals("growthcraft_milk:appenzeller_cheese", res(cheese, 0).get("id").getAsString());
        assertEquals(600, cheese.get("duration").getAsInt());
        JsonObject kettle = RecipeFolds.convert(fold("growthcraft_cellar:brew_kettle_recipe"), json("""
                {"requires_heat":true,"processing_time":600,"by_product_chance":40,"input_fluid":{"fluid":"minecraft:water","amount":250},
                 "input_item":{"item":"growthcraft_apiary:honey_comb_full","count":2},
                 "output_fluid":{"fluid":"growthcraft_apiary:honey_mead_must_fluid_source","amount":250},
                 "by_product":{"count":1,"id":"growthcraft_apiary:honey_comb_empty"}}"""), l);
        assertEquals("fieldframe:brewing", kettle.get("family").getAsString());
        assertEquals(2, in(kettle, 0).get("count").getAsInt());
        assertEquals("minecraft:water", kettle.getAsJsonObject("fluid_input").get("fluid").getAsString());
        assertEquals("growthcraft_apiary:honey_mead_must_fluid_source", kettle.getAsJsonObject("fluid_result").get("fluid").getAsString());
        assertEquals(0.4f, res(kettle, 0).get("chance").getAsFloat(), 1e-6);
        assertEquals(300, kettle.get("duration").getAsInt());
    }

    private static ProcessRecipe recipe(String id, ItemVariant in, boolean consumed) {
        return new ProcessRecipe(FfId.parse(id), FfId.ff("pyrolysis"),
                List.of(new ProcessRecipe.ItemInput((v, t) -> v.sameAs(in), 1, consumed, "x", List.of(in))), null,
                List.of(new ProcessRecipe.ItemResult(ItemVariant.Simple.of("minecraft:charcoal"), 1, 1.0)), null, 100, 20);
    }
}
