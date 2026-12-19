package dev.fieldframe.forge;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.ModuleCategory;
import dev.fieldframe.core.modules.ModuleGroups;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code config/fieldframe-common.toml}. Switches that are easier in a config file than in a datapack:
 * <ul>
 *   <li>{@code [groups]}: whole module families and the modules that come with another mod, all on by default.</li>
 *   <li>{@code [machines] disabled}: module ids switched off server-wide, same effect as a tuning file with
 *       {@code "disabled": true}.</li>
 * </ul>
 * Everything else (recipes, fuels, tunables, recipe folds) is datapack data; ores belong to Metallurgy. See docs/configuration.md.
 */
public final class FfConfig {
    private FfConfig() {
    }

    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED;
    private static final Map<String, ForgeConfigSpec.BooleanValue> GROUPS = new HashMap<>();

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Module groups. A group that is off switches all its modules off on this server;",
                "players still see them and installed ones show DISABLED_BY_CONFIG.").push("groups");
        for (ModuleCategory c : ModuleCategory.values()) {
            GROUPS.put(ModuleGroups.familyKey(c), b.comment("All " + ModuleGroups.familyKey(c) + " modules.")
                    .define(ModuleGroups.familyKey(c), true));
        }
        GROUPS.put("railcraft", b.comment("The Rolling Machine (only present with Railcraft).").define("railcraft", true));
        GROUPS.put("bundled_cables", b.comment("The Bundled Port (only present with MoreRed or Project Red).").define("bundled_cables", true));
        b.pop();
        b.comment("Machines switched off on this server (module ids, e.g. \"fieldframe:nullifier\").",
                "Players still see them; installed ones show DISABLED_BY_CONFIG.").push("machines");
        DISABLED = b.defineListAllowEmpty(List.of("disabled"), List::of, o -> o instanceof String s && FfId.tryParse(s) != null);
        b.pop();
        SPEC = b.build();
    }

    public static Set<FfId> disabledModules() {
        Set<FfId> out = new HashSet<>();
        try {
            for (String s : DISABLED.get()) {
                FfId id = FfId.tryParse(s);
                if (id != null) {
                    out.add(id);
                }
            }
            out.addAll(ModuleGroups.disabled(key -> {
                ForgeConfigSpec.BooleanValue v = GROUPS.get(key);
                return v == null || v.get();
            }));
        } catch (IllegalStateException notLoaded) {
            // Config not loaded yet: nothing disabled.
        }
        return out;
    }
}
