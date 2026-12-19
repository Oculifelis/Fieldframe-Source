package dev.fieldframe.forge.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.fieldframe.core.material.RecipeFolds;
import dev.fieldframe.forge.Fieldframe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Loads {@code data/<ns>/fieldframe/recipe_folds/*.json} into {@link RecipeFolds} (format documented there). */
public final class RecipeFoldReloadListener extends SimpleJsonResourceReloadListener {
    public RecipeFoldReloadListener() {
        super(new Gson(), "fieldframe/recipe_folds");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager rm, ProfilerFiller profiler) {
        dev.fieldframe.forge.recipe.RecipeFoldMirror.resources(rm);
        Map<String, String> raw = new TreeMap<>();
        files.forEach((id, json) -> raw.put(id.toString(), json.toString()));
        List<String> errors = RecipeFolds.load(raw);
        errors.forEach(e -> Fieldframe.LOG.error("Fieldframe recipe folds: {} (entry skipped)", e));
        Fieldframe.LOG.info("Fieldframe recipe folds: {} files", files.size());
    }
}
