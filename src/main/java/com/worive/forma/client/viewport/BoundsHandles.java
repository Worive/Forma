package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.Vec3;

import com.worive.forma.client.editor.ConstructionGuides;
import com.worive.forma.client.editor.TransformFrame;
import com.worive.forma.client.render.MinecraftPaint;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

/** Six screen-sized face handles with direct face and edge dragging. */
final class BoundsHandles {

    private static final int EDGE = 0xffffce80;

    private final WorldViewport scene;
    private final ScreenMetrics screen;
    private final Cuboid box;
    private final List<Grip> grips = new ArrayList<>();

    private record Grip(BlockPos sides, int axis, int other, double[] origin, ProjectedPoint point, int x, int y,
        FaceArm arm) {}

    BoundsHandles(WorldViewport scene, ScreenMetrics screen, Cuboid box, Shape shape, BlockTransform turn) {
        this.scene = scene;
        this.screen = screen;
        this.box = box;
        for (int i = 0; i < 3; i++) {
            if (!BoundsEdit.scalable(shape, Math.abs(TransformFrame.component(turn, i)) - 1)) continue;
            for (int sign = -1; sign <= 1; sign += 2) {
                int[] sides = new int[3];
                sides[i] = sign;
                add(i, -1, sides);
                for (int j = i + 1; j < 3; j++) {
                    if (!BoundsEdit.scalable(shape, Math.abs(TransformFrame.component(turn, j)) - 1)) continue;
                    sides[j] = -1;
                    add(i, j, sides);
                    sides[j] = 1;
                    add(i, j, sides);
                    sides[j] = 0;
                }
            }
        }
        grips.sort((a, b) -> Double.compare(b.point.w(), a.point.w()));
    }

    private void add(int axis, int other, int[] sides) {
        double[] p = new double[3];
        for (int i = 0; i < 3; i++) {
            int min = BoundsEdit.value(box.min, i), max = BoundsEdit.value(box.max, i) + 1;
            p[i] = sides[i] < 0 ? min : sides[i] > 0 ? max : (min + max) / 2.0;
        }
        ProjectedPoint point = scene.projectPoint(p[0], p[1], p[2]);
        if (point == null) return;
        int x = screen.logicalX((int) Math.floor(point.x()));
        int y = screen.logicalY((int) Math.floor(point.y()));
        FaceArm arm = null;
        if (other < 0) {
            Basis direction = faceBasis(p, point, axis);
            arm = FaceArm.project(x, y, direction.x, -direction.y, sides[axis]);
        }
        grips.add(new Grip(new BlockPos(sides[0], sides[1], sides[2]), axis, other, p, point, x, y, arm));
    }

    static BoundsEdit.Hit hit(WorldViewport scene, Cuboid box, int x, int y) {
        Vec3 a = scene.unprojectPoint(x, y, 0), b = scene.unprojectPoint(x, y, 0.999f);
        if (a == null || b == null) return null;
        return BoundsEdit.hit(
            box,
            new double[] { a.xCoord, a.yCoord, a.zCoord },
            new double[] { b.xCoord - a.xCoord, b.yCoord - a.yCoord, b.zCoord - a.zCoord });
    }

    private Grip pick(int x, int y) {
        int mx = screen.logicalX(x), my = screen.logicalY(y);
        double best = Double.POSITIVE_INFINITY;
        Grip result = null;
        // Give the visible shafts and endpoints priority over the projected box behind them.
        for (Grip grip : grips) {
            if (grip.arm == null) continue;
            double distance = grip.arm.distance(mx, my);
            if (Double.isFinite(distance) && distance <= best) {
                best = distance;
                result = grip;
            }
        }
        if (result != null) return result;
        best = 10;
        for (Grip grip : grips) {
            double distance = Math.hypot(grip.x - mx, grip.y - my);
            if (distance <= best) {
                best = distance;
                result = grip;
            }
        }
        if (result != null) return result;
        BoundsEdit.Hit hit = hit(scene, box, x, y);
        // The entire visible edge is draggable. Don't catch a back edge projected across the front face.
        Grip face = null;
        best = 5;
        for (Grip grip : grips) {
            if (grip.other < 0) {
                if (hit != null && grip.sides.equals(hit.side())) face = grip;
                continue;
            }
            if (hit != null && !onFace(grip.sides, hit.side())) continue;
            double distance = edgeDistance(grip, mx, my);
            if (distance <= best) {
                best = distance;
                result = grip;
            }
        }
        return result != null ? result : face;
    }

