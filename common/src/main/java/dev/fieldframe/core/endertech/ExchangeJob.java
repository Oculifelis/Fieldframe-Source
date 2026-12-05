package dev.fieldframe.core.endertech;

import dev.fieldframe.api.face.WorldDir;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One queued Exchanger use: rings of growing radius around the clicked block, one ring every
 * {@link ExchangerTuning#ticksPerRing()} ticks, in the plane of the clicked face, shaped by an {@link ExchangerMode}.
 * Transient (like the original): a job ends when its owner logs out, stops holding the Exchanger, or a swap reports
 * STOP.
 */
public final class ExchangeJob {
    public enum Swap {
        /** Swapped; keep going. */
        DONE,
        /** This position qualifies but was left alone (Fuzzy); keep going. Counts as reached for LINKED. */
        PASS,
        /** This position does not qualify; keep going. */
        SKIP,
        /** Out of energy, replacement blocks or inventory space: end the job. */
        STOP
    }

    @FunctionalInterface
    public interface Swapper {
        /** Attempts one swap at origin + offset on ring {@code ring} (1-based). */
        Swap swap(int dx, int dy, int dz, int ring);
    }

    private final int radius;
    private final ExchangerMode mode;
    private final int ticksPerRing;
    /** Row (u) and column (v) axes of the clicked face's plane. */
    private final int[] u, v;
    private final Set<Long> reached = new HashSet<>();
    private int ring = 1;
    private int countdown = 0;
    private boolean finished;
    private int swapped;

    public ExchangeJob(WorldDir normal, int radius) {
        this(normal, radius, ExchangerMode.PLANE, ExchangerTuning.ticksPerRing(), WorldDir.NORTH);
    }

    /**
     * @param facing the player's horizontal facing; on floors and ceilings it picks which way COLUMN runs
     */
    public ExchangeJob(WorldDir normal, int radius, ExchangerMode mode, int ticksPerRing, WorldDir facing) {
        this.radius = Math.max(1, Math.min(ExchangerTuning.HARD_CAP, radius));
        this.mode = mode == null ? ExchangerMode.PLANE : mode;
        this.ticksPerRing = Math.max(1, ticksPerRing);
        int[][] axes = axes(normal, facing);
        this.u = axes[0];
        this.v = axes[1];
    }

    /** {row axis, column axis} of the plane perpendicular to {@code normal}. */
    static int[][] axes(WorldDir normal, WorldDir facing) {
        int[] x = {1, 0, 0}, y = {0, 1, 0}, z = {0, 0, 1};
        return switch (normal) {
            case NORTH, SOUTH -> new int[][] {x, y};
            case EAST, WEST -> new int[][] {z, y};
            case UP, DOWN -> facing == WorldDir.EAST || facing == WorldDir.WEST ? new int[][] {z, x} : new int[][] {x, z};
        };
    }

    private int[] at(int a, int b) {
        return new int[] {a * u[0] + b * v[0], a * u[1] + b * v[1], a * u[2] + b * v[2]};
    }

    private static long key(int a, int b) {
        return ((long) a << 32) ^ (b & 0xFFFFFFFFL);
    }

    /** In-plane {a, b} coordinates of this job's ring {@code r}. */
    private List<int[]> ringCoords(int r) {
        int d = r - 1;
        List<int[]> out = new ArrayList<>();
        switch (mode) {
            case ROW, COLUMN -> {
                boolean row = mode == ExchangerMode.ROW;
                out.add(row ? new int[] {-d, 0} : new int[] {0, -d});
                if (d > 0) {
                    out.add(row ? new int[] {d, 0} : new int[] {0, d});
                }
            }
            default -> {
                for (int a = -d; a <= d; a++) {
                    for (int b = -d; b <= d; b++) {
                        if (Math.max(Math.abs(a), Math.abs(b)) == d) {
                            out.add(new int[] {a, b});
                        }
                    }
                }
            }
        }
        return out;
    }

    private boolean linked(int[] c) {
        return reached.contains(key(c[0] + 1, c[1])) || reached.contains(key(c[0] - 1, c[1]))
                || reached.contains(key(c[0], c[1] + 1)) || reached.contains(key(c[0], c[1] - 1));
    }

    /** Runs one swap; returns false when the job must stop. */
    private boolean attempt(Swapper swapper, int[] c) {
        int[] o = at(c[0], c[1]);
        Swap s = swapper.swap(o[0], o[1], o[2], ring);
        if (s == Swap.STOP) {
            finished = true;
            return false;
        }
        if (s == Swap.DONE) {
            swapped++;
        }
        if (s == Swap.DONE || s == Swap.PASS) {
            reached.add(key(c[0], c[1]));
        }
        return true;
    }

    /** Advances one tick; performs at most one ring of swaps. */
    public void tick(Swapper swapper) {
        if (finished) {
            return;
        }
        if (countdown > 0) {
            countdown--;
            return;
        }
        List<int[]> coords = ringCoords(ring);
        if (mode == ExchangerMode.LINKED && ring > 1) {
            // Repeat over the ring until no position joins, so corners can link through their ring neighbours.
            boolean progress = true;
            while (progress && !coords.isEmpty()) {
                progress = false;
                for (int i = 0; i < coords.size(); i++) {
                    int[] c = coords.get(i);
                    if (linked(c)) {
                        coords.remove(i--);
                        progress = true;
                        if (!attempt(swapper, c)) {
                            return;
                        }
                    }
                }
            }
        } else {
            for (int[] c : coords) {
                if (!attempt(swapper, c)) {
                    return;
                }
            }
        }
        ring++;
        if (ring > radius || (mode == ExchangerMode.LINKED && reached.isEmpty())) {
            finished = true;
        } else {
            countdown = ticksPerRing - 1;
        }
    }

    /**
     * Every offset this job would try, in order, given which positions qualify (no swaps; for the held-tool outline).
     * {@code qualifies} sees offsets {dx, dy, dz}.
     */
    public static List<int[]> preview(WorldDir normal, int radius, ExchangerMode mode, WorldDir facing, java.util.function.Predicate<int[]> qualifies) {
        ExchangeJob job = new ExchangeJob(normal, radius, mode, 1, facing);
        List<int[]> out = new ArrayList<>();
        int guard = 0;
        while (!job.finished && guard++ < 4 * ExchangerTuning.HARD_CAP) {
            job.tick((dx, dy, dz, r) -> {
                int[] o = {dx, dy, dz};
                if (qualifies.test(o)) {
                    out.add(o);
                    return Swap.DONE;
                }
                return Swap.SKIP;
            });
        }
        return out;
    }

    public boolean finished() {
        return finished;
    }

    public void cancel() {
        finished = true;
    }

    public int swapped() {
        return swapped;
    }

    public int currentRing() {
        return ring;
    }

    public ExchangerMode mode() {
        return mode;
    }
}
