package dev.fieldframe.frameworks.compat.kubejs;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.api.multiblock.MultiblockDefinition;
import dev.fieldframe.frameworks.api.multiblock.Multiblocks;
import dev.fieldframe.frameworks.api.multiblock.ProcessBehaviour;
import dev.fieldframe.frameworks.compat.fundamentum.ScriptMultiblocks;
import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import dev.latvian.mods.kubejs.script.ScriptType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * KubeJS bridge for Frameworks pattern machines (server scripts, so {@code /reload} safe):
 * <pre>
 * FieldframeFrameworksEvents.multiblocks(e => {
 *   e.create('kubejs:blast_kiln')
 *     .layer('CCC', 'CCC', 'CKC').layer('CGC', 'G_G', 'CPC').layer('CCC', 'CEC', 'CCC')
 *     .where('C', 'fieldframe_frameworks:frame_casing').socket('P', 'fieldframe_frameworks:frame_casing')
 *     .where('G', '#c:glass_blocks').role('E', 'arc_electrode').min('E', 1).air('_')
 *     .process('fieldframe:alloying', { speed: 1.5, parallel: 2 }).storage(9, 8000, 200000)
 *   e.create('kubejs:smeltery').pattern('somepack:smeltery').sockets('P').process('kubejs:smelting')
 *   e.remove('somepack:old_kiln')
 * })
 * FieldframeFrameworks.multiblocks() // the effective machines as plain maps
 * </pre>
 */
public final class FrameworksKubeJSPlugin implements KubeJSPlugin {
    public static final EventGroup GROUP = EventGroup.of("FieldframeFrameworksEvents");
    public static final EventHandler MULTIBLOCKS = GROUP.server("multiblocks", () -> MultiblocksEventJS.class);

    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(GROUP);
    }

    @Override
    public void registerBindings(BindingRegistry bindings) {
        bindings.add("FieldframeFrameworks", new Bindings());
    }

    @Override
    public void init() {
        ScriptMultiblocks.install(collector -> {
            if (MULTIBLOCKS.hasListeners()) {
                MULTIBLOCKS.post(ScriptType.SERVER, new MultiblocksEventJS(collector));
            }
        });
    }

    /** Defines, replaces and removes pattern machines, after the datapack files. */
    public static final class MultiblocksEventJS implements KubeEvent {
        private final ScriptMultiblocks.Collector collector;

        MultiblocksEventJS(ScriptMultiblocks.Collector collector) {
            this.collector = collector;
        }

        public ScriptMultiblocks.Collector.Builder create(String id) {
            return collector.create(id);
        }

        public void remove(String id) {
            collector.remove(id);
        }
    }

    public static final class Bindings {
        /** Every effective pattern machine as a plain map. */
        public List<Map<String, Object>> multiblocks() {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map.Entry<FfId, MultiblockDefinition> e : Multiblocks.all().entrySet()) {
                MultiblockDefinition d = e.getValue();
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", e.getKey().toString());
                m.put("pattern", d.pattern().toString());
                m.put("controller", d.controller().toString());
                StringBuilder sockets = new StringBuilder();
                d.sockets().forEach(sockets::append);
                m.put("sockets", sockets.toString());
                m.put("roles", new LinkedHashMap<>(d.roles()));
                m.put("storage", Map.of("slots", d.storage().slots(), "mb", d.storage().mb(), "rf", d.storage().rf()));
                if (d.behaviour() instanceof ProcessBehaviour p) {
                    m.put("process", Map.of("family", p.family().toString(), "speed", p.speed(), "parallel", p.parallel()));
                }
                out.add(m);
            }
            return out;
        }
    }
}
