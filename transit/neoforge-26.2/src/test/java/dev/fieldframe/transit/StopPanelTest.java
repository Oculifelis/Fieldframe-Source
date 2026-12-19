package dev.fieldframe.transit;

import dev.fieldframe.api.module.ButtonGrid;
import dev.fieldframe.api.world.WorldPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StopPanelTest {
    private static final WorldPos MOUTH = new WorldPos("minecraft:overworld", 0, 64, 0);
    private static final WorldPos OTHER = new WorldPos("minecraft:overworld", 0, 64, 5);

    private static List<StopPanel.Stop> stops(int n) {
        List<StopPanel.Stop> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(new StopPanel.Stop(i, 64, 0, 10 + i, "S" + i, i == 6 ? 0xFF8800 : -1, "far"));
        }
        return list;
    }

    @Test
    void straightOnUntilAStopIsPicked() {
        StopPanel p = new StopPanel();
        p.offer(MOUTH, stops(3), 0);
        assertNull(p.choose(MOUTH).target());
        assertNull(p.choose(MOUTH).refusal());
        assertEquals(1, p.buttonLamps()[StopPanel.STRAIGHT], "the Straight on lamp is lit");
    }

    @Test
    void pagesHoldFiveStopsAndClamp() {
        StopPanel p = new StopPanel();
        p.offer(MOUTH, stops(12), 0);
        assertEquals(3, p.pages());
        p.onButton(StopPanel.PREV, false);
        assertEquals(0, p.page());
        for (int i = 0; i < 5; i++) {
            p.onButton(StopPanel.NEXT, false);
        }
        assertEquals(2, p.page());
        int[] lamps = p.buttonLamps();
        assertEquals(1, lamps[StopPanel.PREV]);
        assertEquals(0, lamps[StopPanel.NEXT]);
        assertEquals(0, lamps[StopPanel.SLOTS[2]], "page 3 has two stops, the third button is empty");
    }

    @Test
    void pickedStopIsKeptByPosition() {
        StopPanel p = new StopPanel();
        List<StopPanel.Stop> list = stops(12);
        p.offer(MOUTH, list, 0);
        p.onButton(StopPanel.NEXT, false);
        p.onButton(StopPanel.SLOTS[1], false);
        assertEquals(6, p.choose(MOUTH).target().x());
        int lamp = p.buttonLamps()[StopPanel.SLOTS[1]];
        assertTrue(ButtonGrid.isColored(lamp), "a coloured stop's lamp carries its colour");
        assertEquals(1, ButtonGrid.lampState(lamp));
        assertEquals(0xFF8800, ButtonGrid.color(lamp));
        assertEquals(0, p.buttonLamps()[StopPanel.STRAIGHT]);
        list.add(0, new StopPanel.Stop(100, 64, 0, 1, "New", -1, "near"));
        p.offer(MOUTH, list, 1);
        assertEquals(6, p.choose(MOUTH).target().x(), "a new nearer stop does not move the pick");

        StopPanel q = new StopPanel();
        q.load(p.save());
        q.offer(MOUTH, list, 2);
        assertEquals(6, q.choose(MOUTH).target().x(), "the pick is saved");

        p.onButton(StopPanel.STRAIGHT, false);
        assertNull(p.choose(MOUTH).target());
        assertEquals(1, p.buttonLamps()[StopPanel.STRAIGHT]);
    }

    @Test
    void pickOffThisEntrancesLineGoesStraightOn() {
        StopPanel p = new StopPanel();
        p.offer(MOUTH, stops(2), 0);
        p.offer(OTHER, List.of(new StopPanel.Stop(50, 64, 0, 5, "Far", -1, "far")), 0);
        assertEquals(3, p.stops().size());
        p.onButton(StopPanel.SLOTS[0], false);
        assertEquals(50, p.choose(OTHER).target().x());
        assertNull(p.choose(MOUTH).target(), "the other entrance's stop is not on this line");
        assertNull(p.choose(MOUTH).refusal());
    }

    @Test
    void lostPickIsHandedToTheRoute() {
        StopPanel p = new StopPanel();
        p.offer(MOUTH, stops(2), 0);
        p.onButton(StopPanel.SLOTS[1], false);
        p.offer(MOUTH, stops(1), 1);
        StopPanel.Choice c = p.choose(MOUTH);
        assertNotNull(c.target(), "the route search decides, and refuses it as gone");
        assertEquals("S1", c.target().label());
        assertEquals(3, p.buttonLamps()[StopPanel.LAMP], "the status lamp is red");
    }

    @Test
    void mergedListKeepsTheShortestWay() {
        StopPanel p = new StopPanel();
        p.offer(MOUTH, List.of(new StopPanel.Stop(1, 2, 3, 40, "A", -1, ""), new StopPanel.Stop(4, 5, 6, 20, "B", -1, "")), 0);
        p.offer(OTHER, List.of(new StopPanel.Stop(1, 2, 3, 10, "A", -1, "")), 0);
        assertEquals(2, p.stops().size());
        assertEquals("A", p.stops().get(0).name());
        assertEquals(10, p.stops().get(0).length());
        assertFalse(p.needsOffer(MOUTH));
        assertTrue(p.needsOffer(new WorldPos("minecraft:overworld", 9, 9, 9)));
    }

    @Test
    void unnamedStopsSayWhereTheyAre() {
        assertEquals("38 blocks north-east, 6 up", StopPanel.where(27, 6, -27));
        assertEquals("12 blocks south", StopPanel.where(0, 0, 12));
        assertEquals("3 down", StopPanel.where(0, -3, 0));
        assertEquals(0xFF8800, StopPanel.color("#FF8800"));
        assertEquals(-1, StopPanel.color("#FF88"));
        assertEquals(-1, StopPanel.color("Depot"));
    }
}
