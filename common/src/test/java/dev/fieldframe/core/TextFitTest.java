package dev.fieldframe.core;

import dev.fieldframe.core.gui.TextFit;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextFitTest {
    /** Close to the vanilla font: 6 px a glyph, 4 for a space, 2 for narrow marks. */
    private static final ToIntFunction<String> W = s -> {
        int n = 0;
        for (char c : s.toCharArray()) {
            n += c == ' ' ? 4 : ".,:;!'il|".indexOf(c) >= 0 ? 2 : 6;
        }
        return n;
    };

    @Test
    void fitsUnchangedWhenShort() {
        assertEquals("Working", TextFit.fit("Working", 100, W));
    }

    @Test
    void longTextEndsInDotsAndFits() {
        String s = "Working: Ender Alloy Ingot 45%";
        String cut = TextFit.fit(s, 100, W);
        assertTrue(cut.endsWith("..."), cut);
        assertTrue(W.applyAsInt(cut) <= 100, cut);
        assertFalse(cut.contains(":..."), "no stray punctuation before the dots: " + cut);
    }

    @Test
    void wrapsOnWordsAndNeverExceedsWidth() {
        String s = "Melts metals together into alloys: bronze, invar, electrum and ender alloy.";
        List<String> lines = TextFit.wrap(s, 98, W);
        assertTrue(lines.size() > 1);
        for (String l : lines) {
            assertTrue(W.applyAsInt(l) <= 98, l);
            assertFalse(l.startsWith(" ") || l.endsWith(" "), l);
        }
        assertEquals(s, String.join(" ", lines), "no word lost");
    }

    @Test
    void capsLinesWithDots() {
        String s = "Melts metals together into alloys: bronze, invar, electrum and ender alloy.";
        List<String> lines = TextFit.wrap(s, 98, 2, W);
        assertEquals(2, lines.size());
        assertTrue(lines.get(1).endsWith("..."), lines.get(1));
        assertTrue(TextFit.cut(s, 98, 2, W));
        assertFalse(TextFit.cut("short", 98, 2, W));
    }

    @Test
    void splitsAWordLongerThanTheLine() {
        List<String> lines = TextFit.wrap("Supercalifragilistic", 30, W);
        assertTrue(lines.size() > 1);
        for (String l : lines) {
            assertTrue(W.applyAsInt(l) <= 30, l);
        }
    }
}
