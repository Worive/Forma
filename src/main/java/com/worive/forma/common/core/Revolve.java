package com.worive.forma.common.core;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Rotated copies and revolves of a set of cells around an axis through the middle of a pivot block. Angles
 * follow the editor’s Turn X, Y and Z controls. Each copy places source cells at the nearest rotated grid positions.
 * Cells of the source itself are never destinations.
 */
public final class Revolve {

    public static final int MAX_RISE = 64;
    public static final int MAX_CELLS = 1 << 17;
    public static final String TOO_LARGE = "Stack axis edit is too large";

    public enum Axis {

        X(1),
        Y(-1),
        Z(1);

        private final BlockTransform[] turns = new BlockTransform[4];

        Axis(int sign) {
            turns[0] = BlockTransform.NONE;
            for (int i = 1; i < turns.length; i++) turns[i] = turns[i - 1].rotated(ordinal(), sign);
        }

        public BlockTransform transform(int count) {
            return turns[Math.floorMod(count, turns.length)];
        }

        // Swap the chosen axis with Y. This reverses the turn for X and Z and is its own inverse.
        private BlockPos swapY(BlockPos p) {
            return switch (this) {
                case X -> new BlockPos(p.y, p.x, p.z);
                case Y -> p;
                case Z -> new BlockPos(p.x, p.z, p.y);
            };
        }

        public Map<BlockPos, Landing> landings(Set<BlockPos> source, BlockPos pivot, boolean sweep, int copies,
            int rise, int degrees) {
            Set<BlockPos> cells = source;
            if (this != Y) {
                cells = new HashSet<>();
                for (BlockPos pos : source) cells.add(swapY(pos));
            }
            Map<BlockPos, Landing> rotated = sweep ? Revolve.sweep(cells, swapY(pivot), degrees)
                : Revolve.copies(cells, swapY(pivot), copies, rise);
            if (this == Y) return rotated;
            Map<BlockPos, Landing> result = new HashMap<>();
            rotated.forEach((to, landing) -> result.put(swapY(to), new Landing(swapY(landing.from), landing.turns)));
            return result;
        }
    }

    /** The source cell a destination copies, and the quarter turns clockwise its block's facing takes. */
    public record Landing(BlockPos from, int turns) {}

    private Revolve() {}

    /** Returns the spacing in degrees, including the original as the first position on the circle. */
    public static double spacing(int copies) {
        return 360.0 / (copies + 1);
    }

    /** Whether any copy lies off the quarter turns, where metadata stays as it was. */
    public static boolean snaps(int copies) {
        return 4 % (copies + 1) != 0;
    }

    /** A turn of {@code turns} quarter turns clockwise seen from above, for turning block metadata. */
    public static BlockTransform transform(int turns) {
        return Axis.Y.transform(turns);
    }

    /**
     * Copy n is turned by n / ({@code copies} + 1) of a revolution and raised n × {@code rise} blocks.
     * Where copies overlap, the later one wins. Within a copy the closest rotated center wins, with a
     * coordinate tie-break so clients and servers can iterate the source in different orders.
     */
    public static Map<BlockPos, Landing> copies(Set<BlockPos> source, BlockPos pivot, int copies, int rise) {
        if (copies < 1 || rise < -MAX_RISE || rise > MAX_RISE) {
            throw new IllegalArgumentException("Invalid rotated copies");
        }
        if ((long) copies * source.size() > MAX_CELLS) throw new IllegalArgumentException(TOO_LARGE);
        Map<BlockPos, Landing> landed = new HashMap<>();
        if (source.isEmpty()) return landed;
        for (int copy = 1; copy <= copies; copy++) {
            int perTurn = copies + 1;
            int turns = copy * 4 % perTurn == 0 ? copy * 4 / perTurn : -1;
            double angle = 2 * Math.PI * copy / perTurn;
            double cos = turns >= 0 ? COS[turns] : StrictMath.cos(angle);
            double sin = turns >= 0 ? SIN[turns] : StrictMath.sin(angle);
            int lift = copy * rise;
            Map<BlockPos, Candidate> candidates = new HashMap<>();
            for (BlockPos from : source) {
                double u = (double) from.x - pivot.x;
                double w = (double) from.z - pivot.z;
                double x = u * cos - w * sin;
                double z = u * sin + w * cos;
                long dx = Math.round(x);
                long dz = Math.round(z);
                BlockPos to = new BlockPos(
                    Math.toIntExact(pivot.x + dx),
                    Math.addExact(from.y, lift),
                    Math.toIntExact(pivot.z + dz));
                if (source.contains(to)) continue;
                double error = (x - dx) * (x - dx) + (z - dz) * (z - dz);
                Candidate existing = candidates.get(to);
                if (existing == null || error < existing.error
                    || error == existing.error && POSITION_ORDER.compare(from, existing.from) < 0) {
                    candidates.put(to, new Candidate(from, error));
                }
            }
            int facing = Math.max(turns, 0);
            candidates.forEach((to, candidate) -> landed.put(to, new Landing(candidate.from, facing)));
        }
        return landed;
    }

