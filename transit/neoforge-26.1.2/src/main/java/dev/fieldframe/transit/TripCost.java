package dev.fieldframe.transit;

/**
 * What a trip costs and how long it takes; plain arithmetic so it is unit-tested without a world. The numbers are the
 * Tube Drive's tunables (packs change them with Fieldframe's tuning data or KubeJS {@code FieldframeEvents.tuning}).
 */
public final class TripCost {
    private TripCost() {
    }

    /** RF for a trip through {@code tubes} tube blocks: a fixed part to start plus a part per block. */
    public static long rf(int tubes, double perTrip, double perBlock) {
        return Math.max(0, Math.round(perTrip + perBlock * Math.max(0, tubes)));
    }

    /** Travel speed in blocks a tick: the drive's speed times the chassis speed (Speed upgrades), at least 0.05. */
    public static double speed(double base, double chassisSpeed) {
        return Math.max(0.05, base * Math.max(0, chassisSpeed));
    }

    /** A drive number at chassis tier {@code tier}: the base plus {@code perTier} for each tier above Basic. */
    public static double atTier(double base, double perTier, int tier) {
        return base + perTier * Math.max(0, tier);
    }

    /** Ticks a trip over {@code length} blocks of path takes at {@code speed} blocks a tick. */
    public static int ticks(double length, double speed) {
        return (int) Math.ceil(Math.max(0, length) / Math.max(0.05, speed));
    }
}
