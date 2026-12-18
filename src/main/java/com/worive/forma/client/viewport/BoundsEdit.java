package com.worive.forma.client.viewport;

import com.worive.forma.client.editor.TransformFrame;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

/** Discrete resize math, independent of how the user grabbed the bounds. */
final class BoundsEdit {

    private BoundsEdit() {}

    static int value(BlockPos p, int axis) {
        return axis == 0 ? p.x : axis == 1 ? p.y : p.z;
    }

    private static BlockPos point(int[] p) {
        return new BlockPos(p[0], p[1], p[2]);
    }

    /** -1 moves the minimum, +1 the maximum, zero keeps that axis fixed. Preserve the A/B corner order. */
    static Cuboid resize(Cuboid source, BlockPos sides, BlockPos delta, int height, Shape shape, BlockTransform turn) {
        int[] a = new int[3], b = new int[3];
        for (int axis = 0; axis < 3; axis++) {
            int side = value(sides, axis);
            int min = value(source.min, axis), max = value(source.max, axis);
            boolean reversed = value(source.cornerA, axis) > value(source.cornerB, axis);
            int local = Math.abs(TransformFrame.component(turn, axis)) - 1;
            if (side != 0 && value(delta, axis) != 0 && scalable(shape, local)) {
                int fixed = side > 0 ? min : max;
                int limit = side > 0 ? (axis == 1 ? height : 30_000_000) - fixed : fixed + (axis == 1 ? 1 : 30_000_001);
                int minimum = 1;
                if (shape != null) {
                    limit = Math.min(limit, Shape.MAX_SIZE);
                    minimum = shape.minimumSize(local);
                }
                int size = Math.max(minimum, Math.min(limit, max - min + 1 + side * value(delta, axis)));
                if (side > 0) max = fixed + size - 1;
                else min = fixed - size + 1;
            }
            a[axis] = reversed ? max : min;
            b[axis] = reversed ? min : max;
        }
        if (point(a).equals(source.cornerA) && point(b).equals(source.cornerB)) return source;
        return new Cuboid(point(a), point(b));
    }

    static boolean scalable(Shape shape, int local) {
        return shape == null || local != 1
            || !shape.type()
                .isFlat();
    }

    record Copies(Cuboid source, BlockPos step, int count) {}

    record CopyPlan(Copies copies, String problem, String hint) {

        private static CopyPlan invalid(String problem) {
            return new CopyPlan(null, problem, "");
        }
    }

    static CopyPlan plan(Cuboid source, Cuboid preview, boolean singleBox, int requestedCopies, int height) {
        if (source == null || preview == null || source.min.equals(preview.min) && source.max.equals(preview.max))
            return null;
        if (!singleBox) return CopyPlan.invalid("Select one box to duplicate or extrude");
        Copies drag = copies(source, preview);
        if (drag == null) return CopyPlan.invalid("Drag the center or pull one face outward");

        boolean duplicate = drag.source() == source;
        int count = duplicate ? requestedCopies : drag.count();
        if (count < 1 || count > Stack.MAX_COPIES) {
            return CopyPlan.invalid(
                duplicate ? "Choose 1 to " + Stack.MAX_COPIES + " copies"
                    : "Pull the face up to " + Stack.MAX_COPIES + " blocks");
        }
        if (!Stack.withinStepLimit(drag.step(), 1))
            return CopyPlan.invalid("Duplicate within " + Stack.MAX_STEP + " blocks per axis");
        if (!Stack.inWorld(source, height) || count > Stack.maxCopies(drag.source(), drag.step(), false, height))
            return CopyPlan.invalid("Keep the selection and all copies inside the world");

        String hint = duplicate ? count + (count == 1 ? " copy" : " copies") + " · Step " + drag.step()
            : "Extrude " + count + (count == 1 ? " block" : " blocks");
        return new CopyPlan(new Copies(drag.source(), drag.step(), count), "", hint);
    }

