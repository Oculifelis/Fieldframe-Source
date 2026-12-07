package dev.fieldframe.transit;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server settings for laying tubes (synced to clients, so the preview agrees). Defaults apply until it is loaded. */
public final class TransitConfig {
    private TransitConfig() {
    }

    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.DoubleValue MAX_CURVE_LENGTH;
    private static final ForgeConfigSpec.DoubleValue MIN_BEND_RADIUS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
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
