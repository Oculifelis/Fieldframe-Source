package dev.fieldframe.neoforge.recipe;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.core.material.RecipeFilters;
import dev.fieldframe.core.material.RecipeFolds;
import dev.fieldframe.neoforge.Fieldframe;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads other mods' machine recipes named in the fold table ({@link RecipeFolds}, {@code fieldframe/recipe_folds}) from
 * the loaded recipes and turns them into Fieldframe recipes, so Railcraft's crusher, coke oven and blast furnace recipes
 * run in the Crusher, Pyrolyzer and Heater. Each recipe is encoded with its own codec, so its load conditions
 * and pack edits apply. A fold key may name a recipe type or, when no type has that id, a recipe serializer (Railcraft
 * 26.1.2 writes its crusher recipes as {@code railcraft:crusher} under the {@code railcraft:crushing} type). A key whose
 * mod is not installed is skipped, so nothing happens without that mod. A recipe reached by two keys folds once.
 */
public final class RecipeFoldMirror {
    public record Folded(RecipeFolds.Fold fold, RecipeHolder<FfProcessRecipe> holder) {
    }

    private RecipeFoldMirror() {
    }

    /** The recipe types of enabled folds whose mod is installed. */
    public static List<RecipeType<?>> types() {
        List<RecipeType<?>> out = new ArrayList<>();
        for (RecipeFolds.Fold f : RecipeFolds.all()) {
            Identifier id = Identifier.tryParse(f.type());
            if (id != null) {
                BuiltInRegistries.RECIPE_TYPE.getOptional(id).ifPresent(out::add);
            }
        }
        return out;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List<Folded> read(RecipeMap map, HolderLookup.Provider registries) {
        List<Folded> out = new ArrayList<>();
        if (map == null) {
            return out;
        }
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        RecipeFolds.Lookup lookup = lookup(registries);
        java.util.Set<Identifier> seen = new java.util.HashSet<>();
        for (RecipeFolds.Fold f : RecipeFolds.all()) {
            Identifier typeId = Identifier.tryParse(f.type());
            if (typeId == null) {
                continue;
            }
            RecipeType type = BuiltInRegistries.RECIPE_TYPE.getOptional(typeId).orElse(null);
            Iterable<?> source;
            if (type != null) {
                source = map.byType(type);
            } else if (BuiltInRegistries.RECIPE_SERIALIZER.containsKey(typeId)) {
                List<RecipeHolder<?>> bySerializer = new ArrayList<>();
                for (Object raw : map.values()) {
                    RecipeHolder<?> h = (RecipeHolder<?>) raw;
                    if (typeId.equals(BuiltInRegistries.RECIPE_SERIALIZER.getKey(h.value().getSerializer()))) {
                        bySerializer.add(h);
                    }
                }
                source = bySerializer;
            } else {
                continue;
            }
            String serializer = FfContent.PROCESS_SERIALIZERS.containsKey(f.family().path()) && f.family().namespace().equals(Fieldframe.MOD_ID)
                    ? f.family().path() : "process";
            int skipped = 0;
            for (Object raw : source) {
                RecipeHolder<?> holder = (RecipeHolder<?>) raw;
                String srcId = holder.id().identifier().toString();
                try {
                    FfId ffId = RecipeFolds.foldedId(f, srcId);
                    Identifier rl = Identifier.fromNamespaceAndPath(ffId.namespace(), ffId.path());
                    if (overridden(map, rl) || RecipeFilters.removed(ffId, f.family()) || !seen.add(rl)) {
                        continue;
                    }
                    JsonObject src = Recipe.DIRECT_CODEC.encodeStart(ops, holder.value()).getOrThrow().getAsJsonObject();
                    JsonObject ff = RecipeFolds.convert(f, src, lookup);
                    FfProcessRecipe r = FfContent.PROCESS_SERIALIZERS.get(serializer).get().codec().codec().parse(ops, ff).getOrThrow();
                    out.add(new Folded(f, new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, rl), r)));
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

    /** Another mod's recipe as its own JSON (tests), or null when it is not loaded. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static JsonObject describe(net.minecraft.server.level.ServerLevel level, String recipeId) {
        Identifier id = Identifier.tryParse(recipeId);
        RecipeHolder<?> holder = id == null ? null
                : level.getServer().getRecipeManager().recipeMap().byKey((ResourceKey) ResourceKey.create(Registries.RECIPE, id));
        if (holder == null) {
            return null;
        }
        return Recipe.DIRECT_CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), holder.value())
                .getOrThrow().getAsJsonObject();
    }

    static RecipeFolds.Lookup lookup(HolderLookup.Provider registries) {
        var items = registries.lookupOrThrow(Registries.ITEM);
        return new RecipeFolds.Lookup() {
            @Override
            public RecipeFolds.IngredientStyle ingredientStyle() {
                return RecipeFolds.IngredientStyle.STRING;
            }

            @Override
            public String resultKey() {
                return "id";
            }

            @Override
            public String firstInTag(String tag) {
                Identifier id = Identifier.tryParse(tag);
                if (id == null) {
                    return null;
                }
                return items.get(TagKey.create(Registries.ITEM, id))
                        .flatMap(set -> set.stream().findFirst())
                        .flatMap(h -> h.unwrapKey())
                        .map(k -> k.identifier().toString())
                        .orElse(null);
            }

            @Override
            public boolean itemExists(String id) {
                Identifier rl = Identifier.tryParse(id);
                return rl != null && BuiltInRegistries.ITEM.containsKey(rl);
            }

            @Override
            public boolean fluidExists(String id) {
                Identifier rl = Identifier.tryParse(id);
                return rl != null && BuiltInRegistries.FLUID.containsKey(rl);
            }
        };
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean overridden(RecipeMap map, Identifier id) {
        return map.byKey((ResourceKey) ResourceKey.create(Registries.RECIPE, id)) != null;
    }
}
