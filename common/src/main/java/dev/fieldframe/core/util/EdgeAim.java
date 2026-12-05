package dev.fieldframe.core.util;

import dev.fieldframe.api.face.WorldDir;

/**
 * Reaching a covered face. A chassis face pressed against another block can't be clicked, so a click near the edge
 * of a visible face that borders it counts as a click on the covered face. Pure geometry: the adapters decide which
 * sides are covered and pass the hit point in block-local coordinates (0..1 on each axis).
 */
public final class EdgeAim {
    /** Width of the band along each edge, in blocks (3 pixels). */
    public static final double BAND = 3.0 / 16.0;

    private EdgeAim() {
    }

    /** Which sides of the block are covered by a neighbouring block. */
    @FunctionalInterface
    public interface Covered {
        boolean covered(WorldDir side);
    }

    /**
     * The side a click on {@code hitSide} at block-local point (x, y, z) acts on: the nearest covered side whose edge
     * band holds the point, or {@code hitSide} itself when no covered edge is that close.
     */
    public static WorldDir aimed(WorldDir hitSide, double x, double y, double z, Covered covered) {
        WorldDir best = hitSide;
        double bestDist = BAND;
        for (WorldDir d : WorldDir.values()) {
            if (d == hitSide || d == hitSide.opposite() || !covered.covered(d)) {
                continue;
            }
            double dist = distanceToSide(d, x, y, z);
            if (dist < bestDist) {
                bestDist = dist;
                best = d;
            }
        }
        return best;
    }

    static double distanceToSide(WorldDir d, double x, double y, double z) {
        return switch (d) {
            case DOWN -> y;
            case UP -> 1 - y;
            case NORTH -> z;
            case SOUTH -> 1 - z;
            case WEST -> x;
            case EAST -> 1 - x;
        };
    }
}
