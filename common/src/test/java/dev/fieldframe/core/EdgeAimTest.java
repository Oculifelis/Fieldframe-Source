package dev.fieldframe.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.core.util.EdgeAim;
import org.junit.jupiter.api.Test;

class EdgeAimTest {
    private static final EdgeAim.Covered EAST_ONLY = d -> d == WorldDir.EAST;

    @Test
    void middleOfFaceKeepsTheClickedSide() {
        assertEquals(WorldDir.UP, EdgeAim.aimed(WorldDir.UP, 0.5, 1.0, 0.5, EAST_ONLY));
    }

    @Test
    void edgeNextToCoveredSideReachesIt() {
        assertEquals(WorldDir.EAST, EdgeAim.aimed(WorldDir.UP, 0.9, 1.0, 0.5, EAST_ONLY));
        assertEquals(WorldDir.EAST, EdgeAim.aimed(WorldDir.NORTH, 0.95, 0.5, 0.0, EAST_ONLY));
    }

    @Test
    void edgeNextToOpenSideKeepsTheClickedSide() {
        assertEquals(WorldDir.UP, EdgeAim.aimed(WorldDir.UP, 0.05, 1.0, 0.5, EAST_ONLY));
        assertEquals(WorldDir.UP, EdgeAim.aimed(WorldDir.UP, 0.9, 1.0, 0.5, d -> false));
    }

    @Test
    void justOutsideTheBandKeepsTheClickedSide() {
        assertEquals(WorldDir.UP, EdgeAim.aimed(WorldDir.UP, 1 - EdgeAim.BAND - 0.01, 1.0, 0.5, EAST_ONLY));
    }

    @Test
    void cornerPicksTheNearerCoveredSide() {
        EdgeAim.Covered eastAndSouth = d -> d == WorldDir.EAST || d == WorldDir.SOUTH;
        assertEquals(WorldDir.SOUTH, EdgeAim.aimed(WorldDir.UP, 0.9, 1.0, 0.97, eastAndSouth));
        assertEquals(WorldDir.EAST, EdgeAim.aimed(WorldDir.UP, 0.97, 1.0, 0.9, eastAndSouth));
    }

    @Test
    void theClickedSideAndItsOppositeAreNeverChosen() {
        EdgeAim.Covered all = d -> true;
        assertEquals(WorldDir.UP, EdgeAim.aimed(WorldDir.UP, 0.5, 1.0, 0.5, all));
    }
}
