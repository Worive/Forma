package com.worive.forma.client.editor;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Session-only construction aids. A projected point never replaces the inspected world block. */
public final class ConstructionGuides {

    public boolean snap;
    public boolean worldGrid;
    public boolean chunkBorders;
    public boolean chunkSnap;

    public String resizeLabel(Cuboid box) {
        if (!chunkBorders) return box.dimensions();
        int width = (box.max.x >> 4) - (box.min.x >> 4) + 1;
        int depth = (box.max.z >> 4) - (box.min.z >> 4) + 1;
        return box.dimensions() + " · " + width + " × " + depth + " chunks";
    }

    public void toggleBorders() {
        chunkBorders = !chunkBorders;
        if (!chunkBorders) chunkSnap = false;
    }

    public void toggleChunkSnap() {
        chunkSnap = !chunkSnap;
        if (chunkSnap) chunkBorders = true;
    }

    /** Face origins are boundaries, so a box spanning blocks 0 to 15 ends at 16. */
    public double resizeDistance(double distance, double origin, int axis) {
        if (!chunkSnap || axis == 1) return dragDistance(distance, origin);
        if (Math.abs(distance) < 0.5) return 0;
        // A short pull should reach the first boundary in the direction of travel.
        double nearest = Math.round((origin + distance) / 16) * 16.0;
        if (distance > 0 && nearest < origin) nearest += 16;
        if (distance < 0 && nearest > origin) nearest -= 16;
        return nearest - origin;
    }

    public boolean orthographic;
    public final Cutaway cutaway = new Cutaway();
    private int dragStep = 1;

    public int dragStep() {
        return dragStep;
    }

    public void cycleDragStep() {
        dragStep = dragStep == 16 ? 1 : dragStep * 2;
    }

    /** Relative to the grab point, with half steps going away from zero in either direction. */
    public double dragDistance(double distance) {
        if (dragStep == 1) return distance;
        return Math.copySign(Math.floor(Math.abs(distance) / dragStep + 0.5) * dragStep, distance);
    }

    public boolean pickingPlane;
    public Face plane;
    public Aim hover;

    /** Snap a moved handle to world coordinates, leaving untouched axes exactly in place. */
    public double dragDistance(double distance, double origin) {
        if (!worldGrid || dragStep == 1 || Math.abs(distance) < 0.5) return dragDistance(distance);
        double start = Math.floor(origin);
        return Math.round((start + distance) / dragStep) * (double) dragStep - start;
    }

    public void togglePlane() {
        pickingPlane = !pickingPlane && plane == null;
        plane = null;
        hover = null;
    }

    public void clear() {
        plane = null;
        pickingPlane = false;
        hover = null;
    }

    /** The cell immediately outside a face, and the axis and sign of its outward normal. */
    public record Face(BlockPos cell, int normal, int sign) {

        public static Face between(BlockPos block, BlockPos adjacent) {
            if (block == null || adjacent == null) return null;
            int normal = block.x != adjacent.x ? 0 : block.y != adjacent.y ? 1 : 2;
            int sign = coordinate(adjacent, normal) - coordinate(block, normal);
            return Math.abs(sign) == 1 ? new Face(adjacent, normal, sign) : null;
        }

        public String label() {
            return "Plane " + "XYZ".charAt(normal) + " " + coordinate(cell, normal);
        }

        /** Intersect the actual face plane. Never fall back to terrain for a missed or backwards ray. */
        public BlockPos project(double x, double y, double z, double dx, double dy, double dz, int height,
            double reach) {
            double divisor = normal == 0 ? dx : normal == 1 ? dy : dz;
            if (divisor == 0) return null;
            double surface = coordinate(cell, normal) + (sign < 0 ? 1 : 0);
            double t = (surface - (normal == 0 ? x : normal == 1 ? y : z)) / divisor;
            if (!(t >= 0 && t * t * (dx * dx + dy * dy + dz * dz) <= reach * reach)) return null;
            int px = normal == 0 ? cell.x : (int) Math.floor(x + dx * t);
            int py = normal == 1 ? cell.y : (int) Math.floor(y + dy * t);
            int pz = normal == 2 ? cell.z : (int) Math.floor(z + dz * t);
            if (py < 0 || py >= height || px < -30_000_000 || px >= 30_000_000 || pz < -30_000_000 || pz >= 30_000_000)
                return null;
            return new BlockPos(px, py, pz);
        }
    }

    public record Aim(BlockPos pin, BlockPos contact, int normal, String label) {}

