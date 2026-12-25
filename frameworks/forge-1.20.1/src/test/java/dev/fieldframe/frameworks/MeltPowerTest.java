package dev.fieldframe.frameworks;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeltPowerTest {
    @AfterEach
    void reset() {
        FwTuning.reset();
    }

    @Test
    void lavaCostsMoreThanItGives() {
        assertTrue(MeltPower.cost("minecraft:lava", 250) > 250 * 50, "cobblestone");
        assertEquals(51_000, MeltPower.cost("minecraft:lava", 1_000));
        assertEquals(14 * 144, MeltPower.cost("metallurgy:copper", 144), "metals keep their cost");
    }

    @Test
    void aHigherMeltCostAppliesToLavaToo() {
        FwTuning.load(Map.of("a.json", "{\"foundry\": {\"melt_rf_per_mb\": 80}}"));
        assertEquals(80_000, MeltPower.cost("minecraft:lava", 1_000));
    }

    @Test
    void aSmallBufferPaysInPartsAndPaysItAll() {
        PlasmaTest.Buffer buffer = new PlasmaTest.Buffer(16_000);
        MeltPower power = new MeltPower();
        long cost = MeltPower.cost("minecraft:lava", 1_000);
        long received = buffer.stored();
        int passes = 0;
        while (!power.ready(buffer, cost, 40)) {
            assertTrue(buffer.stored() >= 400, "the heating keeps its share");
            assertTrue(++passes < 20, "never gets there");
            received += buffer.receive(5_000, false);
        }
        power.pay(buffer, cost);
        assertEquals(cost, received - buffer.stored());
        assertEquals(0, power.paid());
    }

    /** Heating is taken first, so a full 16,000 RF buffer never holds the 12,750 RF for cobblestone at 82 crucibles. */
    @Test
    void manyCruciblesOnASmallBufferStillMelt() {
        long cost = MeltPower.cost("minecraft:lava", 250);
        for (int crucibles : new int[] {81, 82, 200, 300, 390}) {
            long heat = 40L * crucibles;
            PlasmaTest.Buffer buffer = new PlasmaTest.Buffer(16_000);
            MeltPower power = new MeltPower();
            long in = buffer.stored();
            long heating = 0;
            boolean ready = false;
            for (int tick = 1; tick <= 2_000 && !ready; tick++) {
                in += buffer.receive(16_000, false);
                assertEquals(heat, buffer.extract(heat, false), "heating is always paid");
                heating += heat;
                ready = tick % 10 == 0 && power.ready(buffer, cost, heat);
            }
            assertTrue(ready, crucibles + " crucibles never melt");
            power.pay(buffer, cost);
            assertEquals(cost, in - heating - buffer.stored(), crucibles + " crucibles pay the full cost");
            assertEquals(0, power.paid());
        }
    }

    @Test
    void aCostTheBufferCanHoldWaitsWithoutPaying() {
        PlasmaTest.Buffer buffer = new PlasmaTest.Buffer(16_000);
        buffer.extract(10_000, false);
        MeltPower power = new MeltPower();
        assertFalse(power.ready(buffer, 12_750, 40));
        assertEquals(6_000, buffer.stored());
        assertEquals(0, power.paid());
    }
}
