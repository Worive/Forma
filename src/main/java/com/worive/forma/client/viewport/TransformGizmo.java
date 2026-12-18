package com.worive.forma.client.viewport;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import net.minecraft.util.Vec3;

import com.worive.forma.client.editor.ConstructionGuides;
import com.worive.forma.client.editor.EditorState.Handles;
import com.worive.forma.client.editor.EditorState.PathPin;
import com.worive.forma.client.editor.TransformFrame;
import com.worive.forma.client.render.MinecraftPaint;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;

/** World-aligned controls for moving a pinned shape or editing a box selection. */
final class TransformGizmo {

    private static final int[] AXIS_COLORS = { 0xffdb3e44, 0xff4cb330, 0xff3978d8 };
    private static final int[] ACTIVE_AXIS_COLORS = { 0xfff4615e, 0xff6cd346, 0xff639bef };
    private static final long AXIS_FADE_NANOS = 300_000_000L;
    private static final int MIN_ARM_SIZE = 90;
    private static final double ARM_VIEWPORT_FRACTION = 0.16;
    private static final int MIN_ARM_LENGTH = 18;
    private static final int FULL_ARM_LENGTH = 32;
    private static final int ARROW_LENGTH = 22;
    private static final int ARROW_HALF_WIDTH = 9;
    private static final int CONE_SIDES = 16;
    private static final int SHAFT_HALF_WIDTH = 2;
    private static final int HIT_RADIUS = 10;
    private static final int SHAFT_HIT_RADIUS = 5;
    private static final int MIN_PLANE_AREA = 48;
    private static final int FULL_PLANE_AREA = 120;
    private static final int MIN_MARKER_SIZE = 21;
    private static final int MIN_CUBE_SIZE = 19;
    private static final int MAX_CUBE_SIZE = 22;
    // Rotation rings around the Move tool's arrows, one per axis.
    private static final double RING_SCALE = 1.22;
    private static final int RING_SEGMENTS = 64;
    private static final int RING_HIT_RADIUS = 6;
    private static final double MIN_RING_FILL = 0.08;
    private static final double QUARTER = Math.PI / 2;
    private static final int[] CUBE_FACE_COLORS = { 0xc7b5b5b5, 0xc7e9e9e9, 0xc7d8d8d8, 0xc7d8d8d8, 0xc7c5c5c5,
        0xc7c5c5c5 };

    private enum Pivot {

        CENTER,
        A,
        B,
        SHAPE_CORNER,
        SHAPE_CENTER,
        BLOCKS,
        PATH_PIN;

        /** Standalone markers that never change the selection pivot. */
        boolean isShape() {
            return this == SHAPE_CORNER || this == SHAPE_CENTER || this == BLOCKS;
        }

        boolean hasPlanes() {
            return this != CENTER && this != SHAPE_CENTER;
        }
    }

    private Pivot pivot = Pivot.B;
    private final ConstructionGuides guides;

    TransformGizmo(ConstructionGuides guides) {
        this.guides = guides;
    }

    Handles handles = Handles.ALL;
    BlockTransform localAxes;

    static int axisColor(BlockTransform axes, int world, boolean active) {
        int axis = axes == null ? world : Math.abs(TransformFrame.component(axes, world)) - 1;
        return active ? ACTIVE_AXIS_COLORS[axis] : AXIS_COLORS[axis];
    }

    private String axisName(int world) {
        return localAxes == null ? String.valueOf("XYZ".charAt(world))
            : "Local " + "XYZ".charAt(Math.abs(TransformFrame.component(localAxes, world)) - 1);
    }

    /** A construction plane constrains free handles only. Explicit arrows and planes still override it. */
    int freeNormal = -1;
    private Drag drag;
    private AxisGuide fadingGuide;
    private long axisFadeStarted;
    private Vec3 lastPlaneOffset;
    private RingDrag ring;

    boolean dragging() {
        return drag != null || ring != null;
    }

    /** The axis of the rotation ring being dragged, or −1. */
    int rotatingAxis() {
        return ring == null ? -1 : ring.axis;
    }

    /**
     * The whole quarter turns, right-handed about the ring's axis, that the cursor has swept around the grabbed ring.
     */
    int ringSteps(WorldViewport scene, ScreenMetrics screen, int x, int y) {
        if (ring == null) return 0;
        Ring projected = projectRing(scene, screen, ring.axis, ring.center, ring.radius, Double.NaN);
        if (projected != null) {
            double angle = projected.angle(screen.logicalX(x), screen.logicalY(y));
            double change = Math.IEEEremainder(angle - ring.lastAngle, 2 * Math.PI);
            ring.turned += change;
            ring.lastAngle = angle;
        }
        return (int) Math.round(ring.turned / QUARTER);
    }

    boolean begin(WorldViewport scene, Cuboid box, ScreenMetrics screen, Rect panel, int x, int y) {
        return begin(scene, selectionMarkers(scene, box, screen, panel), screen, panel, x, y);
    }

    boolean begin(WorldViewport scene, Vec3 position, boolean centered, ScreenMetrics screen, Rect panel, int x,
        int y) {
        return begin(scene, shapeMarker(scene, position, centered, screen, panel), screen, panel, x, y);
    }

    /** Grabs the arrows, planes, or free-move center of the Move tool's block gizmo. */
    boolean beginBlocks(WorldViewport scene, Vec3 center, ScreenMetrics screen, Rect panel, int x, int y) {
        return begin(scene, single(scene, Pivot.BLOCKS, center, screen, panel), screen, panel, x, y);
    }

    boolean beginPath(WorldViewport scene, List<PathPin> pins, int focused, ScreenMetrics screen, Rect panel, int x,
        int y, IntConsumer focus, BooleanSupplier beginCurve) {
        List<Marker> markers = pathMarkers(scene, pins, focused, screen, panel);
        Marker closest = closestCube(markers, screen.logicalX(x), screen.logicalY(y));
        if (closest != null) {
            focus.accept(closest.pin);
            grabCube(scene, closest, x, y);
            return true;
        }
        return beginCurve.getAsBoolean() || beginRig(scene, markers, screen, panel, x, y);
    }

    void grabInsertedPin(WorldViewport scene, BlockPos pos, int pin, ScreenMetrics screen, Rect panel, int x, int y) {
        Vec3 center = Vec3.createVectorHelper(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5);
        Marker marker = marker(scene, Pivot.BLOCKS, center, screen, panel, pin);
        if (marker != null) grabCube(scene, marker, x, y);
    }

