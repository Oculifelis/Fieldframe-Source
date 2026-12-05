package dev.fieldframe.neoforge.data;

import com.google.gson.JsonElement;
import dev.fieldframe.core.endertech.ExchangerTuning;
import dev.fieldframe.neoforge.Fieldframe;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Loads {@code data/<ns>/fieldframe/exchanger/*.json} into {@link ExchangerTuning} (format documented there). */
public final class ExchangerReloadListener extends SimpleJsonResourceReloadListener<JsonElement> {
    public ExchangerReloadListener() {
        super(net.minecraft.util.ExtraCodecs.JSON, net.minecraft.resources.FileToIdConverter.json("fieldframe/exchanger"));
    }

    @Override
    protected void apply(Map<Identifier, JsonElement> files, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, String> raw = new TreeMap<>();
        files.forEach((id, json) -> raw.put(id.toString(), json.toString()));
        List<String> errors = ExchangerTuning.load(raw);
        errors.forEach(e -> Fieldframe.LOG.error("Fieldframe exchanger tuning: {} (file skipped)", e));
        Fieldframe.LOG.info("Fieldframe exchanger tuning: {} files", files.size());
    }
}
