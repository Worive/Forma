package com.worive.forma.client.ui.workspace;

import java.util.function.BiConsumer;
import java.util.function.DoubleSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Theme;

/** Orientation cube that mirrors the camera; clicking a face turns the camera to look along that world direction. */
final class ViewCube extends Widget {

    static final int SIZE = 56;
    private static final int RADIUS = 15;

    /** Minecraft axes: north -Z, south +Z, east +X, west -X. Yaw/pitch is the look direction for each click. */
    enum Side {

        NORTH("N", 0, 0, -1, 180, 0, 0xFF4070C0),
        SOUTH("S", 0, 0, 1, 0, 0, 0xFF4070C0),
        EAST("E", 1, 0, 0, -90, 0, 0xFFB04040),
        WEST("W", -1, 0, 0, 90, 0, 0xFFB04040),
        UP("Up", 0, 1, 0, Float.NaN, 90, 0xFF4F9F4F),
        DOWN("Dn", 0, -1, 0, Float.NaN, -90, 0xFF4F9F4F);

        final String label;
        final int nx;
        final int ny;
        final int nz;
        final float yaw;
        final float pitch;
        final int color;

        Side(String label, int nx, int ny, int nz, float yaw, float pitch, int color) {
            this.label = label;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.yaw = yaw;
            this.pitch = pitch;
            this.color = color;
        }
    }

    private final DoubleSupplier yaw;
    private final DoubleSupplier pitch;
    private final BiConsumer<Float, Float> look;

    ViewCube(DoubleSupplier yaw, DoubleSupplier pitch, BiConsumer<Float, Float> look) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.look = look;
    }

    /** Screen-space corners (x0,y0..x3,y3) of a face, plus its facing (negative = toward the viewer). */
    private double[] project(Side side, double[] out) {
        double y = Math.toRadians(yaw.getAsDouble());
        double p = Math.toRadians(pitch.getAsDouble());
        // Camera basis, matching EditorCamera.Basis: forward, right, up = right x forward.
        double[] f = { -Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p) };
        double[] r = { -Math.cos(y), 0, -Math.sin(y) };
        double[] u = { r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0] };
        // Two axes spanning the face.
        int[] n = { side.nx, side.ny, side.nz };
        int a = n[0] != 0 ? 1 : 0;
        int b = n[2] != 0 ? 1 : 2;
        if (n[1] != 0) {
            a = 0;
            b = 2;
        }
        int[][] corner = { { -1, -1 }, { 1, -1 }, { 1, 1 }, { -1, 1 } };
        for (int i = 0; i < 4; i++) {
            double[] v = new double[3];
            for (int k = 0; k < 3; k++) v[k] = n[k];
            v[a] = corner[i][0];
            v[b] = corner[i][1];
            out[i * 2] = bounds.x + SIZE / 2.0 + RADIUS * (v[0] * r[0] + v[1] * r[1] + v[2] * r[2]);
            out[i * 2 + 1] = bounds.y + SIZE / 2.0 - RADIUS * (v[0] * u[0] + v[1] * u[1] + v[2] * u[2]);
        }
        return new double[] { n[0] * f[0] + n[1] * f[1] + n[2] * f[2] };
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, 0xEB181818, Theme.LINE);
        double[] q = new double[8];
        for (Side side : Side.values()) {
            double facing = project(side, q)[0];
            if (facing >= 0) continue; // back face; the front faces of a convex cube never overlap
            int shade = (int) (255 * (0.55 + 0.45 * -facing));
            int color = 0xFF000000 | (channel(side.color >> 16, shade) << 16)
                | (channel(side.color >> 8, shade) << 8)
                | channel(side.color, shade);
            int[] p = new int[8];
            for (int i = 0; i < 8; i++) p[i] = (int) Math.round(q[i]);
            paint.triangle(p[0], p[1], p[2], p[3], p[4], p[5], color);
            paint.triangle(p[0], p[1], p[4], p[5], p[6], p[7], color);
            for (int i = 0; i < 4; i++)
                paint.line(p[i * 2], p[i * 2 + 1], p[(i * 2 + 2) % 8], p[(i * 2 + 3) % 8], 0xFF101010);
            if (facing < -0.35) {
                int cx = (p[0] + p[4]) / 2;
                int cy = (p[1] + p[5]) / 2;
                paint.label(side.label, new Rect(cx - 10, cy - 6, 20, 12), Theme.ON_ACCENT, Face.SMALL, Align.CENTER);
            }
        }
    }

    private static int channel(int value, int shade) {
        return (value & 0xFF) * shade / 255;
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0) return true;
        double[] q = new double[8];
        for (Side side : Side.values()) {
            if (project(side, q)[0] >= 0 || !inside(q, x, y)) continue;
            look.accept(Float.isNaN(side.yaw) ? (float) yaw.getAsDouble() : side.yaw, side.pitch);
            break;
        }
        return false;
    }

    /** Point in convex quad, any winding. */
    private static boolean inside(double[] q, int x, int y) {
        boolean positive = false;
        boolean negative = false;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double cross = (q[j * 2] - q[i * 2]) * (y - q[i * 2 + 1]) - (q[j * 2 + 1] - q[i * 2 + 1]) * (x - q[i * 2]);
            positive |= cross > 0;
            negative |= cross < 0;
        }
        return !(positive && negative);
    }
}
