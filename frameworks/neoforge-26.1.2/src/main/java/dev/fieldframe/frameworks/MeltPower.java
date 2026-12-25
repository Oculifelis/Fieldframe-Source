package dev.fieldframe.frameworks;

import dev.fieldframe.api.resource.EnergyStore;

/**
 * What the Foundry pays to melt. Lava is a fuel, so it costs {@code foundry.lava_rf_per_mb} (51), more than the 50 RF per
 * mB it gives in a Fluid Engine; everything else costs {@code foundry.melt_rf_per_mb}. An item that costs more than the
 * frame's buffer can hold after heating is paid for in parts.
 */
final class MeltPower {
    static final String LAVA = "minecraft:lava";

    /** RF already paid toward the next melt. */
    private long paid;

    static long cost(String fluid, long mb) {
        long perMb = FwTuning.getLong("foundry.melt_rf_per_mb");
        if (LAVA.equals(fluid)) {
            perMb = Math.max(perMb, FwTuning.getLong("foundry.lava_rf_per_mb"));
        }
        return perMb * mb;
    }

    long paid() {
        return paid;
    }

    void setPaid(long rf) {
        paid = Math.max(0, rf);
    }

    /**
     * Whether {@code cost} can be paid now. Heating takes {@code heat} RF every tick before anything melts, so a full
     * buffer holds {@code capacity - heat} at most. When that never covers the cost, what is stored above a reserve of ten
     * ticks of heating (at most half of what is left after heating) is paid in advance.
     */
    boolean ready(EnergyStore energy, long cost, long heat) {
        long need = Math.max(0, cost - paid);
        if (energy.extract(need, true) >= need) {
            return true;
        }
        long most = Math.max(0, energy.capacity() - heat);
        if (cost > most) {
            long part = Math.min(need, energy.stored() - Math.min(heat * 10, most / 2));
            if (part > 0) {
                paid += energy.extract(part, false);
            }
        }
        return false;
    }

    /** Pays {@code cost}, the part paid in advance first. Call only after {@link #ready} said yes. */
    void pay(EnergyStore energy, long cost) {
        long before = Math.min(paid, cost);
        paid -= before;
        energy.extract(cost - before, false);
    }
}
