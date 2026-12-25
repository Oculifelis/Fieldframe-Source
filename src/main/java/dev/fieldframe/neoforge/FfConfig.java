package dev.fieldframe.neoforge;

import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.module.ModuleCategory;
import dev.fieldframe.core.modules.ModuleGroups;
import net.neoforged.neoforge.common.ModConfigSpec;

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
 *   <li>{@code [claims] check_claims}: machines that act on creatures, items and experience ask land claims first.</li>
 * </ul>
 * Everything else (recipes, fuels, tunables, recipe folds) is datapack data; ores belong to Metallurgy. See docs/configuration.md.
 */
public final class FfConfig {
    private FfConfig() {
    }

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED;
    private static final ModConfigSpec.BooleanValue CHECK_CLAIMS;
    private static final Map<String, ModConfigSpec.BooleanValue> GROUPS = new HashMap<>();

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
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
        DISABLED = b.defineListAllowEmpty("disabled", List.of(), () -> "fieldframe:example",
                o -> o instanceof String s && FfId.tryParse(s) != null);
        b.pop();
        b.comment("Land claims.").push("claims");
        CHECK_CLAIMS = b.comment("Machines that pick up items or experience, push creatures, attack mobs or hold an animal",
                "leave everything alone where the machine's owner may not build.").define("check_claims", true);
        b.pop();
        SPEC = b.build();
    }

    /** Machines that act on creatures, dropped items and experience respect land claims. On until the config says no. */
    public static boolean checkClaims() {
        try {
            return CHECK_CLAIMS.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    /** For tests: the switch itself. */
    public static void setCheckClaims(boolean on) {
        CHECK_CLAIMS.set(on);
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
                ModConfigSpec.BooleanValue v = GROUPS.get(key);
                return v == null || v.get();
            }));
        } catch (IllegalStateException notLoaded) {
            // Config not loaded yet: nothing disabled.
        }
        return out;
    }
}
