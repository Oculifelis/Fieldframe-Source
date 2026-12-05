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

/** Railcraft recipe folds: the shipped table, and the conversion of each Railcraft recipe shape on every edition. */
class RecipeFoldsTest {
    private static final Path SHIPPED = Path.of("..", "shared", "data", "fieldframe", "fieldframe", "recipe_folds", "railcraft.json");

    private static final Set<String> ITEMS = Set.of("railcraft:abyssal_cobblestone", "railcraft:steel_ingot", "railcraft:slag",
            "minecraft:charcoal", "railcraft:coal_coke", "railcraft:crushed_obsidian", "minecraft:obsidian", "railcraft:obsidian_dust",
            "minecraft:gold_nugget", "minecraft:emerald", "railcraft:sulfur_dust", "railcraft:saltpeter_dust", "example:apatite");

    private static RecipeFolds.Lookup lookup(String key, boolean creosote) {
        return new RecipeFolds.Lookup() {
            @Override
            public String resultKey() {
                return key;
            }

            @Override
            public String firstInTag(String tag) {
                return tag.equals("c:gems/apatite") ? "example:apatite" : null;
            }

            @Override
            public boolean itemExists(String id) {
                return ITEMS.contains(id);
            }

            @Override
            public boolean fluidExists(String id) {
                return creosote && id.equals("railcraft:creosote");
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
        String text = Files.readString(SHIPPED, StandardCharsets.UTF_8);
        assertEquals(List.of(), RecipeFolds.load(Map.of("fieldframe:railcraft", text)));
        Map<String, RecipeFolds.Fold> parsed = RecipeFolds.parse(json(text));
        assertEquals(RecipeFolds.DEFAULTS, parsed);
        assertEquals(3, RecipeFolds.all().size());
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
        assertEquals(2, all.size());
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
                "{\"folds\":{\"railcraft:coking\":{\"family\":\"fieldframe:pyrolysis\",\"fluid_field\":\"creosoteOutput\"}}}")));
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

    private static ProcessRecipe recipe(String id, ItemVariant in, boolean consumed) {
        return new ProcessRecipe(FfId.parse(id), FfId.ff("pyrolysis"),
                List.of(new ProcessRecipe.ItemInput((v, t) -> v.sameAs(in), 1, consumed, "x", List.of(in))), null,
                List.of(new ProcessRecipe.ItemResult(ItemVariant.Simple.of("minecraft:charcoal"), 1, 1.0)), null, 100, 20);
    }
}
