package dev.fieldframe.core.endertech;

/** Exchanger swap shapes. PLANE is the original EnderTech square on the clicked face. */
public enum ExchangerMode {
    /** Every matching exposed block in the square on the clicked face. */
    PLANE("plane"),
    /** Matching blocks in the square joined to the clicked block through other matching blocks. */
    LINKED("linked"),
    /** A horizontal line through the clicked block. */
    ROW("row"),
    /** A vertical line through the clicked block (on floors and ceilings, along the direction the player faces). */
    COLUMN("column");

    public static final int ALL = (1 << 4) - 1;

    public final String key;

    ExchangerMode(String key) {
        this.key = key;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public static ExchangerMode byKey(String key) {
        for (ExchangerMode m : values()) {
            if (m.key.equals(key)) {
                return m;
            }
        }
        return null;
    }

    public static ExchangerMode byIndex(int i) {
        ExchangerMode[] v = values();
        return i >= 0 && i < v.length ? v[i] : PLANE;
    }

    /** The next (dir 1) or previous (dir -1) mode allowed by {@code mask}, wrapping; this mode if no other is allowed. */
    public ExchangerMode step(int mask, int dir) {
        ExchangerMode[] v = values();
        for (int i = 1; i <= v.length; i++) {
            ExchangerMode m = v[Math.floorMod(ordinal() + dir * i, v.length)];
            if ((mask & m.bit()) != 0) {
                return m;
            }
        }
        return this;
    }
}
