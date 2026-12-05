package dev.fieldframe.neoforge.data;

import com.google.gson.JsonElement;
import dev.fieldframe.core.material.Unification;
import dev.fieldframe.neoforge.Fieldframe;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Loads {@code data/<ns>/fieldframe/unification/*.json} into {@link Unification} (format documented there). */
public final class UnificationReloadListener extends SimpleJsonResourceReloadListener<JsonElement> {
    public UnificationReloadListener() {
        super(net.minecraft.util.ExtraCodecs.JSON, net.minecraft.resources.FileToIdConverter.json("fieldframe/unification"));
    }

    @Override
    protected void apply(Map<Identifier, JsonElement> files, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, String> raw = new TreeMap<>();
        files.forEach((id, json) -> raw.put(id.toString(), json.toString()));
        List<String> errors = Unification.load(raw);
        errors.forEach(e -> Fieldframe.LOG.error("Fieldframe unification: {} (file skipped)", e));
        Fieldframe.LOG.info("Fieldframe unification: tag unifier prefers {}", Unification.fromData());
    }
}
