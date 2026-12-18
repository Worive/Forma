package com.worive.forma.client.viewport;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Resolves the painted gizmo targets for the client mouse driver. */
public final class PathTargets {

    private PathTargets() {}

    public static void assertTopPick(WorldViewport scene, BlockPos block) {
        ProjectedPoint p = scene.projectPoint(block.x + 0.5, block.y + 1, block.z + 0.5);
        if (p == null) throw new AssertionError("Clipped top face at " + block);
        var hit = scene.traceBlock((int) Math.floor(p.x()), (int) Math.floor(p.y()));
        if (hit == null || hit.blockX != block.x || hit.blockY != block.y || hit.blockZ != block.z || hit.sideHit != 1)
            throw new AssertionError("Expected top of " + block + ", got " + hit);
    }

    public static BlockPos pickCenter(WorldViewport scene) {
        var hit = scene.centerHit();
        if (hit == null) return null;
        return new BlockPos(
            (int) Math.floor(hit.xCoord),
            (int) Math.floor(hit.yCoord - 0.0001),
            (int) Math.floor(hit.zCoord));
    }

    public static Rect pin(WorldViewport scene, ScreenMetrics screen, BlockPos pin) {
        return point(scene, screen, pin.x + 0.5, pin.y + 0.5, pin.z + 0.5);
    }

    public static Rect point(WorldViewport scene, ScreenMetrics screen, double x, double y, double z) {
        ProjectedPoint point = scene.projectPoint(x, y, z);
        if (point == null) return null;
        return around(screen.logicalX((int) Math.floor(point.x())), screen.logicalY((int) Math.floor(point.y())));
    }

    public static Rect ring(WorldViewport scene, ScreenMetrics screen, Rect panel, Cuboid box, int degrees) {
        double x = (box.min.x + box.max.x + 1) * 0.5;
        double y = (box.min.y + box.max.y + 1) * 0.5;
        double z = (box.min.z + box.max.z + 1) * 0.5;
        double radius = TransformGizmo.rigSize(scene, scene.projectGizmoVertex(x, y, z), screen, panel)
            * TransformGizmo.RING_SCALE;
        double angle = Math.toRadians(degrees);
        return point(scene, screen, x + radius * Math.sin(angle), y, z + radius * Math.cos(angle));
    }

    public static int ringDegrees(WorldViewport scene) {
        return scene.ringPreview == null ? 0 : scene.ringPreview.degrees();
    }

    public static Rect incoming(WorldViewport scene, ScreenMetrics screen, Rect panel, EditorState state, int extend) {
        for (PathCurveHandles.Handle handle : PathCurveHandles
            .project(scene, state.pathPoints, state.focusedPin, state.path.closed(), screen, panel)) {
            if (handle.incoming()) {
                return around(
                    handle.x() + (int) Math.round(handle.dx() * extend),
                    handle.y() + (int) Math.round(handle.dy() * extend));
            }
        }
        return null;
    }

    private static Rect around(int x, int y) {
        return new Rect(x - 3, y - 3, 6, 6);
    }
}
