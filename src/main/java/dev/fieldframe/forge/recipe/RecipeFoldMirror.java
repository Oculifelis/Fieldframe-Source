package dev.fieldframe.forge.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.core.material.RecipeFilters;
import dev.fieldframe.core.material.RecipeFolds;
import dev.fieldframe.forge.Fieldframe;
import dev.fieldframe.forge.registry.FfContent;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads other mods' machine recipes named in the fold table ({@link RecipeFolds}, {@code fieldframe/recipe_folds}) from
 * the loaded recipes and turns them into Fieldframe recipes, so Railcraft's crusher, coke oven and blast furnace recipes
 * run in the Crusher, Pyrolyzer and Heater. 1.20.1 recipes have no codec, so each recipe is described as JSON
 * from the game's recipe methods plus the mod's own getters (found by name, never compiled against). A type whose mod
 * is not installed is skipped, so nothing happens without that mod.
 */
public final class RecipeFoldMirror {
    public record Folded(RecipeFolds.Fold fold, FfProcessRecipe recipe) {
    }

    private RecipeFoldMirror() {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List<Folded> read(RecipeManager rm, RegistryAccess access) {
        List<Folded> out = new ArrayList<>();
        if (rm == null) {
            return out;
        }
        RecipeFolds.Lookup lookup = lookup();
        for (RecipeFolds.Fold f : RecipeFolds.all()) {
            ResourceLocation typeId = ResourceLocation.tryParse(f.type());
            RecipeType type = typeId == null || !ForgeRegistries.RECIPE_TYPES.containsKey(typeId) ? null : ForgeRegistries.RECIPE_TYPES.getValue(typeId);
            if (type == null) {
                continue;
            }
            String serializer = FfContent.PROCESS_SERIALIZERS.containsKey(f.family().path()) && f.family().namespace().equals(Fieldframe.MOD_ID)
                    ? f.family().path() : "process";
            int skipped = 0;
            for (Object raw : rm.getAllRecipesFor(type)) {
                Recipe<?> recipe = (Recipe<?>) raw;
                String srcId = recipe.getId().toString();
                try {
                    FfId ffId = RecipeFolds.foldedId(f, srcId);
                    ResourceLocation rl = new ResourceLocation(ffId.namespace(), ffId.path());
                    if (rm.byKey(rl).isPresent() || RecipeFilters.removed(ffId, f.family())) {
                        continue;
                    }
                    JsonObject ff = null;
                    JsonObject src = rawJson(recipe.getId());
                    if (src != null) {
                        try {
                            ff = RecipeFolds.convert(f, src, lookup);
                        } catch (RuntimeException e) {
                            ff = null;
                        }
                    }
                    if (ff == null) {
                        ff = RecipeFolds.convert(f, describe(f, recipe, access), lookup);
                    }
                    out.add(new Folded(f, FfContent.PROCESS_SERIALIZERS.get(serializer).get().fromJson(rl, ff)));
                } catch (RuntimeException e) {
                    skipped++;
                    Fieldframe.LOG.debug("Fieldframe: {} recipe {} not folded: {}", f.type(), srcId, e.getMessage());
                }
            }
            if (skipped > 0) {
                Fieldframe.LOG.info("Fieldframe: {} {} recipes could not be folded into {}", skipped, f.type(), f.family());
            }
        }
        return out;
    }

    private static volatile net.minecraft.server.packs.resources.ResourceManager resources;

    /** Kept from the last data reload so folds can read a recipe's own file. */
    public static void resources(net.minecraft.server.packs.resources.ResourceManager rm) {
        resources = rm;
    }

    /** The recipe's own data file, or null when it came from code or cannot be read. */
    static JsonObject rawJson(ResourceLocation id) {
        var rm = resources;
        if (rm == null) {
            return null;
        }
        ResourceLocation file = new ResourceLocation(id.getNamespace(), "recipes/" + id.getPath() + ".json");
        try (var reader = rm.getResource(file).orElseThrow().openAsReader()) {
            var el = com.google.gson.JsonParser.parseReader(reader);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Another mod's recipe described as JSON (tests), or null when it is not loaded. */
    public static JsonObject describe(net.minecraft.server.level.ServerLevel level, String recipeId) {
        ResourceLocation id = ResourceLocation.tryParse(recipeId);
        Recipe<?> r = id == null ? null : level.getRecipeManager().byKey(id).orElse(null);
        if (r == null) {
            return null;
        }
        String type = String.valueOf(ForgeRegistries.RECIPE_TYPES.getKey(r.getType()));
        RecipeFolds.Fold f = RecipeFolds.all().stream().filter(x -> x.type().equals(type)).findFirst()
                .orElse(RecipeFolds.DEFAULTS.get(type));
        if (f == null) {
            throw new IllegalArgumentException(recipeId + ": no fold for " + type);
        }
        return describe(f, r, level.registryAccess());
    }

    /** The recipe as JSON in the shape newer editions' codecs write: ingredient, result or outputs, time and extras. */
    static JsonObject describe(RecipeFolds.Fold f, Recipe<?> r, RegistryAccess access) {
        JsonObject o = new JsonObject();
        List<Ingredient> ings = r.getIngredients().stream().filter(i -> !i.isEmpty()).toList();
        if (ings.size() == 1) {
            o.add("ingredient", ings.get(0).toJson());
        } else {
            JsonArray a = new JsonArray();
            ings.forEach(i -> a.add(i.toJson()));
            o.add("ingredients", a);
        }
        if (call(r, "getProbabilityOutputs") instanceof List<?> list) {
            JsonArray outs = new JsonArray();
            for (Object x : list) {
                if (call(x, "output") instanceof Ingredient ing && call(x, "quantity") instanceof Number q
                        && call(x, "probability") instanceof Number p) {
                    JsonObject e = new JsonObject();
                    e.addProperty("probability", p.doubleValue());
                    e.addProperty("count", q.intValue());
                    e.add("result", ing.toJson());
                    outs.add(e);
                }
            }
            o.add("outputs", outs);
        } else {
            ItemStack res = r.getResultItem(access);
            if (!res.isEmpty()) {
                JsonObject e = new JsonObject();
                e.addProperty("item", ForgeRegistries.ITEMS.getKey(res.getItem()).toString());
                e.addProperty("count", res.getCount());
                o.add("result", e);
            }
        }
        if (r instanceof AbstractCookingRecipe c) {
            o.addProperty("cookingTime", c.getCookingTime());
        } else if (call(r, "getProcessTime") instanceof Number t) {
            o.addProperty("processTime", t.intValue());
        }
        for (String field : new String[]{f.fluidField(), f.byproductField()}) {
            if (field == null || field.isEmpty()) {
                continue;
            }
            String cap = Character.toUpperCase(field.charAt(0)) + field.substring(1);
            Object v = call(r, "get" + cap);
            if (v == null) {
                v = call(r, field);
            }
            if (v == null && cap.endsWith("Output")) {
                v = call(r, "get" + cap.substring(0, cap.length() - "Output".length()));
            }
            if (v instanceof Number n) {
                o.addProperty(field, n.intValue());
            } else if (v instanceof FluidStack fs) {
                o.addProperty(field, fs.getAmount());
            } else if (v instanceof ItemStack st) {
                o.addProperty(field, st.getCount());
            }
        }
        return o;
    }

    private static Object call(Object target, String name) {
        try {
            Method m = target.getClass().getMethod(name);
            return m.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    static RecipeFolds.Lookup lookup() {
        return new RecipeFolds.Lookup() {
            @Override
            public RecipeFolds.IngredientStyle ingredientStyle() {
                return RecipeFolds.IngredientStyle.LEGACY;
            }

            @Override
            public String resultKey() {
                return "item";
            }

            @Override
            public String firstInTag(String tag) {
                ResourceLocation id = ResourceLocation.tryParse(tag);
                var tags = ForgeRegistries.ITEMS.tags();
                if (id == null || tags == null) {
                    return null;
                }
                return tags.getTag(TagKey.create(Registries.ITEM, id)).stream().findFirst()
                        .map(i -> ForgeRegistries.ITEMS.getKey(i).toString()).orElse(null);
            }

            @Override
            public boolean itemExists(String id) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                return rl != null && ForgeRegistries.ITEMS.containsKey(rl);
            }

            @Override
            public boolean fluidExists(String id) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                return rl != null && ForgeRegistries.FLUIDS.containsKey(rl);
            }
        };
    }
}