    private static boolean onFace(BlockPos sides, BlockPos face) {
        return sides.x * face.x + sides.y * face.y + sides.z * face.z == 1;
    }

    private double edgeDistance(Grip grip, int mx, int my) {
        int along = 3 - grip.axis - grip.other;
        Segment edge = projectEdge(grip.origin, along);
        if (edge == null) return Double.POSITIVE_INFINITY;
        double ax = edge.ax, ay = edge.ay;
        double dx = edge.bx - ax, dy = edge.by - ay;
        double length = dx * dx + dy * dy;
        if (length == 0) return Double.POSITIVE_INFINITY;
        double t = Math.max(0, Math.min(1, ((mx - ax) * dx + (my - ay) * dy) / length));
        return Math.hypot(ax + t * dx - mx, ay + t * dy - my);
    }

    void draw(MinecraftPaint paint, int x, int y, boolean interactive, Drag drag, BlockTransform axes, boolean extrude,
        ConstructionGuides guides) {
        Grip active = drag == null && interactive ? pick(x, y) : null;
        if (drag != null) {
            for (Grip grip : grips) {
                if (drag.sides.equals(grip.sides)) active = grip;
            }
        }
        if (active != null) {
            int color = active.arm == null ? EDGE : TransformGizmo.axisColor(axes, active.axis, true);
            if (active.other >= 0) {
                highlight(paint, active.origin, 3 - active.axis - active.other, color);
            } else {
                // Both pairs of parallel edges bound the face, even on shapes locked along one axis.
                double[] p = active.origin.clone();
                for (int axis = 0; axis < 3; axis++) {
                    if (axis == active.axis) continue;
                    int along = 3 - active.axis - axis;
                    p[axis] = BoundsEdit.value(box.min, axis);
                    highlight(paint, p, along, color);
                    p[axis] = BoundsEdit.value(box.max, axis) + 1;
                    highlight(paint, p, along, color);
                    p[axis] = active.origin[axis];
                }
            }
            if (active.arm == null) marker(paint, active.x, active.y, 5, EDGE, true);
        }
        for (Grip grip : grips) {
            if (grip.arm == null || grip == active) continue;
            int color = TransformGizmo.axisColor(axes, grip.axis, false);
            drawFace(paint, grip, drag == null ? color : TransformGizmo.withOpacity(color, 0.28), extrude, false);
        }
        if (active != null && active.arm != null)
            drawFace(paint, active, TransformGizmo.axisColor(axes, active.axis, true), extrude, true);
        if (drag != null) TransformGizmo.label(paint, screen.logicalX(x), screen.logicalY(y), guides.resizeLabel(box));
    }

    private void drawFace(MinecraftPaint paint, Grip grip, int color, boolean extrude, boolean active) {
        TransformGizmo.drawFace(
            paint,
            scene,
            screen,
            grip.arm,
            grip.origin,
            grip.point,
            grip.axis,
            BoundsEdit.value(grip.sides, grip.axis),
            color,
            extrude,
            active);
    }

    private void highlight(Paint paint, double[] origin, int along, int color) {
        Segment edge = projectEdge(origin, along);
        if (edge == null) return;
        TransformGizmo.thickLine(paint, edge.ax, edge.ay, edge.bx, edge.by, 2, 0x90101c25);
        TransformGizmo.thickLine(paint, edge.ax, edge.ay, edge.bx, edge.by, 1, color);
    }

    private record Segment(int ax, int ay, int bx, int by) {}

