package com.worive.forma.client.viewport;

import java.util.List;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.PathPin;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPath.Point;
import com.worive.forma.common.core.BlockPos;

/** Offers one insertion handle under the cursor, along the actual curve between existing pins. */
final class PathSegments {

    private static final int HIT_RADIUS = 7;

    private List<PathPin> pins;
    private BlockPath path;
    private List<Point> line;

    interface Projector {

        ProjectedPoint project(double x, double y, double z);
    }

    record Target(int index, double fraction, BlockPos pos, int x, int y) {

        void draw(Paint paint) {
            paint.roundedFill(new Rect(x - 9, y - 9, 19, 19), 9, 0xf5101c25);
            int color = 0xff000000 | WorldViewport.PENDING_EDGE;
            paint.fill(new Rect(x - 5, y - 1, 11, 3), color);
            paint.fill(new Rect(x - 1, y - 5, 3, 11), color);
            TransformGizmo.label(paint, x, y, "Insert pin");
        }
    }

    Target pick(EditorState state, Projector projector, ScreenMetrics screen, int x, int y, int height) {
        if (state.pathPoints.size() < 2) return null;
        if (pins != state.pathPoints || !state.path.equals(path)) {
            pins = state.pathPoints;
            path = state.path;
            line = path.centerline(state.pathGeometry());
        }

        Target best = null;
        double distance = HIT_RADIUS * HIT_RADIUS;
        double depth = Double.POSITIVE_INFINITY;
        ProjectedPoint previous = null;
        for (int i = 0; i < line.size(); i++) {
            Point b = line.get(i);
            ProjectedPoint p = previous;
            ProjectedPoint q = previous = projector.project(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5);
            if (p == null || q == null || b.fraction() == 0) continue;
            double px = p.x() * screen.width / screen.pixelsWide;
            double py = screen.height - p.y() * screen.height / screen.pixelsHigh;
            double dx = (q.x() - p.x()) * screen.width / screen.pixelsWide;
            double dy = (p.y() - q.y()) * screen.height / screen.pixelsHigh;
            double lengthSquared = dx * dx + dy * dy;
            if (lengthSquared < 1e-8) continue;
            double u = Math.max(0, Math.min(1, ((x - px) * dx + (y - py) * dy) / lengthSquared));
            double cx = px + u * dx, cy = py + u * dy;
            double d = (cx - x) * (cx - x) + (cy - y) * (cy - y);
            double z = p.depth() + u * (q.depth() - p.depth());
            if (d > distance || d == distance && z >= depth) continue;
            // Undo perspective before interpolating the pin coordinates and the span's material/radius blend.
            double t = u * p.w() / ((1 - u) * q.w() + u * p.w());
            Point a = line.get(i - 1);
            BlockPos pos = new BlockPos(
                (int) Math.round(a.x() + t * (b.x() - a.x())),
                (int) Math.round(a.y() + t * (b.y() - a.y())),
                (int) Math.round(a.z() + t * (b.z() - a.z())));
            if (pos.y < 0 || pos.y >= height) continue;
            double start = a.endPin() == b.endPin() ? a.fraction() : 0;
            double fraction = start + t * (b.fraction() - start);
            best = new Target(b.endPin(), fraction, pos, (int) Math.round(cx), (int) Math.round(cy));
            depth = z;
            distance = d;
        }
        if (best != null) {
            for (PathPin pin : pins) if (pin.pos()
                .equals(best.pos)) return null;
        }
        return best;
    }
}
