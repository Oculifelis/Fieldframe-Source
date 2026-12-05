package dev.fieldframe.core.endertech;

/**
 * The Exchanger settings screen, drawn with plain fills and text so every loader shares one layout and one set of
 * click targets. Loaders adapt their GUI graphics to {@link Canvas}, draw the two item icons at {@link #TOOL_ICON} and
 * {@link #BLOCK_ICON}, and send the returned action through their key packet.
 */
public final class ExchangerPanel {
    public static final int W = 196, H = 132;
    /** Item icon positions (16x16) relative to the panel corner. */
    public static final int[] TOOL_ICON = {6, 5}, BLOCK_ICON = {61, 27};

    static final int PANEL_BG = 0xFF3D4043, PANEL_HI = 0xFF63676B, PANEL_LO = 0xFF1E2022, EDGE = 0xFF000000;
    static final int SLOT_FILL = 0xFF17191B, SLOT_DARK = 0xFF0B0C0D, SLOT_LIGHT = 0xFF6C7074;
    static final int INPUT = 0xFF0A76D0, TITLE = 0xFFE6E6E6, SUB = 0xFF9EA2A6, OK = 0xFF7CD67C, HEAD = 0xFFFFF2C0;
    static final int OFF_BG = 0xFF2A2C2F, OFF_HI = 0xFF45484B, OFF_LO = 0xFF18191B, ON_HI = 0xFF8A8F94;
    static final int TEAL = 0xFF2FB9A6, TEAL_DARK = 0xFF1E8F80, LAMP_OFF = 0xFF4A2420, HOVER = 0x30FFFFFF;

    /** Fuzzy chance box: left click raises it, right click lowers it, scrolling does either. */
    public static final int FUZZY_BOX = -2;

    /** GUI drawing the loader provides. */
    public interface Canvas {
        void fill(int x0, int y0, int x1, int y1, int argb);

        void text(int x, int y, String s, int argb);

        int width(String s);
    }

    /**
     * What the screen shows. Labels come translated from the loader.
     *
     * @param labels {title, "Block", "Range", "Mode", "Options", block name, mode name, "max N"}
     * @param summary the green line at the bottom
     */
    public record View(String[] labels, String size, ExchangerMode mode, boolean[] options, int fuzzyPct, double energy, String summary) {
    }

    private ExchangerPanel() {
    }

    // Click targets, relative to the panel corner: {x, y, w, h, action}.
    private static final int[][] TARGETS = {
            {60, 50, 14, 16, ExchangerSettings.RADIUS_DOWN},
            {130, 50, 14, 16, ExchangerSettings.RADIUS_UP},
            {60, 71, 14, 16, ExchangerSettings.MODE_PREV},
            {148, 71, 14, 16, ExchangerSettings.MODE_NEXT},
            {60, 93, 19, 19, ExchangerSettings.OPTION_BASE},
            {81, 93, 19, 19, ExchangerSettings.OPTION_BASE + 1},
            {102, 93, 19, 19, ExchangerSettings.OPTION_BASE + 2},
            {123, 93, 19, 19, ExchangerSettings.OPTION_BASE + 3},
            {146, 95, 26, 14, FUZZY_BOX},
    };

    /** The action under the mouse (panel-relative coordinates), or {@link Integer#MIN_VALUE} for none. */
    public static int actionAt(int mx, int my) {
        for (int[] t : TARGETS) {
            if (mx >= t[0] && mx < t[0] + t[2] && my >= t[1] && my < t[1] + t[3]) {
                return t[4];
            }
        }
        return Integer.MIN_VALUE;
    }

    /** Translation key of the hover hint for the target under the mouse, or null. */
    public static String hintAt(int mx, int my) {
        int a = actionAt(mx, my);
        if (a == Integer.MIN_VALUE) {
            return null;
        }
        if (a == FUZZY_BOX) {
            return "fieldframe.exchanger.hint.fuzzy_box";
        }
        if (a >= ExchangerSettings.OPTION_BASE) {
            return "fieldframe.exchanger.hint." + ExchangerSettings.OPTIONS[a - ExchangerSettings.OPTION_BASE];
        }
        return null;
    }