    private boolean begin(WorldViewport scene, List<Marker> markers, ScreenMetrics screen, Rect panel, int x, int y) {
        Marker closest = closestCube(markers, screen.logicalX(x), screen.logicalY(y));
        if (closest == null) return beginRig(scene, markers, screen, panel, x, y);
        if (!closest.pivot.isShape()) pivot = closest.pivot;
        grabCube(scene, closest, x, y);
        return true;
    }

    private Marker closestCube(List<Marker> markers, int x, int y) {
        Marker closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Marker marker : markers) {
            if (!hitsCubeHandle(marker, x, y)) continue;
            double candidate = Math.hypot(x - marker.x, y - marker.y);
            if (candidate <= distance) {
                closest = marker;
                distance = candidate;
            }
        }
        return closest;
    }

    private void grabCube(WorldViewport scene, Marker marker, int x, int y) {
        Vec3 start = freeNormal < 0 ? scene.unprojectPoint(x, y, marker.point.depth())
            : planePoint(scene, marker, freeNormal, x, y);
        if (start != null) drag = new Drag(x, y, marker, null, freeNormal, start);
    }

    private boolean beginRig(WorldViewport scene, List<Marker> markers, ScreenMetrics screen, Rect panel, int x,
        int y) {
        Rig rig = activeRig(scene, markers, screen, panel);
        if (rig == null) return false;
        int logicalX = screen.logicalX(x);
        int logicalY = screen.logicalY(y);
        Handle handle = pick(rig, logicalX, logicalY);
        if (handle == null) {
            Ring grabbed = pickRing(rig, logicalX, logicalY);
            if (grabbed == null) return false;
            ring = new RingDrag(grabbed.axis, rig.marker.position, grabbed.radius, grabbed.angle(logicalX, logicalY));
            return true;
        }
        Marker marker = rig.marker;
        Vec3 start = handle.normal < 0 ? null : planePoint(scene, marker, handle.normal, x, y);
        if (handle.normal < 0 || start != null) {
            drag = new Drag(x, y, marker, handle.arm, handle.normal, start);
        }
        return true;
    }

    Cuboid preview(WorldViewport scene, Cuboid box, int x, int y, int height) {
        Vec3 delta = delta(scene, x, y);
        return move(box, delta.xCoord, delta.yCoord, delta.zCoord, height);
    }

    BlockPos preview(WorldViewport scene, BlockPos pin, int x, int y, int height) {
        Vec3 delta = delta(scene, x, y);
        return movePin(pin, delta.xCoord, delta.yCoord, delta.zCoord, height);
    }

    /** The whole-block offset of a box dragged by its center, kept inside the world. */
    BlockPos offset(WorldViewport scene, Cuboid box, int x, int y, int height) {
        Vec3 delta = delta(scene, x, y);
        Cuboid moved = move(box, Pivot.CENTER, delta.xCoord, delta.yCoord, delta.zCoord, height);
        return new BlockPos(moved.min.x - box.min.x, moved.min.y - box.min.y, moved.min.z - box.min.z);
    }

    static BlockPos movePin(BlockPos pin, double dx, double dy, double dz, int height) {
        return pin.add(
            new BlockPos(
                offset(dx, -30_000_000 - pin.x, 29_999_999 - pin.x),
                offset(dy, Math.min(0, -pin.y), Math.max(0, height - 1 - pin.y)),
                offset(dz, -30_000_000 - pin.z, 29_999_999 - pin.z)));
    }

    private Vec3 delta(WorldViewport scene, int x, int y) {
        if (drag.arm != null) {
            Arm arm = drag.arm;
            ProjectedPoint pivotPoint = drag.marker.point;
            double start = arm.along(drag.x + 0.5 - pivotPoint.x(), drag.y + 0.5 - pivotPoint.y());
            double end = start + arm.along(x - drag.x, y - drag.y);
            Vec3 origin = drag.marker.position;
            double steps = guides.dragDistance(
                arm.axisPosition(end, pivotPoint.w()) - arm.axisPosition(start, pivotPoint.w()),
                arm.axis == 0 ? origin.xCoord : arm.axis == 1 ? origin.yCoord : origin.zCoord);
            return Vec3
                .createVectorHelper(arm.axis == 0 ? steps : 0, arm.axis == 1 ? steps : 0, arm.axis == 2 ? steps : 0);
        }
        Vec3 point = drag.normal < 0 ? scene.unprojectPoint(x, y, drag.marker.point.depth())
            : planePoint(scene, drag.marker, drag.normal, x, y);
        if (point != null) {
            lastPlaneOffset = Vec3.createVectorHelper(
                guides.dragDistance(point.xCoord - drag.start.xCoord, drag.marker.position.xCoord),
                guides.dragDistance(point.yCoord - drag.start.yCoord, drag.marker.position.yCoord),
                guides.dragDistance(point.zCoord - drag.start.zCoord, drag.marker.position.zCoord));
        }
        return lastPlaneOffset == null ? Vec3.createVectorHelper(0, 0, 0) : lastPlaneOffset;
    }

    private static Vec3 planePoint(WorldViewport scene, Marker marker, int normal, int x, int y) {
        Vec3 near = scene.unprojectPoint(x, y, 0);
        Vec3 far = scene.unprojectPoint(x, y, 0.999f);
        if (near == null || far == null) return null;
        double dx = far.xCoord - near.xCoord;
        double dy = far.yCoord - near.yCoord;
        double dz = far.zCoord - near.zCoord;
        double divisor = normal == 0 ? dx : normal == 1 ? dy : dz;
        if (Math.abs(divisor) < 0.05 * near.distanceTo(far)) return null;
        Vec3 pivot = marker.position;
        double t = (normal == 0 ? pivot.xCoord - near.xCoord
            : normal == 1 ? pivot.yCoord - near.yCoord : pivot.zCoord - near.zCoord) / divisor;
        if (t < 0) return null;
        return Vec3.createVectorHelper(
            normal == 0 ? pivot.xCoord : near.xCoord + t * dx,
            normal == 1 ? pivot.yCoord : near.yCoord + t * dy,
            normal == 2 ? pivot.zCoord : near.zCoord + t * dz);
    }

    Cuboid move(Cuboid box, double dx, double dy, double dz, int height) {
        return move(box, pivot, dx, dy, dz, height);
    }

    private static Cuboid move(Cuboid box, Pivot pivot, double dx, double dy, double dz, int height) {
        BlockPos min = pivot == Pivot.CENTER ? box.min : pivot == Pivot.A ? box.cornerA : box.cornerB;
        BlockPos max = pivot == Pivot.CENTER ? box.max : min;
        BlockPos offset = new BlockPos(
            offset(dx, -30_000_000 - min.x, 29_999_999 - max.x),
            offset(dy, -min.y, height - 1 - max.y),
            offset(dz, -30_000_000 - min.z, 29_999_999 - max.z));
        if (offset.x == 0 && offset.y == 0 && offset.z == 0) return box;
        return new Cuboid(
            pivot == Pivot.B ? box.cornerA : box.cornerA.add(offset),
            pivot == Pivot.A ? box.cornerB : box.cornerB.add(offset));
    }

    private static int offset(double delta, int min, int max) {
        return (int) Math.round(Math.max(min, Math.min(max, delta)));
    }

    void cancel() {
        drag = null;
        ring = null;
        fadingGuide = null;
        lastPlaneOffset = null;
    }

    void finish() {
        Drag finished = drag;
        cancel();
        if (finished != null && finished.arm != null) {
            showAxisGuide(finished.marker.position, finished.arm.axis);
        }
    }

    void showAxisGuide(Cuboid box, int axis) {
        showAxisGuide(position(box, pivot), axis);
    }

    void showAxisGuide(Vec3 origin, int axis) {
        fadingGuide = new AxisGuide(origin, axis, axisColor(localAxes, axis, true), 1);
        axisFadeStarted = System.nanoTime();
    }

    AxisGuide axisGuide() {
        if (drag != null) {
            if (drag.arm == null) return null;
            int axis = drag.arm.axis;
            return new AxisGuide(drag.marker.position, axis, axisColor(localAxes, axis, true), 1);
        }
        if (fadingGuide == null) return null;
        float remaining = 1 - (System.nanoTime() - axisFadeStarted) / (float) AXIS_FADE_NANOS;
        if (remaining <= 0) {
            fadingGuide = null;
            return null;
        }
        float opacity = remaining * remaining * (3 - 2 * remaining);
        return new AxisGuide(fadingGuide.origin, fadingGuide.axis, fadingGuide.color, opacity);
    }

    void reset() {
        cancel();
        pivot = Pivot.B;
    }

    void draw(MinecraftPaint paint, WorldViewport scene, Cuboid box, ScreenMetrics screen, Rect panel, int x, int y,
        boolean interactive) {
        draw(paint, scene, selectionMarkers(scene, box, screen, panel), screen, panel, x, y, interactive);
    }

    void draw(MinecraftPaint paint, WorldViewport scene, Vec3 position, boolean centered, ScreenMetrics screen,
        Rect panel, int x, int y, boolean interactive) {
        draw(paint, scene, shapeMarker(scene, position, centered, screen, panel), screen, panel, x, y, interactive);
    }

    void drawBlocks(MinecraftPaint paint, WorldViewport scene, Vec3 center, ScreenMetrics screen, Rect panel, int x,
        int y, boolean interactive) {
        draw(paint, scene, single(scene, Pivot.BLOCKS, center, screen, panel), screen, panel, x, y, interactive);
    }

    boolean drawPath(MinecraftPaint paint, WorldViewport scene, List<PathPin> pins, int focused, ScreenMetrics screen,
        Rect panel, int x, int y, boolean interactive) {
        return draw(paint, scene, pathMarkers(scene, pins, focused, screen, panel), screen, panel, x, y, interactive);
    }

    private boolean draw(MinecraftPaint paint, WorldViewport scene, List<Marker> markers, ScreenMetrics screen,
        Rect panel, int x, int y, boolean interactive) {
        if (markers.isEmpty()) return false;
        Rig rig = activeRig(scene, markers, screen, panel);
        boolean picking = interactive && !dragging() && panel.contains(x, y);
        boolean cube = picking && closestCube(markers, x, y) != null;
        boolean hovering = rig != null && picking && !cube;
        Handle hovered = hovering ? pick(rig, x, y) : null;
        Ring hoveredRing = hovering && hovered == null ? pickRing(rig, x, y) : null;
        int activeRing = ring != null ? ring.axis : hoveredRing == null ? -1 : hoveredRing.axis;
        Sweep sweep = sweep(scene, screen);
        paint.pushClip(panel);
        try {
            paint.antialias(drawingBounds(markers, rig), () -> {
                // Under the handles, so the translucent wedge does not wash them out.
                if (sweep != null) sweep.draw(paint);
                draw(paint, markers, rig, hovered, activeRing);
            });
            // Text stays out of the supersampled pass, which would blur it.
            if (sweep != null) sweep.drawLabel(paint);
            if (hovered != null && hovered.arm != null) label(paint, x, y, axisName(hovered.arm.axis));
            if (activeRing >= 0 && sweep == null) label(paint, x, y, "Rotate " + axisName(activeRing));
        } finally {
            paint.popClip();
        }
        return cube || hovered != null || hoveredRing != null;
    }

    static void label(Paint paint, int x, int y, String text) {
        Rect bounds = new Rect(x + 16, y - 32, paint.monoWidth(text) + 16, 24);
        paint.roundedFill(bounds, 2, 0xF5101C25);
        paint.label(text, bounds, 0xFFFFFFFF, Face.MONO, Align.CENTER);
    }

    void displacement(Paint paint, WorldViewport scene, int x, int y, int logicalX, int logicalY) {
        if (drag == null) return;
        Vec3 d = delta(scene, x, y);
        label(
            paint,
            logicalX,
            logicalY,
            "X " + Math.round(d.xCoord) + "  Y " + Math.round(d.yCoord) + "  Z " + Math.round(d.zCoord));
    }

    private void draw(Paint paint, List<Marker> markers, Rig rig, Handle hovered, int activeRing) {
        if (rig != null) {
            for (Ring each : rig.rings) each.draw(paint, each.axis == activeRing, localAxes, dragging());
            for (Plane plane : rig.planes) {
                int color = color(new Handle(null, plane.normal), hovered, plane.normal);
                plane.draw(paint, color);
            }
        }
        for (Marker marker : markers) {
            boolean active = rig != null && rig.marker == marker;
            if (showsCube(marker)) {
                if (active) drawArms(paint, rig, hovered, false);
                drawCube(paint, marker.cube, marker.x, marker.y, 0xffffffff);
            }
            if (active) drawArms(paint, rig, hovered, true);
        }
    }

    private boolean showsCube(Marker marker) {
        return marker.pivot != Pivot.CENTER || pivot != Pivot.CENTER;
    }

    private boolean hitsCubeHandle(Marker marker, int x, int y) {
        return marker.pivot != Pivot.SHAPE_CENTER && showsCube(marker) && marker.bounds.contains(x, y);
    }

    private static Rect drawingBounds(List<Marker> markers, Rig rig) {
        Marker first = markers.get(0);
        Rectangle bounds = new Rectangle(first.x, first.y, 0, 0);
        for (Marker marker : markers) {
            bounds.add(marker.bounds.x, marker.bounds.y);
            bounds.add(marker.bounds.right(), marker.bounds.bottom());
        }
        if (rig != null) {
            for (Plane plane : rig.planes) {
                for (int i = 0; i < plane.x.length; i++) bounds.add(plane.x[i], plane.y[i]);
            }
            for (Ring each : rig.rings) {
                for (int i = 0; i < RING_SEGMENTS; i++) bounds.add(each.x[i], each.y[i]);
            }
            for (Arm arm : rig.arms) {
                bounds.add(arm.x, arm.y);
                bounds.add(arm.cone.base.x, arm.cone.base.y);
                for (ConeFace face : arm.cone.faces) {
                    bounds.add(face.a.x, face.a.y);
                    bounds.add(face.b.x, face.b.y);
                    bounds.add(face.c.x, face.c.y);
                }
            }
        }
        // Include the shaft width and the filter footprint beyond the projected vertices.
        bounds.grow(SHAFT_HALF_WIDTH + 2, SHAFT_HALF_WIDTH + 2);
        return new Rect(bounds.x, bounds.y, bounds.width, bounds.height);
    }

    private void drawArms(Paint paint, Rig rig, Handle hovered, boolean front) {
        Marker marker = rig.marker;
        for (Arm arm : rig.arms) {
            if (marker.pivot != Pivot.CENTER && marker.cube.visible(arm.face) != front) continue;
            int color = color(new Handle(arm, -1), hovered, arm.axis);
            drawArrow(paint, arm.root, arm.cone, color);
        }
    }

    /** Reuse the move gizmo meshes at a fixed screen offset from each face center. */
    static void drawFace(MinecraftPaint paint, WorldViewport scene, ScreenMetrics screen, FaceArm arm, double[] origin,
        ProjectedPoint point, int axis, int sign, int color, boolean extrude, boolean active) {
        Vertex root = new Vertex(arm.x(), arm.y());
        Vertex tip = new Vertex(arm.tipX(), arm.tipY());
        int dx = tip.x - root.x, dy = tip.y - root.y;
        double length = Math.hypot(dx, dy);
        // Keep the supersampled area local even if the selection spans the whole viewport.
        int pad = MAX_CUBE_SIZE;
        Rect bounds = new Rect(
            Math.min(root.x, tip.x) - pad,
            Math.min(root.y, tip.y) - pad,
            Math.abs(dx) + 2 * pad,
            Math.abs(dy) + 2 * pad);
        if (extrude) {
            Vertex base = new Vertex(
                tip.x - (int) Math.round(ARROW_LENGTH * dx / length),
                tip.y - (int) Math.round(ARROW_LENGTH * dy / length));
            double radius = worldSize(scene, point, screen, ARROW_HALF_WIDTH);
            Cone head = cone(scene, screen, axis, sign, origin, radius, base, tip, base.x - root.x, base.y - root.y);
            if (head != null) paint.antialias(bounds, () -> drawArrow(paint, root, head, color));
        } else {
            Cube cube = projectCube(scene, Vec3.createVectorHelper(origin[0], origin[1], origin[2]), point, screen);
            if (cube == null) return;
            paint.antialias(bounds, () -> {
                // Meet the projected cube just inside its silhouette at any view angle.
                int inset = MIN_CUBE_SIZE / 3;
                thickLine(
                    paint,
                    root.x,
                    root.y,
                    tip.x - (int) Math.round(inset * dx / length),
                    tip.y - (int) Math.round(inset * dy / length),
                    SHAFT_HALF_WIDTH,
                    color);
                drawCube(paint, cube, tip.x, tip.y, active ? 0xffffffff : color);
            });
        }
    }

    private static void drawArrow(Paint paint, Vertex root, Cone cone, int color) {
        thickLine(paint, root.x, root.y, cone.base.x, cone.base.y, SHAFT_HALF_WIDTH, color);
        for (ConeFace face : cone.faces) {
            int red = (int) ((color >> 16 & 255) * face.shade);
            int green = (int) ((color >> 8 & 255) * face.shade);
            int blue = (int) ((color & 255) * face.shade);
            paint.triangle(
                face.a.x,
                face.a.y,
                face.b.x,
                face.b.y,
                face.c.x,
                face.c.y,
                withOpacity((color & 0xff000000) | red << 16 | green << 8 | blue, 0.87));
        }
    }

    private static Cone projectCone(WorldViewport scene, Marker marker, ScreenMetrics screen, int axis, double step,
        Vertex tip, double scale) {
        double headLength = worldSize(scene, marker.point, screen, ARROW_LENGTH * scale);
        double radius = worldSize(scene, marker.point, screen, ARROW_HALF_WIDTH * scale);
        Vec3 position = marker.position;
        double[] center = { position.xCoord, position.yCoord, position.zCoord };
        center[axis] += step - Math.copySign(headLength, step);
        Vertex base = projectVertex(scene, screen, center);
        if (base == null) return null;

        return cone(scene, screen, axis, step, center, radius, base, tip, 0, 0);
    }

    private static Cone cone(WorldViewport scene, ScreenMetrics screen, int axis, double step, double[] center,
        double radius, Vertex base, Vertex tip, int offsetX, int offsetY) {
        int u = (axis + 1) % 3;
        int v = (axis + 2) % 3;
        double[] coordinates = center.clone();
        Vertex[] ring = new Vertex[CONE_SIDES];
        double angleStep = Math.copySign(2 * Math.PI / CONE_SIDES, step);
        for (int i = 0; i < CONE_SIDES; i++) {
            double angle = i * angleStep;
            coordinates[u] = center[u] + radius * Math.cos(angle);
            coordinates[v] = center[v] + radius * Math.sin(angle);
            ring[i] = projectVertex(scene, screen, coordinates);
            if (ring[i] == null) return null;
            if (offsetX != 0 || offsetY != 0) ring[i] = new Vertex(ring[i].x + offsetX, ring[i].y + offsetY);
        }

        List<ConeFace> faces = new ArrayList<>(CONE_SIDES);
        for (int i = 0; i < CONE_SIDES; i++) {
            Vertex a = ring[i];
            Vertex b = ring[(i + 1) % CONE_SIDES];
            // Cull rear faces so the translucent cone blends only once across its surface.
            if (a.side(b, tip.x, tip.y) < 0) {
                double shade = 0.86 + 0.14 * Math.cos((i + 0.5) * angleStep - Math.PI / 4);
                faces.add(new ConeFace(a, b, tip, shade));
            }
            if (b.side(a, base.x, base.y) < 0) faces.add(new ConeFace(b, a, base, 0.78));
        }
        return new Cone(base, faces);
    }

    private static Vertex projectVertex(WorldViewport scene, ScreenMetrics screen, double[] coordinates) {
        ProjectedPoint point = scene.projectGizmoVertex(coordinates[0], coordinates[1], coordinates[2]);
        return point == null ? null
            : new Vertex(screen.logicalX((int) Math.floor(point.x())), screen.logicalY((int) Math.floor(point.y())));
    }

    private static Cube projectCube(WorldViewport scene, Vec3 position, ProjectedPoint center, ScreenMetrics screen) {
        double half = worldSize(scene, center, screen, MIN_CUBE_SIZE / 2.0);
        double[] x = new double[8];
        double[] y = new double[8];
        double minX = 0, maxX = 0, minY = 0, maxY = 0;
        for (int i = 0; i < 8; i++) {
            ProjectedPoint point = scene.projectGizmoVertex(
                position.xCoord + ((i & 1) == 0 ? -half : half),
                position.yCoord + ((i & 2) == 0 ? -half : half),
                position.zCoord + ((i & 4) == 0 ? -half : half));
            if (point == null) return null;
            x[i] = (point.x() - center.x()) * screen.width / screen.pixelsWide;
            y[i] = (center.y() - point.y()) * screen.height / screen.pixelsHigh;
            minX = Math.min(minX, x[i]);
            maxX = Math.max(maxX, x[i]);
            minY = Math.min(minY, y[i]);
            maxY = Math.max(maxY, y[i]);
        }

        double span = Math.max(maxX - minX, maxY - minY);
        double scale = Math.max(MIN_CUBE_SIZE, Math.min(MAX_CUBE_SIZE, span)) / span;
        int[] px = new int[8];
        int[] py = new int[8];
        int radius = 0;
        for (int i = 0; i < 8; i++) {
            px[i] = (int) Math.round(x[i] * scale);
            py[i] = (int) Math.round(y[i] * scale);
            radius = Math.max(radius, Math.max(Math.abs(px[i]), Math.abs(py[i])));
        }
        return new Cube(px, py, Math.max(MIN_MARKER_SIZE, 2 * radius + 5), half, scale);
    }

    private static void drawCube(Paint paint, Cube cube, int centerX, int centerY, int tint) {
        int[] x = cube.x;
        int[] y = cube.y;
        for (int side = 0; side < WorldViewport.FACES.length; side++) {
            if (!cube.visible(side)) continue;
            int[] face = WorldViewport.FACES[side];
            int a = face[0], b = face[1], c = face[2], d = face[3];
            int color = CUBE_FACE_COLORS[side];
            if (tint != 0xffffffff) {
                // Preserve the cube lighting, with the brightest face matching its axis shaft.
                int light = color & 255;
                int peak = CUBE_FACE_COLORS[1] & 255;
                int red = (tint >> 16 & 255) * light / peak;
                int green = (tint >> 8 & 255) * light / peak;
                int blue = (tint & 255) * light / peak;
                color = (tint & 0xff000000) | red << 16 | green << 8 | blue;
            }
            paint.triangle(
                centerX + x[a],
                centerY + y[a],
                centerX + x[b],
                centerY + y[b],
                centerX + x[c],
                centerY + y[c],
                color);
            paint.triangle(
                centerX + x[a],
                centerY + y[a],
                centerX + x[c],
                centerY + y[c],
                centerX + x[d],
                centerY + y[d],
                color);
        }
    }

    private int color(Handle handle, Handle hovered, int axis) {
        boolean active = handle.equals(hovered) || drag != null && handle.normal == drag.normal
            && (handle.arm == null ? drag.arm == null : drag.arm != null && handle.arm.axis == drag.arm.axis);
        int base = axisColor(localAxes, axis, active);
        return dragging() && !active ? withOpacity(base, 0.28) : base;
    }

    private Rig activeRig(WorldViewport scene, List<Marker> markers, ScreenMetrics screen, Rect panel) {
        for (Marker marker : markers) {
            if (marker.pivot == Pivot.PATH_PIN) continue;
            if (!marker.pivot.isShape() && marker.pivot != pivot) continue;
            double reach = Math.max(MIN_ARM_SIZE, Math.min(panel.width, panel.height) * ARM_VIEWPORT_FRACTION);
            double size = worldSize(scene, marker.point, screen, reach);
            // An axis drag keeps the side that was grabbed until release.
            Vec3 facingPivot = drag != null && drag.arm != null ? drag.marker.position : marker.position;
            double[] steps = scene.gizmoAxisSteps(facingPivot, size);
            if (localAxes != null) {
                for (int i = 0; i < 3; i++) steps[i] = Math.copySign(size, TransformFrame.component(localAxes, i));
            }
            List<Arm> arms = arms(scene, marker, screen, steps);
            List<Ring> rings = new ArrayList<>(3);
            if (marker.pivot == Pivot.BLOCKS && handles != Handles.MOVE) {
                for (int axis = 0; axis < 3; axis++) {
                    Ring each = projectRing(scene, screen, axis, marker.position, size * RING_SCALE, marker.point.w());
                    if (each != null && each.fill >= MIN_RING_FILL) rings.add(each);
                }
            }
            if (!rings.isEmpty() && handles == Handles.ROTATE) return new Rig(marker, List.of(), List.of(), rings);
            if (!marker.pivot.hasPlanes()) return new Rig(marker, arms, Collections.emptyList(), rings);
            List<Plane> planes = new ArrayList<>(3);
            for (int normal = 0; normal < 3; normal++) {
                Plane plane = plane(scene, marker, screen, normal, steps);
                if (plane != null) planes.add(plane);
            }
            planes.sort((a, b) -> Double.compare(b.depth, a.depth));
            return new Rig(marker, arms, planes, rings);
        }
        return null;
    }

    private static Handle pick(Rig rig, int x, int y) {
        Handle closest = null;
        double best = 1;
        for (int i = rig.planes.size() - 1; i >= 0; i--) {
            Plane plane = rig.planes.get(i);
            if (plane.opacity() >= 0.25 && plane.contains(x, y)) return new Handle(null, plane.normal);
        }
        for (int i = rig.arms.size() - 1; i >= 0; i--) {
            Arm arm = rig.arms.get(i);
            for (ConeFace face : arm.cone.faces) {
                if (face.contains(x, y)) return new Handle(arm, -1);
            }
            double dx = arm.x - arm.root.x;
            double dy = arm.y - arm.root.y;
            double fraction = ((x - arm.root.x) * dx + (y - arm.root.y) * dy) / (dx * dx + dy * dy);
            fraction = Math.max(0, Math.min(1, fraction));
            double shaft = Math.hypot(x - arm.root.x - fraction * dx, y - arm.root.y - fraction * dy);
            double tip = Math.hypot(arm.x - x, arm.y - y);
            double score = Math.min(shaft / SHAFT_HIT_RADIUS, tip / HIT_RADIUS);
            if (score < best) {
                best = score;
                closest = new Handle(arm, -1);
            }
        }
        return closest;
    }

    private List<Marker> selectionMarkers(WorldViewport scene, Cuboid box, ScreenMetrics screen, Rect panel) {
        List<Marker> markers = new ArrayList<>(3);
        if (handles == Handles.MOVE) pivot = Pivot.CENTER;
        if (handles == Handles.RESIZE && pivot == Pivot.CENTER) pivot = Pivot.B;
        for (Pivot pivot : new Pivot[] { Pivot.CENTER, Pivot.A, Pivot.B }) {
            if (handles == Handles.MOVE && pivot != Pivot.CENTER || handles == Handles.RESIZE && pivot == Pivot.CENTER)
                continue;
            Marker marker = marker(scene, pivot, position(box, pivot), screen, panel, -1);
            if (marker != null) markers.add(marker);
        }
        markers.sort((a, b) -> Double.compare(b.point.w(), a.point.w()));
        return markers;
    }

    private static List<Marker> pathMarkers(WorldViewport scene, List<PathPin> pins, int focused, ScreenMetrics screen,
        Rect panel) {
        List<Marker> markers = new ArrayList<>(pins.size());
        for (int i = 0; i < pins.size(); i++) {
            BlockPos pos = pins.get(i)
                .pos();
            Pivot pivot = i != focused ? Pivot.PATH_PIN : pins.size() > 1 ? Pivot.BLOCKS : Pivot.SHAPE_CORNER;
            Marker marker = marker(
                scene,
                pivot,
                Vec3.createVectorHelper(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5),
                screen,
                panel,
                i);
            if (marker != null) markers.add(marker);
        }
        markers.sort((a, b) -> Double.compare(b.point.w(), a.point.w()));
        return markers;
    }

    private static List<Marker> shapeMarker(WorldViewport scene, Vec3 position, boolean centered, ScreenMetrics screen,
        Rect panel) {
        return single(scene, centered ? Pivot.SHAPE_CENTER : Pivot.SHAPE_CORNER, position, screen, panel);
    }

    private static List<Marker> single(WorldViewport scene, Pivot pivot, Vec3 position, ScreenMetrics screen,
        Rect panel) {
        Marker marker = marker(scene, pivot, position, screen, panel, -1);
        return marker == null ? Collections.emptyList() : Collections.singletonList(marker);
    }

    private static Marker marker(WorldViewport scene, Pivot pivot, Vec3 position, ScreenMetrics screen, Rect panel,
        int pin) {
        ProjectedPoint point = scene.projectPoint(position.xCoord, position.yCoord, position.zCoord);
        if (point == null) return null;
        int x = screen.logicalX((int) Math.floor(point.x()));
        int y = screen.logicalY((int) Math.floor(point.y()));
        if (!panel.contains(x, y)) return null;
        Cube cube = projectCube(scene, position, point, screen);
        if (cube == null) return null;
        int size = cube.hitSize;
        return new Marker(pivot, position, point, x, y, new Rect(x - size / 2, y - size / 2, size, size), cube, pin);
    }

    private static double worldSize(WorldViewport scene, ProjectedPoint pivot, ScreenMetrics screen, double pixels) {
        double focal = scene.focalPixels() * screen.height / screen.pixelsHigh;
        return pivot.w() * Math.min(0.32, pixels / focal);
    }

    private static List<Arm> arms(WorldViewport scene, Marker marker, ScreenMetrics screen, double[] steps) {
        List<Arm> arms = new ArrayList<>(3);
        Vec3 position = marker.position;
        for (int axis = 0; axis < 3; axis++) {
            double step = steps[axis];
            ProjectedPoint tip = scene.projectGizmoVertex(
                position.xCoord + (axis == 0 ? step : 0),
                position.yCoord + (axis == 1 ? step : 0),
                position.zCoord + (axis == 2 ? step : 0));
            if (tip == null) continue;
            double dx = tip.x() - marker.point.x();
            double dy = tip.y() - marker.point.y();
            int x = screen.logicalX((int) Math.floor(tip.x()));
            int y = screen.logicalY((int) Math.floor(tip.y()));
            double span = Math.hypot(x - marker.x, y - marker.y);
            if (span <= MIN_ARM_LENGTH) continue;
            Vertex root = marker.pivot == Pivot.CENTER ? new Vertex(marker.x, marker.y)
                : projectArrowRoot(scene, marker, screen, axis, step);
            if (root == null) continue;
            int face = 2 * ((axis + 2) % 3) + (step > 0 ? 1 : 0);
            Cone cone = projectCone(
                scene,
                marker,
                screen,
                axis,
                step,
                new Vertex(x, y),
                Math.min(1, span / FULL_ARM_LENGTH));
            if (cone != null)
                arms.add(new Arm(axis, x, y, dx, dy, Math.hypot(dx, dy), tip.w(), step, cone, root, face));
        }
        arms.sort((a, b) -> Double.compare(b.tipW, a.tipW));
        return arms;
    }

    private static Vertex projectArrowRoot(WorldViewport scene, Marker marker, ScreenMetrics screen, int axis,
        double step) {
        Vec3 position = marker.position;
        double offset = Math.copySign(marker.cube.half, step);
        ProjectedPoint faceCenter = scene.projectGizmoVertex(
            position.xCoord + (axis == 0 ? offset : 0),
            position.yCoord + (axis == 1 ? offset : 0),
            position.zCoord + (axis == 2 ? offset : 0));
        if (faceCenter == null) return null;
        // Match the screen-space scaling and origin used to draw the cube.
        return new Vertex(
            marker.x + (int) Math
                .round((faceCenter.x() - marker.point.x()) * screen.width / screen.pixelsWide * marker.cube.scale),
            marker.y + (int) Math
                .round((marker.point.y() - faceCenter.y()) * screen.height / screen.pixelsHigh * marker.cube.scale));
    }

    private static Plane plane(WorldViewport scene, Marker marker, ScreenMetrics screen, int normal, double[] steps) {
        double inner = 0.27;
        double outer = 0.51;
        int[] x = new int[4];
        int[] y = new int[4];
        double depth = 0;
        for (int i = 0; i < 4; i++) {
            double a = i == 0 || i == 3 ? inner : outer;
            double b = i < 2 ? inner : outer;
            Vec3 position = marker.position;
            ProjectedPoint point = scene.projectGizmoVertex(
                position.xCoord + (normal == 0 ? 0 : a * steps[0]),
                position.yCoord + (normal == 1 ? 0 : (normal == 0 ? a : b) * steps[1]),
                position.zCoord + (normal == 2 ? 0 : b * steps[2]));
            if (point == null) return null;
            x[i] = screen.logicalX((int) Math.floor(point.x()));
            y[i] = screen.logicalY((int) Math.floor(point.y()));
            depth += point.w();
        }
        int area = (x[2] - x[0]) * (y[3] - y[1]) - (y[2] - y[0]) * (x[3] - x[1]);
        return Math.abs(area) <= MIN_PLANE_AREA ? null : new Plane(x, y, area, normal, depth);
    }

    static int withOpacity(int color, double opacity) {
        return (color & 0xffffff) | ((int) ((color >>> 24) * opacity) << 24);
    }

    private static Vec3 position(Cuboid box, Pivot pivot) {
        if (pivot == Pivot.CENTER) {
            return Vec3.createVectorHelper(
                (box.min.x + box.max.x + 1) / 2.0,
                (box.min.y + box.max.y + 1) / 2.0,
                (box.min.z + box.max.z + 1) / 2.0);
        }
        BlockPos a = box.cornerA;
        BlockPos b = box.cornerB;
        return pivot == Pivot.A
            ? Vec3.createVectorHelper(a.x + (a.x > b.x ? 1 : 0), a.y + (a.y > b.y ? 1 : 0), a.z + (a.z > b.z ? 1 : 0))
            : Vec3
                .createVectorHelper(b.x + (b.x >= a.x ? 1 : 0), b.y + (b.y >= a.y ? 1 : 0), b.z + (b.z >= a.z ? 1 : 0));
    }

    private record Cube(int[] x, int[] y, int hitSize, double half, double scale) {

        boolean visible(int side) {
            int[] face = WorldViewport.FACES[side];
            int a = face[0], b = face[1], c = face[2];
            return (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a]) < 0;
        }
    }

    private record Marker(Pivot pivot, Vec3 position, ProjectedPoint point, int x, int y, Rect bounds, Cube cube,
        int pin) {}

    private record Vertex(int x, int y) {

        double side(Vertex end, int px, int py) {
            return (double) (end.x - x) * (py - y) - (double) (end.y - y) * (px - x);
        }
    }

    private record ConeFace(Vertex a, Vertex b, Vertex c, double shade) {

        boolean contains(int x, int y) {
            return a.side(b, x, y) <= 0 && b.side(c, x, y) <= 0 && c.side(a, x, y) <= 0;
        }
    }

    private record Cone(Vertex base, List<ConeFace> faces) {}

    private record Arm(int axis, int x, int y, double dx, double dy, double length, double tipW, double worldStep,
        Cone cone, Vertex root, int face) {

        double along(double x, double y) {
            return (x * dx + y * dy) / length;
        }

        double axisPosition(double pixels, double pivotW) {
            return TransformGizmo.axisPosition(pixels, pivotW, length, tipW, worldStep);
        }
    }

    static double axisPosition(double pixels, double pivotW, double length, double tipW, double worldStep) {
        double depthChange = tipW - pivotW;
        double scale = length * tipW;
        double divisor = scale - pixels * depthChange;
        double limit = scale * 0.35;
        double numerator = pivotW * worldStep;
        if (divisor >= limit) return pixels * numerator / divisor;

        // Continue along the tangent before perspective becomes singular at the vanishing point.
        double cutoff = (scale - limit) / depthChange;
        double blocksPerPixel = numerator * scale / (limit * limit);
        return cutoff * numerator / limit + (pixels - cutoff) * blocksPerPixel;
    }

    record AxisGuide(Vec3 origin, int axis, int color, float opacity) {}

    private record Drag(int x, int y, Marker marker, Arm arm, int normal, Vec3 start) {}

    private record Rig(Marker marker, List<Arm> arms, List<Plane> planes, List<Ring> rings) {}

    private static final class RingDrag {

        final int axis;
        final Vec3 center;
        final double radius;
        final double startAngle;
        double lastAngle;
        double turned;

        RingDrag(int axis, Vec3 center, double radius, double angle) {
            this.axis = axis;
            this.center = center;
            this.radius = radius;
            startAngle = angle;
            lastAngle = angle;
        }
    }

    /**
     * The wedge a ring drag sweeps from the axis nearest where it was grabbed, in whole quarter turns, so the user sees
     * the exact turn
     * before releasing.
     */
    private Sweep sweep(WorldViewport scene, ScreenMetrics screen) {
        if (ring == null) return null;
        // Java's remainder keeps the sign, so the wedge opens the way the cursor went, at most three quarters.
        int quarters = (int) Math.round(ring.turned / QUARTER) % 4;
        if (quarters == 0) return null;
        int u = (ring.axis + 1) % 3;
        int v = (ring.axis + 2) % 3;
        double[] origin = { ring.center.xCoord, ring.center.yCoord, ring.center.zCoord };
        Vertex center = projectVertex(scene, screen, origin);
        if (center == null) return null;
        // Start on the axis nearest the grab, so both edges of a whole-quarter wedge lie on gizmo axes.
        double start = Math.round(ring.startAngle / QUARTER) * QUARTER;
        int count = Math.abs(quarters) * RING_SEGMENTS / 4;
        Vertex[] arc = new Vertex[count + 1];
        for (int i = 0; i <= count; i++) {
            double angle = start + quarters * QUARTER * i / count;
            arc[i] = projectVertex(scene, screen, ringPoint(origin, u, v, ring.radius, angle));
            if (arc[i] == null) return null;
        }
        double middle = start + quarters * QUARTER / 2;
        Vertex label = projectVertex(scene, screen, ringPoint(origin, u, v, ring.radius * 0.6, middle));
        return label == null ? null : new Sweep(center, arc, label, Math.abs(quarters) * 90 + "°");
    }

    private static double[] ringPoint(double[] origin, int u, int v, double radius, double angle) {
        double[] point = origin.clone();
        point[u] += radius * Math.cos(angle);
        point[v] += radius * Math.sin(angle);
        return point;
    }

    private record Sweep(Vertex center, Vertex[] arc, Vertex label, String text) {

        private static final int FILL = 0x40ffffff;
        private static final int EDGE = 0xd0ffffff;

        void draw(Paint paint) {
            for (int i = 0; i + 1 < arc.length; i++) {
                paint.triangle(center.x, center.y, arc[i].x, arc[i].y, arc[i + 1].x, arc[i + 1].y, FILL);
            }
            Vertex last = arc[arc.length - 1];
            thickLine(paint, center.x, center.y, arc[0].x, arc[0].y, 1.0, EDGE);
            thickLine(paint, center.x, center.y, last.x, last.y, 1.0, EDGE);
            for (int i = 0; i + 1 < arc.length; i++) {
                thickLine(paint, arc[i].x, arc[i].y, arc[i + 1].x, arc[i + 1].y, 1.6, EDGE);
            }
        }

        void drawLabel(Paint paint) {
            int width = paint.measure(text, Face.SMALL) + 10;
            Rect bounds = new Rect(label.x - width / 2, label.y - Paint.LABEL_HEIGHT / 2, width, Paint.LABEL_HEIGHT);
            paint.fill(bounds, 0xc0161616);
            paint.label(text, bounds, 0xffffffff, Face.SMALL, Align.CENTER);
        }
    }

    /**
     * A circle around {@code axis}, sampled at angles that turn right-handed about it, so sweeping the cursor along
     * it reads as a signed turn whichever side the camera sees it from.
     */
    private static Ring projectRing(WorldViewport scene, ScreenMetrics screen, int axis, Vec3 center, double radius,
        double centerW) {
        int u = (axis + 1) % 3;
        int v = (axis + 2) % 3;
        double[] origin = { center.xCoord, center.yCoord, center.zCoord };
        int[] x = new int[RING_SEGMENTS];
        int[] y = new int[RING_SEGMENTS];
        boolean[] near = new boolean[RING_SEGMENTS];
        double area = 0;
        double screenRadius = 0;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double angle = 2 * Math.PI * i / RING_SEGMENTS;
            double[] point = origin.clone();
            point[u] += radius * Math.cos(angle);
            point[v] += radius * Math.sin(angle);
            ProjectedPoint projected = scene.projectGizmoVertex(point[0], point[1], point[2]);
            if (projected == null) return null;
            x[i] = screen.logicalX((int) Math.floor(projected.x()));
            y[i] = screen.logicalY((int) Math.floor(projected.y()));
            // Like Blender, only the arc on the camera's side of the middle shows; a ring seen face-on shows whole.
            near[i] = projected.w() - centerW <= 0.02 * radius;
        }
        int cx = 0, cy = 0;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            cx += x[i];
            cy += y[i];
        }
        cx /= RING_SEGMENTS;
        cy /= RING_SEGMENTS;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            int next = (i + 1) % RING_SEGMENTS;
            area += (double) x[i] * y[next] - (double) x[next] * y[i];
            screenRadius = Math.max(screenRadius, Math.hypot(x[i] - cx, y[i] - cy));
        }
        // How open the ellipse looks, from 0 seen edge-on to 1 seen face-on.
        double fill = screenRadius == 0 ? 0 : Math.abs(area) / 2 / (Math.PI * screenRadius * screenRadius);
        return new Ring(axis, x, y, near, radius, Math.min(1, fill));
    }

    private static Ring pickRing(Rig rig, int x, int y) {
        Ring closest = null;
        double best = RING_HIT_RADIUS;
        for (Ring each : rig.rings) {
            for (int i = 0; i < RING_SEGMENTS; i++) {
                // Only the shown arc can be grabbed; it needs both ends on the camera's side.
                if (!each.near[i] || !each.near[(i + 1) % RING_SEGMENTS]) continue;
                double distance = each.distance(i, x, y);
                if (distance < best) {
                    best = distance;
                    closest = each;
                }
            }
        }
        return closest;
    }

    private record Ring(int axis, int[] x, int[] y, boolean[] near, double radius, double fill) {

        /** The ring angle closest to a screen point. */
        double angle(int px, int py) {
            int nearest = 0;
            double fraction = 0;
            double best = Double.POSITIVE_INFINITY;
            for (int i = 0; i < RING_SEGMENTS; i++) {
                int next = (i + 1) % RING_SEGMENTS;
                double dx = x[next] - x[i];
                double dy = y[next] - y[i];
                double length = dx * dx + dy * dy;
                double t = length == 0 ? 0 : Math.max(0, Math.min(1, ((px - x[i]) * dx + (py - y[i]) * dy) / length));
                double distance = Math.hypot(px - x[i] - t * dx, py - y[i] - t * dy);
                if (distance < best) {
                    best = distance;
                    nearest = i;
                    fraction = t;
                }
            }
            return 2 * Math.PI * (nearest + fraction) / RING_SEGMENTS;
        }

        double distance(int i, int px, int py) {
            int next = (i + 1) % RING_SEGMENTS;
            double dx = x[next] - x[i];
            double dy = y[next] - y[i];
            double length = dx * dx + dy * dy;
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, ((px - x[i]) * dx + (py - y[i]) * dy) / length));
            return Math.hypot(px - x[i] - t * dx, py - y[i] - t * dy);
        }

        void draw(Paint paint, boolean active, BlockTransform axes, boolean dragging) {
            int base = axisColor(axes, axis, active);
            if (dragging && !active) base = withOpacity(base, 0.28);
            // Fade rings seen nearly edge-on, where a drag along them is hard to read.
            int color = withOpacity(base, Math.max(0, Math.min(1, (fill - MIN_RING_FILL) / 0.2)));
            for (int i = 0; i < RING_SEGMENTS; i++) {
                int next = (i + 1) % RING_SEGMENTS;
                if (!near[i] || !near[next]) continue;
                thickLine(paint, x[i], y[i], x[next], y[next], active ? 2.0 : 1.4, color);
            }
        }
    }

    static void thickLine(Paint paint, int x0, int y0, int x1, int y1, double halfWidth, int color) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double length = Math.hypot(dx, dy);
        if (length == 0) return;
        int sx = (int) Math.round(-halfWidth * dy / length);
        int sy = (int) Math.round(halfWidth * dx / length);
        if (sx == 0 && sy == 0) {
            paint.line(x0, y0, x1, y1, color);
            return;
        }
        paint.triangle(x0 + sx, y0 + sy, x0 - sx, y0 - sy, x1 + sx, y1 + sy, color);
        paint.triangle(x0 - sx, y0 - sy, x1 - sx, y1 - sy, x1 + sx, y1 + sy, color);
    }

    private record Handle(Arm arm, int normal) {}

    private record Plane(int[] x, int[] y, int area, int normal, double depth) {

        boolean contains(int px, int py) {
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                int side = (x[next] - x[i]) * (py - y[i]) - (y[next] - y[i]) * (px - x[i]);
                if (side != 0 && (side < 0) != (area < 0)) return false;
            }
            return true;
        }

        double opacity() {
            return Math.min(1, (double) (Math.abs(area) - MIN_PLANE_AREA) / (FULL_PLANE_AREA - MIN_PLANE_AREA));
        }

        void draw(Paint paint, int color) {
            int tint = withOpacity(color, 0.72 * opacity());
            paint.triangle(x[0], y[0], x[1], y[1], x[2], y[2], tint);
            paint.triangle(x[0], y[0], x[2], y[2], x[3], y[3], tint);
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                paint.line(x[i], y[i], x[next], y[next], color);
            }
        }
    }
}
