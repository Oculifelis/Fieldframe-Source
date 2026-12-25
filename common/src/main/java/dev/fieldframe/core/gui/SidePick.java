package dev.fieldframe.core.gui;

/**
 * Which side a machine screen shows. Picking a side changes the screen at once, while snapshots sent before the server
 * heard about it still name an older side; those must not flip the screen back. The last pick holds for
 * {@link #TIMEOUT_MS}, long enough for the answers to every quick pick to arrive; after that the server decides again
 * (it refused or never got the pick).
 */
public final class SidePick {
    public static final long TIMEOUT_MS = 2000;

    private int wanted = -1;
    private long until;

    /** The player picked {@code side} at {@code now} (ms). */
    public void picked(int side, long now) {
        wanted = side;
        until = now + TIMEOUT_MS;
    }

    /** The side to show when a snapshot for {@code incoming} arrives. */
    public int settle(int incoming, long now) {
        if (wanted >= 0 && now < until) {
            return wanted;
        }
        wanted = -1;
        return incoming;
    }
}
