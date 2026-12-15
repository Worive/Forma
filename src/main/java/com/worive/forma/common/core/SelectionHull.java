package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * The outer faces and edges of a set of boxes, so a lasso or wand part draws as one shape instead of one outline per
 * box. Works on a grid cut at every box boundary, so its cost follows the number of boxes, not blocks.
 */
public final class SelectionHull {

    /** Segments as x0, y0, z0, x1, y1, z1, pushed {@code pad} away from the selected side. */
    public final List<double[]> edges = new ArrayList<>();
    /** Quads as four xyz corners, counter-clockwise seen from outside, pushed {@code pad} outward. */
    public final List<double[]> faces = new ArrayList<>();

    private final int[][] cuts = new int[3][];
    private final boolean[] filled;

    public SelectionHull(List<Cuboid> boxes, double pad) {
        this(boxes, pad, true);
    }

    /** Keeps the unpartitioned path available to package tests as a geometry reference. */
    SelectionHull(List<Cuboid> boxes, double pad, boolean partitionSeparated) {
        if (partitionSeparated && boxes.size() > 1) {
            List<List<Cuboid>> groups = separatedGroups(boxes);
            if (groups.size() > 1) {
                filled = new boolean[0];
                for (List<Cuboid> group : groups) {
                    SelectionHull hull = new SelectionHull(group, pad, true);
                    edges.addAll(hull.edges);
                    faces.addAll(hull.faces);
                }
                return;
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            TreeSet<Integer> edges = new TreeSet<>();
            for (Cuboid box : boxes) {
                edges.add(get(box.min, axis));
                edges.add(get(box.max, axis) + 1);
            }
            cuts[axis] = edges.stream()
                .mapToInt(Integer::intValue)
                .toArray();
        }
        // Dense grid over the cuts in this connected slab; separated groups were partitioned above.
        filled = new boolean[Math.max(0, cells(0) * cells(1) * cells(2))];
        for (Cuboid box : boxes) {
            int[] from = new int[3];
            int[] to = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                from[axis] = Arrays.binarySearch(cuts[axis], get(box.min, axis));
                to[axis] = Arrays.binarySearch(cuts[axis], get(box.max, axis) + 1);
            }
            for (int x = from[0]; x < to[0]; x++) for (int y = from[1]; y < to[1]; y++)
                for (int z = from[2]; z < to[2]; z++) filled[(x * cells(1) + y) * cells(2) + z] = true;
        }
        if (filled.length > 0) for (int axis = 0; axis < 3; axis++) {
            addFaces(axis, pad);
            addEdges(axis, pad);
        }
    }

    /** Split only slabs separated by at least one empty block along an axis; touching boxes stay in one hull. */
    private static List<List<Cuboid>> separatedGroups(List<Cuboid> boxes) {
        List<List<Cuboid>> best = List.of(boxes);
        for (int axis = 0; axis < 3; axis++) {
            List<Cuboid> sorted = new ArrayList<>(boxes);
            int index = axis;
            sorted.sort(Comparator.comparingInt(box -> get(box.min, index)));
            int[] starts = new int[sorted.size()];
            int groupCount = 1;
            starts[0] = 0;
            long end = get(sorted.get(0).max, axis);
            for (int i = 1; i < sorted.size(); i++) {
                Cuboid box = sorted.get(i);
                long min = get(box.min, axis);
                if (min > end + 1) {
                    starts[groupCount++] = i;
                    end = get(box.max, axis);
                } else {
                    end = Math.max(end, get(box.max, axis));
                }
            }
            if (groupCount > best.size()) {
                List<List<Cuboid>> groups = new ArrayList<>(groupCount);
                for (int group = 0; group < groupCount; group++) {
                    int from = starts[group];
                    int to = group + 1 == groupCount ? sorted.size() : starts[group + 1];
                    groups.add(new ArrayList<>(sorted.subList(from, to)));
                }
                best = groups;
                if (groupCount == boxes.size()) break;
            }
        }
        return best;
    }

