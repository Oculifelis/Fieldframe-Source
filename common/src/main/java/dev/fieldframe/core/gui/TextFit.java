package dev.fieldframe.core.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Fits screen text into a width the same way on every loader and version: whole words wrap to the next line, and text
 * that still does not fit ends in "..." (the screen then shows the full text as a tooltip). The width of a string comes
 * from the game font, passed in as {@code font::width}.
 */
public final class TextFit {
    public static final String DOTS = "...";

    private TextFit() {
    }

    /** The longest start of {@code s} no wider than {@code w}. */
    public static String head(String s, int w, ToIntFunction<String> width) {
        if (w <= 0) {
            return "";
        }
        if (width.applyAsInt(s) <= w) {
            return s;
        }
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (width.applyAsInt(s.substring(0, mid)) <= w) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return s.substring(0, lo);
    }

    /** {@code s} when it fits in {@code w}, else its start (cut at a word when one is near) followed by "...". */
    public static String fit(String s, int w, ToIntFunction<String> width) {
        if (width.applyAsInt(s) <= w) {
            return s;
        }
        int room = w - width.applyAsInt(DOTS);
        String head = head(s, room, width);
        int space = head.lastIndexOf(' ');
        // Prefer ending on a whole word unless that throws away more than a third of the room.
        if (space > 0 && width.applyAsInt(head.substring(0, space)) >= room * 2 / 3) {
            head = head.substring(0, space);
        }
        head = head.stripTrailing();
        while (!head.isEmpty() && ",;:-".indexOf(head.charAt(head.length() - 1)) >= 0) {
            head = head.substring(0, head.length() - 1).stripTrailing();
        }
        return head + DOTS;
    }

    /** Word-wrapped lines of {@code s}, each no wider than {@code w}; a word longer than a line is split. */
    public static List<String> wrap(String s, int w, ToIntFunction<String> width) {
        List<String> out = new ArrayList<>();
        for (String para : s.split("\n", -1)) {
            String line = "";
            for (String word : para.trim().split(" +")) {
                if (word.isEmpty()) {
                    continue;
                }
                String joined = line.isEmpty() ? word : line + " " + word;
                if (width.applyAsInt(joined) <= w) {
                    line = joined;
                    continue;
                }
                if (!line.isEmpty()) {
                    out.add(line);
                }
                line = word;
                while (width.applyAsInt(line) > w) {
                    String part = head(line, w, width);
                    if (part.isEmpty()) {
                        part = line.substring(0, 1);
                    }
                    out.add(part);
                    line = line.substring(part.length());
                }
            }
            out.add(line);
        }
        return out;
    }

    /**
     * Wrapped lines of {@code s}, at most {@code maxLines}; when more were needed the last one shown ends in "...".
     */
    public static List<String> wrap(String s, int w, int maxLines, ToIntFunction<String> width) {
        List<String> all = wrap(s, w, width);
        if (all.size() <= maxLines || maxLines <= 0) {
            return maxLines <= 0 ? new ArrayList<>() : all;
        }
        List<String> out = new ArrayList<>(all.subList(0, maxLines));
        String rest = String.join(" ", all.subList(maxLines - 1, all.size()));
        out.set(maxLines - 1, fit(rest, w, width));
        return out;
    }

    /** Whether {@code s} needs more than {@code maxLines} lines at width {@code w}. */
    public static boolean cut(String s, int w, int maxLines, ToIntFunction<String> width) {
        return wrap(s, w, width).size() > maxLines;
    }
}
