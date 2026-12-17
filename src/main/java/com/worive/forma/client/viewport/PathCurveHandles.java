package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.List;

import com.worive.forma.client.editor.EditorState.PathPin;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPath.Tangent;
import com.worive.forma.common.core.BlockPos;

/** Adjusts each side of the focused pin's tangent along its projected direction. */
final class PathCurveHandles {

    private static final int GAP = 24;
    private static final int HIT_RADIUS = 9;
    private static final int TEAL = 0xff000000 | WorldViewport.PENDING_EDGE;
    private static final int KEY = 0xff000000 | WorldViewport.EDGE_SHADOW;

    private PathCurveHandles() {}

    static List<Handle> project(WorldViewport scene, List<PathPin> pins, int focused, boolean closed,
        ScreenMetrics screen, Rect panel) {
        int last = pins.size() - 1;
        if (last < 1 || focused < 0 || focused > last) return List.of();
        PathPin pin = pins.get(focused);
        BlockPos pos = pin.pos();
        BlockPos before = pins.get(focused == 0 ? closed ? last : 0 : focused - 1)
            .pos();
        BlockPos after = pins.get(focused == last ? closed ? 0 : last : focused + 1)
            .pos();
        if (before.equals(after)) return List.of();
        double x = pos.x + 0.5;
        double y = pos.y + 0.5;
        double z = pos.z + 0.5;
        ProjectedPoint pivot = scene.projectPoint(x, y, z);
        if (pivot == null) return List.of();
        int px = screen.logicalX((int) Math.floor(pivot.x()));
        int py = screen.logicalY((int) Math.floor(pivot.y()));
        if (!panel.contains(px, py)) return List.of();

        Tangent tangent = BlockPath.tangent(before, after);
        double extent = Math.max(Math.abs(tangent.x()), Math.max(Math.abs(tangent.y()), Math.abs(tangent.z())));
        // A short probe stays in front of the camera even on very long tangents.
        double probe = Math.min(1.0 / 3, pivot.w() / (4 * extent));
        ProjectedPoint tip = scene
            .projectGizmoVertex(x + tangent.x() * probe, y + tangent.y() * probe, z + tangent.z() * probe);
        if (tip == null) return List.of();
        double perspective = tip.w() / (3 * probe * pivot.w());
        double dx = (tip.x() - pivot.x()) * screen.width / screen.pixelsWide * perspective;
        double dy = (pivot.y() - tip.y()) * screen.height / screen.pixelsHigh * perspective;
        double length = Math.hypot(dx, dy);
        // Short and end-on tangents still need enough room for both handles and the pin's cube.
        double ux = length < 1 ? 1 : dx / length;
        double uy = length < 1 ? 0 : dy / length;
        double travel = Math.max(20, Math.min(96, length));
        List<Handle> handles = new ArrayList<>(2);
        if (closed || focused > 0) handles.add(new Handle(true, pin.incoming(), px, py, -ux, -uy, travel));
        if (closed || focused < last) handles.add(new Handle(false, pin.outgoing(), px, py, ux, uy, travel));
        return handles;
    }

    static Handle pick(List<Handle> handles, int x, int y) {
        for (Handle handle : handles) {
            if (Math.hypot(x - handle.x(), y - handle.y()) <= HIT_RADIUS) return handle;
        }
        return null;
    }

    record Drag(Handle handle, int x, int y) {

        int strength(int mouseX, int mouseY) {
            double change = ((mouseX - x) * handle.dx + (mouseY - y) * handle.dy) / handle.travel;
            long strength = Math.round(handle.strength + change * BlockPath.DEFAULT_STRENGTH);
            return (int) Math.max(0, Math.min(BlockPath.MAX_STRENGTH, strength));
        }
    }

    record Handle(boolean incoming, int strength, int pinX, int pinY, double dx, double dy, double travel) {

        private double distance() {
            return GAP + travel * strength / BlockPath.DEFAULT_STRENGTH;
        }

        int x() {
            return pinX + (int) Math.round(dx * distance());
        }

        int y() {
            return pinY + (int) Math.round(dy * distance());
        }

        void draw(Paint paint, boolean active) {
            int x = x();
            int y = y();
            int color = active ? TEAL : 0xcc000000 | WorldViewport.PENDING_EDGE;
            // Start the stem outside the cube so it cannot wash out the marker.
            int fromX = pinX + (int) Math.round(dx * 14);
            int fromY = pinY + (int) Math.round(dy * 14);
            TransformGizmo.thickLine(paint, fromX, fromY, x, y, 1, KEY);
            paint.line(fromX, fromY, x, y, color);
            diamond(paint, x, y, 8, KEY);
            diamond(paint, x, y, 6, color);
            diamond(paint, x, y, 3, active ? TEAL : KEY);
        }

        void drawLabel(Paint paint) {
            String text = (incoming ? "In " : "Out ") + strength + "%";
            int width = paint.measure(text, Face.SMALL) + 10;
            Rect bounds = new Rect(x() - width / 2, y() - 25, width, Paint.LABEL_HEIGHT);
            paint.fill(bounds, 0xd9101c25);
            paint.label(text, bounds, TEAL, Face.SMALL, Align.CENTER);
        }
    }

    private static void diamond(Paint paint, int x, int y, int radius, int color) {
        paint.triangle(x - radius, y, x + radius, y, x, y - radius, color);
        paint.triangle(x - radius, y, x + radius, y, x, y + radius, color);
    }
}