    /** The settings action for a click or scroll on the fuzzy box. */
    public static int fuzzyAction(int current, boolean up) {
        int step = ExchangerTuning.fuzzyStep();
        return ExchangerSettings.FUZZY_SET_BASE + Math.max(1, Math.min(99, current + (up ? step : -step)));
    }

    public static void draw(Canvas g, int x, int y, View v, int mx, int my) {
        panel(g, x, y, W, H);
        String[] l = v.labels();
        g.text(x + 25, y + 9, l[0], TITLE);
        g.fill(x + 4, y + 23, x + W - 4, y + 24, PANEL_LO);
        energy(g, x + 8, y + 29, 8, 94, v.energy());

        g.text(x + 24, y + 30, l[1], SUB);
        slot(g, x + 60, y + 26, 18, 18, INPUT);
        g.text(x + 82, y + 31, clip(g, l[5], W - 86), TITLE);

        int hover = actionAt(mx - x, my - y);
        g.text(x + 24, y + 54, l[2], SUB);
        button(g, x + 60, y + 50, 14, 16, false, hover == ExchangerSettings.RADIUS_DOWN);
        arrow(g, x + 65, y + 54, true, TITLE);
        slot(g, x + 76, y + 50, 52, 16, 0);
        g.text(x + 102 - g.width(v.size()) / 2, y + 54, v.size(), HEAD);
        button(g, x + 130, y + 50, 14, 16, false, hover == ExchangerSettings.RADIUS_UP);
        arrow(g, x + 135, y + 54, false, TITLE);
        g.text(x + 148, y + 54, l[7], SUB);

        g.text(x + 24, y + 75, l[3], SUB);
        button(g, x + 60, y + 71, 14, 16, false, hover == ExchangerSettings.MODE_PREV);
        arrow(g, x + 65, y + 75, true, TITLE);
        slot(g, x + 76, y + 71, 70, 16, 0);
        modeIcon(g, x + 79, y + 73, v.mode(), HEAD);
        g.text(x + 93, y + 75, clip(g, l[6], 52), HEAD);
        button(g, x + 148, y + 71, 14, 16, false, hover == ExchangerSettings.MODE_NEXT);
        arrow(g, x + 153, y + 75, false, TITLE);

        g.text(x + 24, y + 98, l[4], SUB);
        for (int i = 0; i < ExchangerSettings.OPTIONS.length; i++) {
            boolean on = v.options()[i];
            int bx = x + 60 + i * 21;
            button(g, bx, y + 93, 19, 19, on, hover == ExchangerSettings.OPTION_BASE + i);
            optionIcon(g, bx + 4, y + 97, i, on ? TITLE : SUB);
            lamp(g, bx + 14, y + 94, on);
        }
        slot(g, x + 146, y + 95, 26, 14, 0);
        if (hover == FUZZY_BOX) {
            g.fill(x + 147, y + 96, x + 171, y + 108, HOVER);
        }
        String pct = v.fuzzyPct() + "%";
        g.text(x + 159 - g.width(pct) / 2, y + 98, pct, v.options()[1] ? TITLE : SUB);
        g.text(x + 24, y + 117, clip(g, v.summary(), W - 30), OK);
    }

    private static String clip(Canvas g, String s, int w) {
        if (g.width(s) <= w) {
            return s;
        }
        while (!s.isEmpty() && g.width(s + "...") > w) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "...";
    }