    private record Candidate(BlockPos from, double error) {}

    private static final Comparator<BlockPos> POSITION_ORDER = Comparator.comparingInt((BlockPos pos) -> pos.x)
        .thenComparingInt(pos -> pos.z);

    /**
     * Sweeps the source's cross-section, its cells by height and rounded distance from the axis, clockwise through
     * {@code degrees} from the middle of the source. Facing turns by the nearest quarter turn, so stairs on a dome
     * keep facing outward. Where source cells share a distance and height, the one nearest the start angle shapes it.
     */
    public static Map<BlockPos, Landing> sweep(Set<BlockPos> source, BlockPos pivot, int degrees) {
        if (degrees < 1 || degrees > 360) throw new IllegalArgumentException("Invalid revolve angle");
        Map<BlockPos, Landing> landed = new HashMap<>();
        if (source.isEmpty()) return landed;
        Cuboid span = span(source);
        double start = Math.atan2(
            ((double) span.min.z + span.max.z) / 2.0 - pivot.z,
            ((double) span.min.x + span.max.x) / 2.0 - pivot.x);
        Comparator<BlockPos> nearestStart = Comparator
            .<BlockPos>comparingDouble(pos -> Math.abs(wrap(angle(pos, pivot) - start)))
            .thenComparing(POSITION_ORDER);
        Map<Long, BlockPos> profile = new HashMap<>();
        int reach = 0;
        for (BlockPos pos : source) {
            long radius = Math.round(Math.hypot((double) pos.x - pivot.x, (double) pos.z - pivot.z));
            if (radius > MAX_CELLS) throw new IllegalArgumentException(TOO_LARGE);
            reach = Math.max(reach, (int) radius);
            profile.merge(key(pos.y, (int) radius), pos, (a, b) -> nearestStart.compare(a, b) <= 0 ? a : b);
        }
        long side = 2L * reach + 3;
        if (side * side > MAX_CELLS / ((long) span.max.y - span.min.y + 1))
            throw new IllegalArgumentException(TOO_LARGE);
        double arc = Math.toRadians(degrees);
        for (int u = -reach - 1; u <= reach + 1; u++) {
            for (int w = -reach - 1; w <= reach + 1; w++) {
                double distance = Math.sqrt((double) u * u + (double) w * w);
                double angle = positive(Math.atan2(w, u) - start);
                // Half a block of arc past either end, so the ends of the sweep are not ragged.
                double slack = 0.5 / Math.max(distance, 0.5);
                if (degrees < 360 && angle > arc + slack && angle < 2 * Math.PI - slack) continue;
                int radius = (int) Math.round(distance);
                for (int y = span.min.y; y <= span.max.y; y++) {
                    BlockPos from = profile.get(key(y, radius));
                    BlockPos to = new BlockPos(pivot.x + u, y, pivot.z + w);
                    if (from != null && !source.contains(to)) {
                        int turns = (int) Math.round(wrap(angle + start - angle(from, pivot)) / (Math.PI / 2));
                        landed.put(to, new Landing(from, Math.floorMod(turns, 4)));
                    }
                }
            }
        }
        return landed;
    }

    private static final double[] COS = { 1, 0, -1, 0 };
    private static final double[] SIN = { 0, 1, 0, -1 };

    private static long key(int y, int radius) {
        return (long) y << 32 | radius;
    }

    private static double angle(BlockPos pos, BlockPos pivot) {
        return Math.atan2((double) pos.z - pivot.z, (double) pos.x - pivot.x);
    }

    /** An angle in −π..π. */
    private static double wrap(double angle) {
        return Math.atan2(Math.sin(angle), Math.cos(angle));
    }

    /** An angle in 0..2π. */
    private static double positive(double angle) {
        double wrapped = angle % (2 * Math.PI);
        return wrapped < 0 ? wrapped + 2 * Math.PI : wrapped;
    }

    private static Cuboid span(Set<BlockPos> cells) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : cells) {
            minX = Math.min(minX, pos.x);
            minY = Math.min(minY, pos.y);
            minZ = Math.min(minZ, pos.z);
            maxX = Math.max(maxX, pos.x);
            maxY = Math.max(maxY, pos.y);
            maxZ = Math.max(maxZ, pos.z);
        }
        return new Cuboid(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
    }
}
