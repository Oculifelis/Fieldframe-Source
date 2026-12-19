package dev.fieldframe.core.modules;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.ModuleCategory;
import dev.fieldframe.api.module.ModuleDefinition;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The config's group switches ({@code [groups]} in {@code fieldframe-common.toml}): one per module family and one per
 * module that exists only alongside another mod. A group that is off switches all its modules off server-wide, the
 * same way a single id in {@code [machines] disabled} does.
 */
public final class ModuleGroups {
    /** Compat groups: config key to the modules that exist only with that mod. */
    public static final Map<String, Set<FfId>> COMPAT = new LinkedHashMap<>();

    static {
        COMPAT.put("railcraft", Set.of(BuiltinModules.ROLLING_MACHINE));
        COMPAT.put("bundled_cables", Set.of(BuiltinModules.BUNDLED_PORT));
    }

    private ModuleGroups() {
    }

    /** Config key of a module family group. */
    public static String familyKey(ModuleCategory c) {
        return c.key();
    }

    /** Every registered module a switched-off group covers; {@code on} answers by config key. */
    public static Set<FfId> disabled(Predicate<String> on) {
        Set<FfId> out = new HashSet<>();
        for (ModuleDefinition def : FieldframeRegistry.modules()) {
            if (def.category() != null && !on.test(familyKey(def.category()))) {
                out.add(def.id());
            }
        }
        // Only registered modules: tuning rejects the whole batch on an id this edition never registered
        // (no Rolling Machine without Railcraft, no Bundled Port on 26.x).
        COMPAT.forEach((key, ids) -> {
            if (!on.test(key)) {
                ids.stream().filter(id -> FieldframeRegistry.modules().stream().anyMatch(def -> def.id().equals(id)))
                        .forEach(out::add);
            }
        });
        return out;
    }
}