    static void panel(Canvas g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL_BG);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, PANEL_HI);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, PANEL_HI);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, PANEL_LO);
        g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, PANEL_LO);
    }

    static void slot(Canvas g, int x, int y, int w, int h, int ring) {
        g.fill(x, y, x + w, y + h, SLOT_LIGHT);
        g.fill(x, y, x + w - 1, y + h - 1, SLOT_DARK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, SLOT_FILL);
        if (ring != 0) {
            g.fill(x - 1, y - 1, x + w + 1, y, ring);
            g.fill(x - 1, y + h, x + w + 1, y + h + 1, ring);
            g.fill(x - 1, y, x, y + h, ring);
            g.fill(x + w, y, x + w + 1, y + h, ring);
        }
    }

    static void button(Canvas g, int x, int y, int w, int h, boolean on, boolean hover) {
        int bg = on ? PANEL_HI : OFF_BG, hi = on ? ON_HI : OFF_HI, lo = on ? PANEL_LO : OFF_LO;
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, hi);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, lo);
        g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, lo);
        if (hover) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, HOVER);
        }
    }

    static void arrow(Canvas g, int x, int y, boolean left, int c) {
        for (int i = 0; i < 4; i++) {
            if (left) {
                g.fill(x + i, y + 3 - i, x + i + 1, y + 4 + i, c);
            } else {
                g.fill(x + 3 - i, y + 3 - i, x + 4 - i, y + 4 + i, c);
            }
        }
    }

    static void energy(Canvas g, int x, int y, int w, int h, double frac) {
        slot(g, x - 1, y - 1, w + 2, h + 2, 0);
        int fh = (int) ((h - 2) * Math.max(0, Math.min(1, frac)));
        for (int i = 0; i < fh; i++) {
            g.fill(x + 1, y + h - 1 - i, x + w - 1, y + h - i, i % 3 != 0 ? TEAL_DARK : TEAL);
        }
    }

    static void lamp(Canvas g, int x, int y, boolean on) {
        g.fill(x, y, x + 4, y + 4, EDGE);
        g.fill(x + 1, y + 1, x + 3, y + 3, on ? OK : LAMP_OFF);
    }

    /** 10x10 icons: directional, fuzzy, drop, void (same order as {@link ExchangerSettings#OPTIONS}). */
    static void optionIcon(Canvas g, int x, int y, int i, int c) {
        switch (i) {
            case 0 -> {
                arrow(g, x + 3, y + 1, false, c);
                g.fill(x, y + 4, x + 5, y + 5, c);
            }
            case 1 -> {
                int[][] dots = {{0, 0}, {4, 1}, {8, 0}, {2, 4}, {7, 5}, {0, 8}, {5, 8}, {8, 8}};
                for (int[] d : dots) {
                    g.fill(x + d[0], y + d[1], x + d[0] + 2, y + d[1] + 2, c);
                }
            }
            case 2 -> {
                g.fill(x + 4, y, x + 6, y + 5, c);
                for (int k = 0; k < 4; k++) {
                    g.fill(x + 1 + k, y + 4 + k, x + 9 - k, y + 5 + k, c);
                }
                g.fill(x, y + 9, x + 10, y + 10, c);
            }
            default -> {
                g.fill(x + 2, y, x + 8, y + 1, c);
                g.fill(x + 2, y + 9, x + 8, y + 10, c);
                g.fill(x, y + 2, x + 1, y + 8, c);
                g.fill(x + 9, y + 2, x + 10, y + 8, c);
                g.fill(x + 1, y + 1, x + 2, y + 2, c);
                g.fill(x + 8, y + 1, x + 9, y + 2, c);
                g.fill(x + 1, y + 8, x + 2, y + 9, c);
                g.fill(x + 8, y + 8, x + 9, y + 9, c);
                g.fill(x + 4, y + 4, x + 6, y + 6, 0xFF8E5BD6);
            }
        }
    }

    /** 4x4-cell picture of the mode's shape. */
    static void modeIcon(Canvas g, int x, int y, ExchangerMode m, int c) {
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                boolean lit = switch (m) {
                    case PLANE -> true;
                    case ROW -> j == 1 || j == 2;
                    case COLUMN -> i == 1 || i == 2;
                    case LINKED -> (i == 0 && j == 1) || (i == 1 && j <= 2) || (i == 2 && j >= 1) || (i == 3 && j == 2);
                };
                g.fill(x + i * 3, y + j * 3, x + i * 3 + 2, y + j * 3 + 2, lit ? c : OFF_BG);
            }
        }
    }
}
