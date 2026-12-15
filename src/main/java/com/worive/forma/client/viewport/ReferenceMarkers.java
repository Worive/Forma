package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.List;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPos;

/** Fixed-size marks at projected reference points. Names use the workspace's normal hover tooltip. */
final class ReferenceMarkers {

    enum Kind {

        MIRROR("Mirror center"),
        START("Gradient start"),
        END("Gradient end"),
        AXIS("Rotation axis"),
        SHAPE("Shape anchor"),
        PASTE("Paste anchor"),
        CENTER("Selection center"),
        TARGET("Pinned target");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    private static final int INK = 0xFF000000 | WorldViewport.PENDING_EDGE;
    private static final int KEY = 0xFF000000 | WorldViewport.EDGE_SHADOW;
    private final WorldViewport scene;
    private final ScreenMetrics screen;
    private final Rect panel;
    private final List<Pin> pins = new ArrayList<>();

    record Pin(Kind kind, int x, int y) {

        boolean overlaps(Pin other) {
            return distanceSquared(other.x, other.y) < 8 * 8;
        }

        int distanceSquared(int px, int py) {
            int dx = x - px, dy = y - py;
            return dx * dx + dy * dy;
        }
    }

    ReferenceMarkers(WorldViewport scene, ScreenMetrics screen, Rect panel) {
        this.scene = scene;
        this.screen = screen;
        this.panel = panel;
    }

    void block(Kind kind, BlockPos pos) {
        if (pos != null) mark(kind, pos.x + 0.5, pos.y + 0.5, pos.z + 0.5);
    }

    void mark(Kind kind, double x, double y, double z) {
        ProjectedPoint point = scene.projectPoint(x, y, z);
        if (point == null) return;
        int px = screen.logicalX((int) Math.floor(point.x()));
        int py = screen.logicalY((int) Math.floor(point.y()));
        if (panel.contains(px, py)) pins.add(new Pin(kind, px, py));
    }

    String draw(Paint paint, int mouseX, int mouseY, boolean interactive) {
        for (int i = 0; i < pins.size(); i++) {
            Pin pin = pins.get(i);
            // Give the mirror symbol priority when it shares a point with an endpoint.
            if (covered(pin, i)) continue;
            int x = pin.x, y = pin.y;
            switch (pin.kind) {
                case MIRROR -> mirror(paint, x, y);
                case START, END -> endpoint(paint, pin);
                case AXIS, SHAPE -> brackets(paint, x, y);
                case PASTE, CENTER, TARGET -> {
                    diamond(paint, x, y, 7, KEY);
                    diamond(paint, x, y, 5, INK);
                    diamond(paint, x, y, 2, KEY);
                }
            }
        }
        return interactive ? tooltip(pins, mouseX, mouseY) : "";
    }

    private boolean covered(Pin pin, int index) {
        for (int i = 0; i < index; i++) {
            if (pins.get(i)
                .overlaps(pin)) return true;
        }
        return false;
    }

    static String tooltip(List<Pin> pins, int x, int y) {
        Pin nearest = null;
        int best = Integer.MAX_VALUE;
        for (Pin pin : pins) {
            int distance = pin.distanceSquared(x, y);
            int radius = pin.kind == Kind.AXIS || pin.kind == Kind.SHAPE ? 14 : 10;
            if (distance <= radius * radius && distance < best) {
                best = distance;
                nearest = pin;
            }
        }
        if (nearest == null) return "";
        String text = "";
        for (Pin pin : pins) {
            if (pin.overlaps(nearest)) text = text.isEmpty() ? pin.kind.label : text + " · " + pin.kind.label;
        }
        return text;
    }

    private static void diamond(Paint paint, int x, int y, int r, int color) {
        paint.triangle(x - r, y, x, y - r, x + r, y, color);
        paint.triangle(x - r, y, x, y + r, x + r, y, color);
    }

    private static void mirror(Paint paint, int x, int y) {
        diamond(paint, x, y, 10, KEY);
        diamond(paint, x, y, 8, INK);
        paint.fill(new Rect(x - 2, y - 10, 4, 21), KEY);
        paint.fill(new Rect(x, y - 9, 1, 19), INK);
    }

    private void endpoint(Paint paint, Pin pin) {
        int x = pin.x, y = pin.y;
        paint.roundedFill(new Rect(x - 6, y - 6, 12, 12), 6, KEY);
        paint.roundedFill(new Rect(x - 4, y - 4, 8, 8), 4, INK);
        if (pin.kind != Kind.START) return;
        paint.roundedFill(new Rect(x - 2, y - 2, 4, 4), 2, KEY);
        for (Pin end : pins) {
            if (end.kind != Kind.END) continue;
            double length = Math.hypot(end.x - x, end.y - y);
            if (length < 32) return;
            double dx = (end.x - x) / length, dy = (end.y - y) / length;
            arrow(paint, x, y, dx, dy, 6, KEY);
            arrow(paint, x, y, dx, dy, 3, INK);
        }
    }

    private static void arrow(Paint paint, int x, int y, double dx, double dy, int size, int color) {
        int baseX = x + (int) Math.round(dx * 9), baseY = y + (int) Math.round(dy * 9);
        int sx = (int) Math.round(dx * size), sy = (int) Math.round(dy * size);
        paint.triangle(baseX - sy, baseY + sx, baseX + sy, baseY - sx, baseX + sx, baseY + sy, color);
    }

    /** Leave the center cube and axis arms visible. */
    private static void brackets(Paint paint, int x, int y) {
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                int left = x + sx * 12, top = y + sy * 12;
                int startX = Math.min(left, left - sx * 5), startY = Math.min(top, top - sy * 5);
                paint.fill(new Rect(startX - 1, top - 1, 8, 3), KEY);
                paint.fill(new Rect(left - 1, startY - 1, 3, 8), KEY);
                paint.fill(new Rect(startX, top, 6, 1), INK);
                paint.fill(new Rect(left, startY, 1, 6), INK);
            }
        }
    }
}
