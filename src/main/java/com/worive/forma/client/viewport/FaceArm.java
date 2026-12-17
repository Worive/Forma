package com.worive.forma.client.viewport;

/** A projected face normal with a fixed reach in logical screen pixels. */
record FaceArm(int x, int y, int tipX, int tipY) {

    private static final int REACH = 60;

    static FaceArm project(int x, int y, double dx, double dy, int sign) {
        double scale = sign * REACH / Math.hypot(dx, dy);
        return new FaceArm(x, y, x + (int) Math.round(dx * scale), y + (int) Math.round(dy * scale));
    }

    double distance(int mx, int my) {
        double dx = tipX - x, dy = tipY - y;
        double t = Math.max(0, Math.min(1, ((mx - x) * dx + (my - y) * dy) / (dx * dx + dy * dy)));
        double d = Math.hypot(mx - x - t * dx, my - y - t * dy);
        return d <= (t >= 0.60 ? 12 : 5) ? d : Double.POSITIVE_INFINITY;
    }
}
