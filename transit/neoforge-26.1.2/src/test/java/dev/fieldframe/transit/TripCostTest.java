package dev.fieldframe.transit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TripCostTest {
    @Test
    void costIsFixedPartPlusPerBlock() {
        assertEquals(380, TripCost.rf(9, 200, 20));
        assertEquals(200, TripCost.rf(0, 200, 20));
        assertEquals(200, TripCost.rf(-3, 200, 20), "a negative length costs like none");
    }

    @Test
    void speedUpgradesMultiplyAndNeverStop() {
        assertEquals(1.6, TripCost.speed(0.8, 2.0), 1e-9);
        assertEquals(0.05, TripCost.speed(0.8, 0), 1e-9);
    }

    @Test
    void tiersAddPerTierAboveBasic() {
        assertEquals(20_000, TripCost.atTier(20_000, 20_000, 0), 1e-9);
        assertEquals(100_000, TripCost.atTier(20_000, 20_000, 4), 1e-9);
        assertEquals(768, TripCost.atTier(256, 128, 4), 1e-9);
        assertEquals(256, TripCost.atTier(256, 128, -1), 1e-9, "a bad tier counts as Basic");
    }

    @Test
    void ticksRoundUp() {
        assertEquals(15, TripCost.ticks(12, 0.8));
        assertEquals(0, TripCost.ticks(0, 0.8));
    }
}
