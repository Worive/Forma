package com.worive.forma.common.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.worive.forma.common.core.BlockPath.Cell;
import com.worive.forma.common.core.BlockPath.Point;
import com.worive.forma.common.core.BlockPath.Step;

/** Join two independent curves at equal fractions of their arc lengths. */
public record PathSurface(int split, int thickness) {

    public static final int MAX_THICKNESS = 12;
    private static final int MAX_SAMPLES = 1_000_000;

    public PathSurface {
        if (split < 2 || split > BlockPath.MAX_POINTS - 2 || thickness < 1 || thickness > MAX_THICKNESS)
            throw new IllegalArgumentException("Invalid surface profiles");
    }

    private static double distance(Point a, Point b) {
        double x = a.x() - b.x(), y = a.y() - b.y(), z = a.z() - b.z();
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static Point mix(Point a, Point b, double t) {
        double start = a.endPin() == b.endPin() ? a.fraction() : 0;
        return new Point(
            a.x() + t * (b.x() - a.x()),
            a.y() + t * (b.y() - a.y()),
            a.z() + t * (b.z() - a.z()),
            b.endPin(),
            start + t * (b.fraction() - start));
    }

    private static final class Profile {

        final List<Point> line;
        final double[] length;
        final double total;
        int next = 1;

        Profile(List<Point> line) {
            this.line = line;
            length = new double[line.size()];
            for (int i = 1; i < line.size(); i++) length[i] = length[i - 1] + distance(line.get(i - 1), line.get(i));
            total = length[length.length - 1];
        }

        Point at(double fraction) {
            double target = fraction * total;
            while (next < length.length - 1 && length[next] <= target) next++;
            double span = length[next] - length[next - 1];
            return mix(line.get(next - 1), line.get(next), span == 0 ? 1 : (target - length[next - 1]) / span);
        }
    }

    /** First repaired contact in the uncut sheet, or -1 when no bridge was needed. */
    public record Mesh(Map<BlockPos, Cell> cells, int gapPin) {}

    /** Null rejects the entire edit on overflow, even if clipping would discard most of the work. */
    Mesh mesh(List<Point> line, Selection selection, int height) {
        int boundary = 0;
        while (boundary < line.size() && line.get(boundary)
            .endPin() < split) boundary++;
        Profile a = new Profile(line.subList(0, boundary));
        Profile b = new Profile(line.subList(boundary, line.size()));
        if (a.total == 0 || b.total == 0) return new Mesh(Map.of(), -1);
        // Bound both sampling directions to half a block. Check the full cost before allocating voxels.
        int rows = (int) Math.ceil(2 * Math.max(a.total, b.total));
        if (rows <= 0 || rows > MAX_SAMPLES / (2 * thickness)) return null;
        Point[] leftRail = new Point[rows + 1], rightRail = new Point[rows + 1];
        int[] widths = new int[rows + 1];
        long budget = MAX_SAMPLES;
        for (int row = 0; row <= rows; row++) {
            double fraction = (double) row / rows;
            leftRail[row] = a.at(fraction);
            rightRail[row] = b.at(fraction);
            widths[row] = Math.max(1, (int) Math.ceil(2 * distance(leftRail[row], rightRail[row])));
            budget -= (widths[row] + 1L) * thickness;
            if (budget < 0) return null;
        }

        BlockPos[][] centers = new BlockPos[rows + 1][];
        Cell sample = null;
        int lastPin = -1;
        Map<BlockPos, Cell> cells = new LinkedHashMap<>();
        for (int row = 0; row <= rows; row++) {
            Point left = leftRail[row], right = rightRail[row];
            int neighbor = row == rows ? row - 1 : row + 1;
            int steps = widths[row];
            centers[row] = new BlockPos[steps + 1];
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                Point p = mix(left, right, t);
                Point q = mix(leftRail[neighbor], rightRail[neighbor], t);
                // Extrude along the dominant local normal so walls and floors both retain their footprint.
                double x = right.x() - left.x(), y = right.y() - left.y(), z = right.z() - left.z();
                double dx = q.x() - p.x(), dy = q.y() - p.y(), dz = q.z() - p.z();
                double nx = Math.abs(y * dz - z * dy);
                double ny = Math.abs(z * dx - x * dz);
                double nz = Math.abs(x * dy - y * dx);
                int axis = ny >= nx && ny >= nz ? 1 : nx >= nz ? 0 : 2;
                int pin = (int) Math.round((t < 0.5 ? left : right).pin());
                for (int j = 0; j < thickness; j++) {
                    int offset = j - (thickness - 1) / 2;
                    BlockPos pos = new BlockPos(
                        BlockPath.round(p.x() + (axis == 0 ? offset : 0)),
                        BlockPath.round(p.y() + (axis == 1 ? offset : 0)),
                        BlockPath.round(p.z() + (axis == 2 ? offset : 0)));
                    if (offset == 0) centers[row][i] = pos;
                    if (sample == null || pin != lastPin) {
                        sample = new Cell(pin, Step.BLOCK, -1);
                        lastPin = pin;
                    }
                    cells.putIfAbsent(pos, sample);
                }
            }
        }
        // Check the finished sheet so a neighboring row or thickness layer can supply an existing face.
        // Match by fraction across rows of different widths. Half-block spacing plus the nearest sample's
        // quarter-block error keeps each coordinate within one voxel, even on a sharply tapering sheet.
        int gapPin = -1;
        for (int row = 0; row <= rows; row++) {
            for (int i = 0; i <= widths[row]; i++) {
                BlockPos pos = centers[row][i];
                int before = cells.size();
                if (i > 0) bridge(cells, centers[row][i - 1], pos);
                if (row > 0) {
                    int nearest = (int) Math.round((double) i * widths[row - 1] / widths[row]);
                    bridge(cells, centers[row - 1][nearest], pos);
                }
                if (cells.size() > MAX_SAMPLES) return null;
                if (gapPin < 0 && cells.size() > before) gapPin = cells.get(pos)
                    .pin();
            }
        }
        // Clipping must never create a new bridge through a deliberately excluded cell.
        if (selection != null) cells.keySet()
            .removeIf(pos -> pos.y < 0 || pos.y >= height || !selection.allows(pos.x, pos.y, pos.z));
        return new Mesh(cells, gapPin);
    }