    /**
     * Align the turned object's near surface with the face. Along each tangent, match corresponding edges
     * or centers of the active region within one block. Exact alignments win. Pins have zero extent.
     */
    public Aim align(Face face, BlockPos point, Cuboid relative, Cuboid reference) {
        if (point == null || face == null) return null;
        String label = plane == null ? "Surface" : plane.label();
        int[] pin = { point.x, point.y, point.z };
        if (snap) {
            for (int axis = 0; axis < 3; axis++) {
                int min = relative == null ? 0 : coordinate(relative.min, axis);
                int max = relative == null ? 0 : coordinate(relative.max, axis);
                if (axis == face.normal) {
                    pin[axis] -= face.sign > 0 ? min : max;
                } else if (reference != null) {
                    int low = coordinate(reference.min, axis) - min;
                    int high = coordinate(reference.max, axis) - max;
                    int center = Math.floorDiv(low + high, 2);
                    int edge = Math.abs(low - pin[axis]) <= Math.abs(high - pin[axis]) ? low : high;
                    boolean middle = Math.abs(center - pin[axis]) < Math.abs(edge - pin[axis]);
                    int match = middle ? center : edge;
                    if (Math.abs(match - pin[axis]) <= 1) {
                        pin[axis] = match;
                        label += " · " + "XYZ".charAt(axis) + (middle ? " center" : " edge");
                    }
                }
            }
        }
        BlockPos result = new BlockPos(pin[0], pin[1], pin[2]);
        pin[face.normal] = coordinate(point, face.normal);
        return new Aim(result, new BlockPos(pin[0], pin[1], pin[2]), face.normal, label);
    }

    /**
     * Compare a placement against the two visible runs through the block under the cursor.
     * Stop at unloaded cells. Neither the edge of loaded terrain nor the search limit is an edge.
     */
    public Aim magnetic(Face face, BlockPos point, Cuboid relative, Cuboid selection,
        java.util.function.Function<BlockPos, Boolean> sameSurface) {
        Aim aligned = align(face, point, relative, selection);
        if (aligned == null || !snap || plane != null) return aligned;
        int[] pin = { aligned.pin.x, aligned.pin.y, aligned.pin.z };
        String label = aligned.label;
        int[] origin = { face.cell.x, face.cell.y, face.cell.z };
        origin[face.normal] -= face.sign;
        for (int axis = 0; axis < 3; axis++) {
            if (axis == face.normal) continue;
            int lo = relative == null ? 0 : coordinate(relative.min, axis);
            int hi = relative == null ? 0 : coordinate(relative.max, axis);
            if (selection != null && nearSelection(selection, axis, lo, hi, pin[axis])) continue;
            int low = edge(origin, axis, -1, sameSurface), high = edge(origin, axis, 1, sameSurface);
            int candidate = pin[axis];
            int best = 2;
            if (low != Integer.MIN_VALUE && Math.abs(low - lo - pin[axis]) < best) {
                candidate = low - lo;
                best = Math.abs(candidate - pin[axis]);
            }
            if (high != Integer.MIN_VALUE && Math.abs(high - hi - pin[axis]) < best) {
                candidate = high - hi;
                best = Math.abs(candidate - pin[axis]);
            }
            if (low != Integer.MIN_VALUE && high != Integer.MIN_VALUE) {
                int center = Math.floorDiv(low + high - lo - hi, 2);
                if (Math.abs(center - pin[axis]) < best) candidate = center;
            }
            if (candidate != pin[axis]) {
                pin[axis] = candidate;
                label += " · " + "XYZ".charAt(axis) + " aligned";
            }
        }
        BlockPos result = new BlockPos(pin[0], pin[1], pin[2]);
        pin[face.normal] = coordinate(point, face.normal);
        return new Aim(result, new BlockPos(pin[0], pin[1], pin[2]), face.normal, label);
    }

    private static boolean nearSelection(Cuboid selection, int axis, int lo, int hi, int value) {
        int a = coordinate(selection.min, axis) - lo, b = coordinate(selection.max, axis) - hi;
        return value == a || value == b || value == Math.floorDiv(a + b, 2);
    }

    private static int edge(int[] origin, int axis, int sign, java.util.function.Function<BlockPos, Boolean> match) {
        int[] p = origin.clone();
        for (int i = 1; i <= 16; i++) {
            p[axis] += sign;
            Boolean same = match.apply(new BlockPos(p[0], p[1], p[2]));
            if (same == null) break;
            if (!same) return p[axis] - sign;
        }
        return Integer.MIN_VALUE;
    }

    private static int coordinate(BlockPos point, int axis) {
        return axis == 0 ? point.x : axis == 1 ? point.y : point.z;
    }
}
