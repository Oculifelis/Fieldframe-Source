package dev.fieldframe.transit;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings for laying tubes (synced to clients, so the preview agrees). Defaults apply until it is loaded. */
public final class TransitConfig {
    private TransitConfig() {
    }

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue MAX_CURVE_LENGTH;
    private static final ModConfigSpec.DoubleValue MIN_BEND_RADIUS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MAX_CURVE_LENGTH = b.comment("Longest single tube curve, in blocks (a line can join any number of them).")
                .defineInRange("max_curve_length", 32.0, 1.0, 128.0);
        MIN_BEND_RADIUS = b.comment("Tightest bend a curve may have, in blocks of radius.")
                .defineInRange("min_bend_radius", 1.0, 0.25, 16.0);
        SPEC = b.build();
    }

    public static double maxCurveLength() {
        return SPEC.isLoaded() ? MAX_CURVE_LENGTH.get() : 32.0;
    }

    public static double minBendRadius() {
        return SPEC.isLoaded() ? MIN_BEND_RADIUS.get() : 1.0;
    }
}
