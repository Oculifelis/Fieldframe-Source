package dev.fieldframe.core;

import dev.fieldframe.core.gui.SidePick;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SidePickTest {
    @Test
    void snapshotsDecideTheSideUntilOneIsPicked() {
        assertEquals(3, new SidePick().settle(3, 1000));
    }

    @Test
    void lateSnapshotDoesNotFlipThePickBack() {
        SidePick p = new SidePick();
        p.picked(2, 1000);
        assertEquals(2, p.settle(0, 1050), "sent before the server heard about the pick");
        assertEquals(2, p.settle(2, 1100), "the picked side arrives");
    }

    @Test
    void quickPicksThereAndBackShowTheLastOne() {
        SidePick p = new SidePick();
        p.picked(1, 1000);
        p.picked(4, 1100);
        p.picked(1, 1200);
        assertEquals(1, p.settle(1, 1300));
        assertEquals(1, p.settle(4, 1400), "the answer to the pick in between");
        assertEquals(1, p.settle(1, 1500));
    }

    @Test
    void theServerDecidesAgainAfterTheTimeout() {
        SidePick p = new SidePick();
        p.picked(5, 1000);
        assertEquals(5, p.settle(0, 1000 + SidePick.TIMEOUT_MS - 1));
        assertEquals(0, p.settle(0, 1000 + SidePick.TIMEOUT_MS));
    }
}