    private void addFaces(int n, double pad) {
        int a = (n + 1) % 3;
        int b = (n + 2) % 3;
        int[] cell = new int[3];
        for (int k = 0; k < cuts[n].length; k++) for (int i = 0; i < cells(a); i++) for (int j = 0; j < cells(b); j++) {
            cell[a] = i;
            cell[b] = j;
            cell[n] = k - 1;
            boolean low = at(cell);
            cell[n] = k;
            if (low == at(cell)) continue;
            double plane = cuts[n][k] + (low ? pad : -pad);
            double a0 = cuts[a][i], a1 = cuts[a][i + 1], b0 = cuts[b][j], b1 = cuts[b][j + 1];
            // (a, b, n) is right-handed, so this order is counter-clockwise seen from +n; reverse it for -n.
            double[][] corners = low ? new double[][] { { a0, b0 }, { a1, b0 }, { a1, b1 }, { a0, b1 } }
                : new double[][] { { a0, b1 }, { a1, b1 }, { a1, b0 }, { a0, b0 } };
            double[] quad = new double[12];
            for (int c = 0; c < 4; c++) {
                quad[c * 3 + n] = plane;
                quad[c * 3 + a] = corners[c][0];
                quad[c * 3 + b] = corners[c][1];
            }
            faces.add(quad);
        }
    }

    /** An edge runs along {@code n} wherever the four cells around it are not split by one flat face. */
    private void addEdges(int n, double pad) {
        int a = (n + 1) % 3;
        int b = (n + 2) % 3;
        int[] cell = new int[3];
        for (int i = 0; i < cuts[a].length; i++) for (int j = 0; j < cuts[b].length; j++) {
            int runStart = -1;
            int runA = 0, runB = 0;
            for (int k = 0; k <= cells(n); k++) {
                int signA = 0, signB = 0;
                boolean edge = false;
                if (k < cells(n)) {
                    cell[n] = k;
                    cell[a] = i - 1;
                    cell[b] = j - 1;
                    boolean q0 = at(cell);
                    cell[a] = i;
                    boolean q1 = at(cell);
                    cell[b] = j;
                    boolean q3 = at(cell);
                    cell[a] = i - 1;
                    boolean q2 = at(cell);
                    int count = (q0 ? 1 : 0) + (q1 ? 1 : 0) + (q2 ? 1 : 0) + (q3 ? 1 : 0);
                    edge = count % 2 == 1 || count == 2 && q0 == q3;
                    // Push toward the side with fewer selected cells, which is outside.
                    signA = Integer.signum((q0 ? 1 : 0) + (q2 ? 1 : 0) - (q1 ? 1 : 0) - (q3 ? 1 : 0));
                    signB = Integer.signum((q0 ? 1 : 0) + (q1 ? 1 : 0) - (q2 ? 1 : 0) - (q3 ? 1 : 0));
                }
                if (runStart >= 0 && (!edge || signA != runA || signB != runB)) {
                    double[] segment = new double[6];
                    segment[n] = cuts[n][runStart];
                    segment[n + 3] = cuts[n][k];
                    segment[a] = segment[a + 3] = cuts[a][i] + runA * pad;
                    segment[b] = segment[b + 3] = cuts[b][j] + runB * pad;
                    edges.add(segment);
                    runStart = -1;
                }
                if (edge && runStart < 0) {
                    runStart = k;
                    runA = signA;
                    runB = signB;
                }
            }
        }
    }

    private int cells(int axis) {
        return cuts[axis].length - 1;
    }

    private boolean at(int[] cell) {
        for (int axis = 0; axis < 3; axis++) if (cell[axis] < 0 || cell[axis] >= cells(axis)) return false;
        return filled[(cell[0] * cells(1) + cell[1]) * cells(2) + cell[2]];
    }

    private static int get(BlockPos pos, int axis) {
        return axis == 0 ? pos.x : axis == 1 ? pos.y : pos.z;
    }
}
