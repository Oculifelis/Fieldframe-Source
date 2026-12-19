package dev.fieldframe.core;

import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.api.module.ButtonGrid;
import dev.fieldframe.api.module.ButtonLabel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ButtonGridTest {
    private static final ButtonGrid G = new ButtonGrid(4, 4, 1, 1, 4, 3);

    @Test
    void texelMappingOnTheFourSides() {
        // Block-local hit at the top-left of the face as seen facing it: v just under 1.0 in y.
        assertArrayEquals(new int[]{0, 0}, ButtonGrid.texel(WorldDir.SOUTH, 0.01, 0.99, 1));
        assertArrayEquals(new int[]{0, 0}, ButtonGrid.texel(WorldDir.NORTH, 0.99, 0.99, 0));
        assertArrayEquals(new int[]{0, 0}, ButtonGrid.texel(WorldDir.EAST, 1, 0.99, 0.99));
        assertArrayEquals(new int[]{0, 0}, ButtonGrid.texel(WorldDir.WEST, 0, 0.99, 0.01));
        // Bottom-right.
        assertArrayEquals(new int[]{15, 15}, ButtonGrid.texel(WorldDir.SOUTH, 0.99, 0.01, 1));
        assertArrayEquals(new int[]{15, 15}, ButtonGrid.texel(WorldDir.NORTH, 0.01, 0.01, 0));
        assertArrayEquals(new int[]{15, 15}, ButtonGrid.texel(WorldDir.EAST, 1, 0.01, 0.01));
        assertArrayEquals(new int[]{15, 15}, ButtonGrid.texel(WorldDir.WEST, 0, 0.01, 0.99));
        // Edges clamp.
        assertArrayEquals(new int[]{15, 0}, ButtonGrid.texel(WorldDir.SOUTH, 1.0, 1.0, 1));
    }

    @Test
    void topAndBottomHaveNoButtons() {
        assertNull(ButtonGrid.texel(WorldDir.UP, 0.5, 1, 0.5));
        assertEquals(-1, G.hit(WorldDir.DOWN, 0.5, 0, 0.5));
    }

    @Test
    void buttonsAreNumberedRowByRowAndGapsMiss() {
        assertEquals(0, G.button(1, 1));
        assertEquals(0, G.button(3, 3));
        assertEquals(-1, G.button(4, 1));
        assertEquals(-1, G.button(1, 4));
        assertEquals(-1, G.button(0, 0));
        assertEquals(1, G.button(5, 1));
        assertEquals(4, G.button(1, 5));
        assertEquals(15, G.button(13, 13));
        assertEquals(15, G.button(15, 15));
        assertEquals(-1, G.button(16, 5));
    }

    @Test
    void hitPicksTheButtonOnEveryFace() {
        // Centre of button 5 (column 1, row 1): texels 5..7, so u = v = 6.5/16.
        double u = 6.5 / 16;
        double y = 1 - u;
        assertEquals(5, G.hit(WorldDir.SOUTH, u, y, 1));
        assertEquals(5, G.hit(WorldDir.NORTH, 1 - u, y, 0));
        assertEquals(5, G.hit(WorldDir.EAST, 1, y, 1 - u));
        assertEquals(5, G.hit(WorldDir.WEST, 0, y, u));
    }

    @Test
    void lampIsTheUpperLeftTwoByTwoOnSmallCaps() {
        assertArrayEquals(new float[]{5, 5, 7, 7}, G.lamp(5));
    }

    @Test
    void lampIsATopStripOnFourWideCaps() {
        ButtonGrid g = new ButtonGrid(3, 3, 1, 1, 5, 4);
        assertArrayEquals(new float[]{2, 1, 4, 2}, g.lamp(0));
        assertArrayEquals(new float[]{7, 11, 9, 12}, g.lamp(7));
        assertArrayEquals(new float[]{6, 11, 10, 15}, g.cap(7));
    }

    @Test
    void colouredLampValues() {
        int v = ButtonGrid.colored(0x12AB34, true);
        assertTrue(ButtonGrid.isColored(v));
        assertEquals(1, ButtonGrid.lampState(v));
        assertEquals(0x12AB34, ButtonGrid.color(v));
        int d = ButtonGrid.colored(0xFFFFFF, false);
        assertEquals(0, ButtonGrid.lampState(d));
        assertEquals(0xFFFFFF, ButtonGrid.color(d));
        assertFalse(ButtonGrid.isColored(2));
        assertEquals(2, ButtonGrid.lampState(2));
    }

    @Test
    void gridMustFit() {
        assertThrows(IllegalArgumentException.class, () -> new ButtonGrid(4, 4, 2, 1, 4, 3));
        assertThrows(IllegalArgumentException.class, () -> new ButtonGrid(1, 1, 0, 0, 2, 3));
    }

    @Test
    void labelsRoundTrip() {
        ButtonLabel l = ButtonLabel.of("k.x", "Mill", "38 blocks");
        assertEquals(l, ButtonLabel.unpack(l.pack()));
        assertEquals(ButtonLabel.of("k.y"), ButtonLabel.unpack(ButtonLabel.of("k.y").pack()));
        assertNull(ButtonLabel.unpack(""));
    }
}
