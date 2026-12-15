package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.Test;

public class SelectionHullTest {

    @Test
    public void boxHasTwelveEdgesAndSixFaces() {
        SelectionHull hull = new SelectionHull(Collections.singletonList(box(0, 0, 0, 2, 3, 4)), 0);
        assertEquals(12, hull.edges.size());
        assertEquals(6, hull.faces.size());
    }

    @Test
    public void adjoiningBoxesDrawAsOneShape() {
        // Two strips forming one rectangle show no seam.
        SelectionHull flat = new SelectionHull(Arrays.asList(box(0, 0, 0, 0, 0, 3), box(1, 0, 0, 1, 0, 3)), 0);
        assertEquals(12, flat.edges.size());
        // An L outline has six corners, so six edges on top, six below and six upright.
        SelectionHull ell = new SelectionHull(Arrays.asList(box(0, 0, 0, 1, 0, 0), box(0, 0, 1, 0, 0, 1)), 0);
        assertEquals(18, ell.edges.size());
    }

    @Test
    public void disconnectedCellsKeepIndependentShells() {
        SelectionHull hull = new SelectionHull(
            Arrays.asList(box(0, 0, 0, 0, 0, 0), box(3, 5, 7, 3, 5, 7), box(6, 10, 14, 6, 10, 14)),
            0);

        assertEquals(36, hull.edges.size());
        assertEquals(18, hull.faces.size());
    }

    @Test
    public void separatedGroupsMatchGlobalGeometryWithTouchingOverlapsAndCorners() {
        List<Cuboid> boxes = Arrays.asList(
            box(0, 0, 0, 1, 1, 1),
            box(2, 0, 0, 3, 1, 1), // Face-adjacent.
            box(3, 1, 1, 4, 2, 2), // Overlaps one cell.
            box(5, 3, 3, 5, 3, 3), // Corner-touching.
            box(12, -2, -2, 13, 0, 0),
            box(14, -1, -1, 15, 1, 1)); // A separate group with a touching neighbor.
        SelectionHull global = new SelectionHull(boxes, 0.375, false);
        SelectionHull partitioned = new SelectionHull(boxes, 0.375);

        List<SelectionHull> both = List.of(global, partitioned);
        assertEquals(edgeGeometry(global, both), edgeGeometry(partitioned, both));
        assertEquals(faceGeometry(global, both), faceGeometry(partitioned, both));
    }

    @Test
    public void partitionsOnAnAxisOtherThanX() {
        List<Cuboid> boxes = Arrays.asList(box(0, 0, 0, 3, 1, 3), box(0, 4, 0, 3, 5, 3), box(0, 8, 0, 3, 9, 3));
        SelectionHull global = new SelectionHull(boxes, 0.25, false);
        SelectionHull partitioned = new SelectionHull(boxes, 0.25);

        List<SelectionHull> both = List.of(global, partitioned);
        assertEquals(edgeGeometry(global, both), edgeGeometry(partitioned, both));
        assertEquals(faceGeometry(global, both), faceGeometry(partitioned, both));
    }

    @Test
    public void manySeparatedBoxesUseIndependentSmallHulls() {
        int count = 512;
        List<Cuboid> boxes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) boxes.add(box(i * 3, i * 5, i * 7, i * 3, i * 5, i * 7));

        SelectionHull hull = new SelectionHull(boxes, 0.25);

