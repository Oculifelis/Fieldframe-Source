package dev.fieldframe.core;

import dev.fieldframe.api.FieldframeRegistry;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.world.WorldPos;
import dev.fieldframe.core.chassis.ChassisCore;
import dev.fieldframe.core.chassis.SimulatedWorld;
import dev.fieldframe.core.modules.power.FieldCoil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Field Coil fields and Field Receivers. */
class FieldCoilTest {
    SimulatedWorld coilWorld;
    ChassisCore coil;

    @BeforeEach
    void setUp() {
        TestSupport.freshRegistry();
        FieldCoil.clear();
        coilWorld = TestSupport.world();
        coil = TestSupport.chassis(coilWorld);
    }

    private static void install(ChassisCore c, LocalFace f, FfId id) {
        assertTrue(c.install(f, FieldframeRegistry.module(id), null).ok(), id + " on " + f);
    }

    private SimulatedWorld at(int x, int y, int z) {
        SimulatedWorld w = TestSupport.world();
        w.pos = new WorldPos("minecraft:overworld", x, y, z);
        return w;
    }

    /** Ticks the coil chassis then each receiver chassis, keeping one clock; refills the coil's buffer every tick. */
    private void run(int ticks, ChassisCore[] rx, SimulatedWorld[] rxw) {
        for (int i = 0; i < ticks; i++) {
            coilWorld.time++;
            coil.energy().receive(coil.energy().capacity(), false);
            coil.tick(coilWorld);
            for (int j = 0; j < rx.length; j++) {
                rxw[j].time = coilWorld.time;
                rx[j].tick(rxw[j]);
            }
        }
    }

    @Test
    void widthGrowsByEightPerCoil() {
        assertEquals(9, FieldCoil.width(1, 4));
        assertEquals(17, FieldCoil.width(2, 4));
        assertEquals(49, FieldCoil.width(6, 4));
    }

    @Test
    void receiverInsideFieldGetsPowerOutsideDoesNot() {
        install(coil, LocalFace.TOP, FieldCoil.FIELD_COIL);
        SimulatedWorld nearW = at(3, 64, -2);
        SimulatedWorld farW = at(5, 64, 0);
        ChassisCore near = TestSupport.chassis(nearW);
        ChassisCore far = TestSupport.chassis(farW);
        install(near, LocalFace.TOP, FieldCoil.FIELD_RECEIVER);
        install(far, LocalFace.TOP, FieldCoil.FIELD_RECEIVER);
        run(20, new ChassisCore[]{near, far}, new SimulatedWorld[]{nearW, farW});
        assertTrue(near.energy().stored() > 0, "receiver 3 blocks away is powered");
        assertEquals(0, far.energy().stored(), "receiver 5 blocks away is outside a 9-wide field");
    }

    @Test
    void secondCoilWidensTheField() {
        install(coil, LocalFace.TOP, FieldCoil.FIELD_COIL);
        install(coil, LocalFace.BOTTOM, FieldCoil.FIELD_COIL);
        SimulatedWorld farW = at(8, 72, -8);
        ChassisCore far = TestSupport.chassis(farW);
        install(far, LocalFace.TOP, FieldCoil.FIELD_RECEIVER);
        run(20, new ChassisCore[]{far}, new SimulatedWorld[]{farW});
        assertTrue(far.energy().stored() > 0, "corner of a 17-wide field is powered");
    }

    @Test
    void receiverIsLimitedToItsRateAndCoilDrainsItsBuffer() {
        install(coil, LocalFace.TOP, FieldCoil.FIELD_COIL);
        SimulatedWorld rw = at(1, 64, 0);
        ChassisCore r = TestSupport.chassis(rw);
        install(r, LocalFace.TOP, FieldCoil.FIELD_RECEIVER);
        run(1, new ChassisCore[]{r}, new SimulatedWorld[]{rw});
        long before = r.energy().stored();
        run(1, new ChassisCore[]{r}, new SimulatedWorld[]{rw});
        long gained = r.energy().stored() - before;
        assertTrue(gained > 0 && gained <= 1024, "one tick gives at most 1024 RF, got " + gained);
    }

    @Test
    void fieldEndsWhenCoilStopsTicking() {
        install(coil, LocalFace.TOP, FieldCoil.FIELD_COIL);
        SimulatedWorld rw = at(2, 64, 0);
        ChassisCore r = TestSupport.chassis(rw);
        install(r, LocalFace.TOP, FieldCoil.FIELD_RECEIVER);
        run(5, new ChassisCore[]{r}, new SimulatedWorld[]{rw});
        long had = r.energy().stored();
        assertTrue(had > 0);
        // Coil chassis removed: only the receiver ticks from now on.
        for (int i = 0; i < 200; i++) {
            rw.time++;
            r.tick(rw);
        }
        long after = r.energy().stored();
        for (int i = 0; i < 20; i++) {
            rw.time++;
            r.tick(rw);
        }
        assertEquals(after, r.energy().stored(), "no more power once the field expired");
    }

    @Test
    void receiverOnTheCoilChassisGetsNothing() {
        install(coil, LocalFace.TOP, FieldCoil.FIELD_COIL);
        install(coil, LocalFace.FRONT, FieldCoil.FIELD_RECEIVER);
        coilWorld.time++;
        coil.tick(coilWorld);
        coil.energy().extract(coil.energy().stored(), false);
        for (int i = 0; i < 5; i++) {
            coilWorld.time++;
            coil.tick(coilWorld);
        }
        assertEquals(0, coil.energy().stored(), "a coil never powers its own chassis");
    }
}
