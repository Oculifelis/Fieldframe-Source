package dev.fieldframe.api.module;

import dev.fieldframe.api.face.WorldDir;

/**
 * A grid of square buttons on a module's 16 by 16 texel faceplate. Buttons are numbered row by row from the top left,
 * as seen facing the face. Only the four side faces are supported, since those are always upright.
 */
public record ButtonGrid(int columns, int rows, int x0, int y0, int pitch, int size) {
    public ButtonGrid {
        if (columns < 1 || rows < 1 || size < 1 || pitch < size || x0 < 0 || y0 < 0
                || x0 + (columns - 1) * pitch + size > 16 || y0 + (rows - 1) * pitch + size > 16) {
            throw new IllegalArgumentException("button grid does not fit a 16x16 face");
        }
    }

    public int count() {
        return columns * rows;
    }

    /** Texel {u, v} (0..15, u to the right and v down as seen facing the face) of a block-local hit, or null off the sides. */
    public static int[] texel(WorldDir side, double x, double y, double z) {
        double u;
        switch (side) {
            case NORTH -> u = 1 - x;
            case SOUTH -> u = x;
            case EAST -> u = 1 - z;
            case WEST -> u = z;
            default -> {
                return null;
            }
        }
        double v = 1 - y;
        return new int[]{clamp((int) Math.floor(u * 16)), clamp((int) Math.floor(v * 16))};
    }

    private static int clamp(int t) {
        return Math.max(0, Math.min(15, t));
    }

    /** The button holding texel (u, v), or -1 for a gap or margin. */
    public int button(int u, int v) {
        int cu = u - x0;
        int cv = v - y0;
        if (cu < 0 || cv < 0) {
            return -1;
        }
        int c = cu / pitch;
        int r = cv / pitch;
        if (c >= columns || r >= rows || cu % pitch >= size || cv % pitch >= size) {
            return -1;
        }
        return r * columns + c;
    }

    /** The button under a block-local hit on side face {@code side}, or -1. */
    public int hit(WorldDir side, double x, double y, double z) {
        int[] t = texel(side, x, y, z);
        return t == null ? -1 : button(t[0], t[1]);
    }

    /** Texels {x0, y0, x1, y1} of button {@code b}'s whole cap. */
    public float[] cap(int b) {
        int c = b % columns;
        int r = b / columns;
        float x = x0 + c * pitch;
        float y = y0 + r * pitch;
        return new float[]{x, y, x + size, y + size};
    }

    /**
     * Texels {x0, y0, x1, y1} of button {@code b}'s lamp: on a cap 4 texels or wider, a 2 by 1 strip in the middle of
     * its top row (clear of any mark drawn on the cap); on a smaller cap, its upper-left 2 by 2 (or the whole cap).
     */
    public float[] lamp(int b) {
        float[] c = cap(b);
        if (size >= 4) {
            float mid = c[0] + size / 2f;
            return new float[]{mid - 1, c[1], mid + 1, c[1] + 1};
        }
        float s = Math.min(2, size);
        return new float[]{c[0], c[1], c[0] + s, c[1] + s};
    }

    /** Lamp value: dark. Lamp values 1, 2 and 3 are green, amber and red. */
    public static final int DARK = 0;
    private static final int TINTED = 4;

    /**
     * A lamp value that also colours the button: its cap is tinted {@code rgb} (0xRRGGBB, through the module's
     * {@code button_tint_texture}), and its lamp, when {@code lit}, shines in {@code rgb} too.
     */
    public static int colored(int rgb, boolean lit) {
        return (lit ? 1 : DARK) | TINTED | (rgb & 0xFFFFFF) << 3;
    }

    /** The plain lamp state of a lamp value: 0 dark, 1 green (or the colour), 2 amber, 3 red. */
    public static int lampState(int value) {
        return value & 3;
    }

    /** True when a lamp value carries a colour (see {@link #colored}). */
    public static boolean isColored(int value) {
        return (value & TINTED) != 0;
    }

    /** The 0xRRGGBB colour of a coloured lamp value. */
    public static int color(int value) {
        return value >>> 3 & 0xFFFFFF;
    }
}