        assertEquals(12 * count, hull.edges.size());
        assertEquals(6 * count, hull.faces.size());
    }

    @Test
    public void padPushesEdgesOutward() {
        double[] edge = new SelectionHull(Collections.singletonList(box(0, 0, 0, 0, 0, 0)), 0.5).edges.get(0);
        for (int axis = 0; axis < 3; axis++) {
            if (edge[axis] != edge[axis + 3]) continue;
            assertEquals(1.0, Math.abs(edge[axis] - 0.5), 1e-9);
        }
    }

    private static Cuboid box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new Cuboid(new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1));
    }

    private static Set<EdgeSpan> edgeGeometry(SelectionHull hull, List<SelectionHull> both) {
        Map<EdgeLine, TreeSet<Double>> cuts = new HashMap<>();
        for (SelectionHull source : both) for (double[] edge : source.edges) {
            int axis = edgeAxis(edge);
            EdgeLine line = edgeLine(edge, axis);
            TreeSet<Double> lineCuts = cuts.computeIfAbsent(line, ignored -> new TreeSet<>());
            lineCuts.add(edge[axis]);
            lineCuts.add(edge[axis + 3]);
        }
        Set<EdgeSpan> result = new HashSet<>();
        for (Map.Entry<EdgeLine, TreeSet<Double>> line : cuts.entrySet()) {
            List<Double> points = new ArrayList<>(line.getValue());
            for (int i = 1; i < points.size(); i++) {
                double from = points.get(i - 1), to = points.get(i), middle = (from + to) / 2;
                for (double[] edge : hull.edges) {
                    int axis = edgeAxis(edge);
                    if (axis == line.getKey().axis && edgeLine(edge, axis).equals(line.getKey())
                        && middle > Math.min(edge[axis], edge[axis + 3])
                        && middle < Math.max(edge[axis], edge[axis + 3])) {
                        result.add(new EdgeSpan(line.getKey(), from, to));
                        break;
                    }
                }
            }
        }
        return result;
    }

    private static int edgeAxis(double[] edge) {
        for (int axis = 0; axis < 3; axis++) if (edge[axis] != edge[axis + 3]) return axis;
        throw new AssertionError("Expected an axis-aligned nonzero edge");
    }

    private static EdgeLine edgeLine(double[] edge, int axis) {
        return switch (axis) {
            case 0 -> new EdgeLine(axis, edge[1], edge[2]);
            case 1 -> new EdgeLine(axis, edge[0], edge[2]);
            default -> new EdgeLine(axis, edge[0], edge[1]);
        };
    }

    private static Set<FacePatch> faceGeometry(SelectionHull hull, List<SelectionHull> both) {
        Set<FacePlane> planes = new HashSet<>();
        Map<FacePlane, TreeSet<Double>> uCuts = new HashMap<>(), vCuts = new HashMap<>();
        for (SelectionHull source : both) for (double[] face : source.faces) {
            int axis = faceAxis(face);
            FacePlane plane = facePlane(face, axis);
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            double u0 = coordinate(face, u, false), u1 = coordinate(face, u, true);
            double v0 = coordinate(face, v, false), v1 = coordinate(face, v, true);
            planes.add(plane);
            uCuts.computeIfAbsent(plane, ignored -> new TreeSet<>())
                .addAll(List.of(u0, u1));
            vCuts.computeIfAbsent(plane, ignored -> new TreeSet<>())
                .addAll(List.of(v0, v1));
        }
        Set<FacePatch> result = new HashSet<>();
        for (FacePlane plane : planes) {
            int axis = plane.axis, u = (axis + 1) % 3, v = (axis + 2) % 3;
            List<Double> us = new ArrayList<>(uCuts.get(plane)), vs = new ArrayList<>(vCuts.get(plane));
            for (int i = 1; i < us.size(); i++) for (int j = 1; j < vs.size(); j++) {
                double um = (us.get(i - 1) + us.get(i)) / 2, vm = (vs.get(j - 1) + vs.get(j)) / 2;
                if (!covers(hull, plane, u, v, um, vm)) continue;
                result.add(new FacePatch(plane, us.get(i - 1), us.get(i), vs.get(j - 1), vs.get(j)));
            }
        }
        return result;
    }

    private static boolean covers(SelectionHull hull, FacePlane plane, int u, int v, double um, double vm) {
        for (double[] face : hull.faces) {
            int axis = faceAxis(face);
            if (!facePlane(face, axis).equals(plane)) continue;
            double u0 = coordinate(face, u, false), u1 = coordinate(face, u, true);
            double v0 = coordinate(face, v, false), v1 = coordinate(face, v, true);
            if (um > u0 && um < u1 && vm > v0 && vm < v1) return true;
        }
        return false;
    }

    private static int faceAxis(double[] face) {
        for (int axis = 0; axis < 3; axis++) {
            boolean same = true;
            for (int corner = 1; corner < 4; corner++) same &= face[axis] == face[corner * 3 + axis];
            if (same) return axis;
        }
        throw new AssertionError("Expected an axis-aligned face");
    }

    private static FacePlane facePlane(double[] face, int axis) {
        return new FacePlane(axis, face[axis]);
    }

    private static double coordinate(double[] corners, int axis, boolean max) {
        double result = max ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        for (int corner = 0; corner < 4; corner++) {
            double value = corners[corner * 3 + axis];
            result = max ? Math.max(result, value) : Math.min(result, value);
        }
        return result;
    }

    private record EdgeLine(int axis, double first, double second) {}

    private record EdgeSpan(EdgeLine line, double from, double to) {}

    private record FacePlane(int axis, double coordinate) {}

    private record FacePatch(FacePlane plane, double u0, double u1, double v0, double v1) {}
}
