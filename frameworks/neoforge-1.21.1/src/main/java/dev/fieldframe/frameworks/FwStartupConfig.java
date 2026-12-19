package dev.fieldframe.frameworks;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Startup switches of Fieldframe Frameworks ({@code config/fieldframe_frameworks-startup.toml}), read before anything
 * registers: a group that is off registers nothing and loads none of its code.
 */
public final class FwStartupConfig {
    private FwStartupConfig() {
    }

    public static final ModConfigSpec SPEC;
    /** The Alveary (Complicated Bees housing); only present with Complicated Bees. */
    public static final ModConfigSpec.BooleanValue ALVEARY;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("compat");
        ALVEARY = b.comment("The Alveary multiblock (only present with Complicated Bees).").define("complicated_bees", true);
        b.pop();
        SPEC = b.build();
    }
}