    private Segment projectEdge(double[] origin, int along) {
        double[] p = origin.clone();
        p[along] = BoundsEdit.value(box.min, along);
        ProjectedPoint a = scene.projectPoint(p[0], p[1], p[2]);
        p[along] = BoundsEdit.value(box.max, along) + 1;
        ProjectedPoint b = scene.projectPoint(p[0], p[1], p[2]);
        if (a == null || b == null) return null;
        int ax = screen.logicalX((int) Math.floor(a.x())), ay = screen.logicalY((int) Math.floor(a.y()));
        int bx = screen.logicalX((int) Math.floor(b.x())), by = screen.logicalY((int) Math.floor(b.y()));
        return new Segment(ax, ay, bx, by);
    }

    static void marker(Paint paint, int x, int y, int r, int color, boolean diamond) {
        if (diamond) {
            paint.triangle(x - r, y, x, y - r, x + r, y, color);
            paint.triangle(x - r, y, x + r, y, x, y + r, color);
        } else paint.fill(new Rect(x - r, y - r, 2 * r, 2 * r), color);
    }

    Drag begin(int x, int y) {
        Grip grip = pick(x, y);
        if (grip == null) return null;
        Basis a = grip.arm == null ? basis(grip.origin, grip.point, grip.axis)
            : faceBasis(grip.origin, grip.point, grip.axis);
        Basis b = grip.other < 0 ? null : basis(grip.origin, grip.point, grip.other);
        double scale = Math.max(4, scene.focalPixels() / grip.point.w());
        if (b != null && Math.abs(a.cross(b)) < scale * scale * 0.08) {
            // Edge seen end-on. Keep the more visible axis and give the other the perpendicular.
            if (a.length() < b.length()) a = new Basis(a.axis, b.y, -b.x, 0);
            else b = new Basis(b.axis, -a.y, a.x, 0);
        }
        return new Drag(grip.sides, x, y, a, b, grip.origin);
    }

    private Basis faceBasis(double[] origin, ProjectedPoint point, int axis) {
        Basis basis = basis(origin, point, axis);
        double scale = Math.max(4, scene.focalPixels() / point.w());
        // Separate opposing end-on handles. Keep the same direction for projection and dragging.
        if (basis.length() >= scale * 0.15) return basis;
        return axis == 1 ? new Basis(axis, 0, scale, 0) : new Basis(axis, 0.707 * scale, 0.707 * scale, 0);
    }

    private Basis basis(double[] origin, ProjectedPoint point, int axis) {
        double[] p = origin.clone();
        p[axis] += 0.1;
        ProjectedPoint q = scene.projectGizmoVertex(p[0], p[1], p[2]);
        if (q == null) return new Basis(axis, 0, 0, 0);
        double ratio = q.w() / point.w();
        return new Basis(axis, (q.x() - point.x()) * ratio * 10, (q.y() - point.y()) * ratio * 10, (ratio - 1) * 10);
    }

    private record Basis(int axis, double x, double y, double depth) {

        double length() {
            return Math.hypot(x, y);
        }

        double cross(Basis other) {
            return x * other.y - y * other.x;
        }
    }

    /** Solve for displacement in the projected basis, then undo the perspective divide. */
    record Drag(BlockPos sides, int startX, int startY, Basis a, Basis b, double[] origin) {

        BlockPos delta(int x, int y, ConstructionGuides guides) {
            double dx = x - startX, dy = y - startY;
            double u, v = 0;
            if (b == null) u = (dx * a.x + dy * a.y) / (a.x * a.x + a.y * a.y);
            else {
                u = (dx * b.y - dy * b.x) / a.cross(b);
                v = (dy * a.x - dx * a.y) / a.cross(b);
            }
            double w = Math.max(0.25, 1 - u * a.depth - (b == null ? 0 : v * b.depth));
            int[] d = new int[3];
            d[a.axis] = (int) Math.round(guides.resizeDistance(u / w, origin[a.axis], a.axis));
            if (b != null) d[b.axis] = (int) Math.round(guides.resizeDistance(v / w, origin[b.axis], b.axis));
            return new BlockPos(d[0], d[1], d[2]);
        }
    }
}