    private static void bridge(Map<BlockPos, Cell> cells, BlockPos from, BlockPos to) {
        int axes = (from.x == to.x ? 0 : 1) + (from.y == to.y ? 0 : 1) + (from.z == to.z ? 0 : 1);
        if (axes < 2) return;
        // For a corner contact, try each first step before adding anything. Prefer an occupied step
        // and then a route that already has its second step.
        BlockPos best = null;
        int cost = 3;
        for (int axis = 0; axis < 3; axis++) {
            BlockPos step = switch (axis) {
                case 0 -> new BlockPos(to.x, from.y, from.z);
                case 1 -> new BlockPos(from.x, from.y, to.z);
                default -> new BlockPos(from.x, to.y, from.z);
            };
            if (step.equals(from)) continue;
            int missing = cells.containsKey(step) ? 0 : 1;
            if (axes == 3 && !hasMiddle(cells, step, to)) missing++;
            if (missing == 0) return;
            if (missing < cost) {
                cost = missing;
                best = step;
            }
        }
        cells.putIfAbsent(best, cells.get(to));
        if (axes == 3) bridge(cells, best, to);
    }

    private static boolean hasMiddle(Map<BlockPos, Cell> cells, BlockPos a, BlockPos b) {
        return a.x != b.x && cells.containsKey(new BlockPos(b.x, a.y, a.z))
            || a.y != b.y && cells.containsKey(new BlockPos(a.x, b.y, a.z))
            || a.z != b.z && cells.containsKey(new BlockPos(a.x, a.y, b.z));
    }
}