    /** A translated box copies once. Pulling one face repeats only the outermost layer. */
    static Copies copies(Cuboid box, Cuboid preview) {
        BlockPos delta = preview.min.add(box.min.times(-1));
        if (delta.equals(preview.max.add(box.max.times(-1)))) {
            return delta.equals(new BlockPos(0, 0, 0)) ? null : new Copies(box, delta, 1);
        }
        Copies result = null;
        for (int axis = 0; axis < 3; axis++) {
            int low = value(box.min, axis) - value(preview.min, axis);
            int high = value(preview.max, axis) - value(box.max, axis);
            if (low == 0 && high == 0) continue;
            if (result != null || low < 0 || high < 0 || low * (long) high != 0) return null;
            int[] step = new int[3];
            step[axis] = low > 0 ? -1 : 1;
            int[] min = { box.min.x, box.min.y, box.min.z };
            int[] max = { box.max.x, box.max.y, box.max.z };
            if (low > 0) max[axis] = min[axis];
            else min[axis] = max[axis];
            result = new Copies(new Cuboid(point(min), point(max)), point(step), low + high);
        }
        return result;
    }

    record Fit(Shape shape, BlockPos pin) {}

    /** Recover the anchor that lands the turned shape on the same integral bounds as the drag preview. */
    static Fit fit(Cuboid box, Shape original, BlockTransform turn) {
        int[] size = new int[3];
        for (int axis = 0; axis < 3; axis++) {
            int local = Math.abs(TransformFrame.component(turn, axis)) - 1;
            size[local] = value(box.max, axis) - value(box.min, axis) + 1;
        }
        if (turn.angled()) {
            // Drag deltas change local dimensions. The angled outline already includes the other axes' reach.
            Cuboid source = original.bounds(new BlockPos(0, 0, 0));
            Cuboid before = turn.apply(source, source);
            int[] dimensions = { original.width(), original.height(), original.depth() };
            for (int axis = 0; axis < 3; axis++) {
                int local = Math.abs(TransformFrame.component(turn, axis)) - 1;
                int delta = size[local] - (value(before.max, axis) - value(before.min, axis) + 1);
                size[local] = Math
                    .max(original.minimumSize(local), Math.min(Shape.MAX_SIZE, dimensions[local] + delta));
            }
        }
        Shape next = new Shape(
            original.type(),
            original.fill(),
            original.anchor(),
            size[0],
            original.type()
                .isFlat() ? original.height() : size[1],
            size[2],
            original.bays());
        Cuboid base = next.bounds(new BlockPos(0, 0, 0));
        return new Fit(next, box.min.add(turn.apply(base, base).min.times(-1)));
    }

    record Hit(BlockPos cell, BlockPos side) {}

    /** Ray against the outer faces, including when a free camera is already inside the preview. */
    static Hit hit(Cuboid box, double[] origin, double[] direction) {
        double near = Double.NEGATIVE_INFINITY, far = Double.POSITIVE_INFINITY;
        int entry = -1, exit = -1;
        for (int axis = 0; axis < 3; axis++) {
            double min = value(box.min, axis) - origin[axis];
            double max = value(box.max, axis) + 1.0 - origin[axis];
            if (Math.abs(direction[axis]) < 1e-10) {
                if (min > 0 || max < 0) return null;
                continue;
            }
            double a = min / direction[axis], b = max / direction[axis];
            if (near < Math.min(a, b)) {
                near = Math.min(a, b);
                entry = axis;
            }
            if (far > Math.max(a, b)) {
                far = Math.max(a, b);
                exit = axis;
            }
        }
        if (far < Math.max(near, 0) || entry < 0) return null;
        int[] cell = new int[3], side = new int[3];
        for (int i = 0; i < 3; i++) {
            double coord = origin[i] + direction[i] * (near < 0 ? far : near);
            cell[i] = Math.max(value(box.min, i), Math.min(value(box.max, i), (int) Math.floor(coord)));
        }
        int axis = near < 0 ? exit : entry;
        side[axis] = (near < 0 ? 1 : -1) * (direction[axis] > 0 ? 1 : -1);
        return new Hit(point(cell), point(side));
    }
}
