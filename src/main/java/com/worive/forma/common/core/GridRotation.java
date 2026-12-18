package com.worive.forma.common.core;

/** Residual X, Y, Z rotations after the nearest cardinal orientation has been factored out. */
public record GridRotation(Angle x, Angle y, Angle z) {

    static final GridRotation NONE = new GridRotation(0, 0, 0);

    public GridRotation(int x, int y, int z) {
        this(new Angle(x), new Angle(y), new Angle(z));
    }

    /** Fixed precision keeps composed rotations stable across preview, network and saved designs. */
    public record Angle(int micros, double sine, double cosine, double tangent) {

        private Angle(int micros) {
            this(micros, Math.toRadians(micros / 1_000_000.0));
        }

        private Angle(int micros, double radians) {
            this(micros, StrictMath.sin(radians), StrictMath.cos(radians), StrictMath.tan(radians / 2));
            if (Math.abs((long) micros) > 90_000_000) throw new IllegalArgumentException("Invalid residual rotation");
        }

        void rotate(double[] p, int axis) {
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            double a = p[u], b = p[v];
            p[u] = cosine * a - sine * b;
            p[v] = sine * a + cosine * b;
        }

        // Three integer shears are bijective, even where rounding a rotated point would merge two blocks.
        void shear(int[] p, int[] center, int axis, int sign) {
            if (micros == 0) return;
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            // Stagger the half-step thresholds so small turns can move a row by one cell, not just pairs.
            // Inversion undoes the last shear first, including its rounding bias.
            p[u] -= sign * (int) Math.round(tangent * (p[v] - center[v] * 0.5) + sign * 0.25);
            p[v] += sign * (int) Math.round(sine * (p[u] - center[u] * 0.5));
            p[u] -= sign * (int) Math.round(tangent * (p[v] - center[v] * 0.5) - sign * 0.25);
        }
    }

    void rotate(double[] p) {
        x.rotate(p, 0);
        y.rotate(p, 1);
        z.rotate(p, 2);
    }

    void apply(int[] p, int[] center, boolean inverse) {
        int sign = inverse ? -1 : 1;
        if (inverse) {
            z.shear(p, center, 2, sign);
            y.shear(p, center, 1, sign);
            x.shear(p, center, 0, sign);
        } else {
            x.shear(p, center, 0, sign);
            y.shear(p, center, 1, sign);
            z.shear(p, center, 2, sign);
        }
    }

    Cuboid bounds(Cuboid box, int[] center) {
        int[] low = { box.min.x, box.min.y, box.min.z };
        int[] high = { box.max.x, box.max.y, box.max.z };
        Angle[] angles = { x, y, z };
        for (int axis = 0; axis < 3; axis++) {
            Angle angle = angles[axis];
            if (angle.micros == 0) continue;
            // Each planar turn is monotone along each input axis for |angle| <= 90°.
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            int[] a = low.clone(), b = high.clone();
            for (int i = 0; i < 4; i++) {
                int[] p = a.clone();
                if ((i & 1) != 0) p[u] = b[u];
                if ((i & 2) != 0) p[v] = b[v];
                angle.shear(p, center, axis, 1);
                low[u] = i == 0 ? p[u] : Math.min(low[u], p[u]);
                low[v] = i == 0 ? p[v] : Math.min(low[v], p[v]);
                high[u] = i == 0 ? p[u] : Math.max(high[u], p[u]);
                high[v] = i == 0 ? p[v] : Math.max(high[v], p[v]);
            }
        }
        return new Cuboid(low[0], low[1], low[2], high[0], high[1], high[2]);
    }

    /** Compose in world space, then factor the matrix into cardinal block facings and a small grid rotation. */
    BlockTransform compose(BlockTransform turn, int axis, int degrees, boolean mirror) {
        double[][] columns = { { 1, 0, 0 }, { 0, 1, 0 }, { 0, 0, 1 } };
        double radians = Math.toRadians(degrees);
        for (double[] column : columns) {
            rotate(column);
            if (mirror) column[axis] *= -1;
            else {
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                double a = column[u], b = column[v];
                column[u] = Math.cos(radians) * a - Math.sin(radians) * b;
                column[v] = Math.sin(radians) * a + Math.cos(radians) * b;
            }
        }
        // Maximize the trace of the remaining rotation over the 24 possible orientations.
        int[] axes = { turn.x(), turn.y(), turn.z() };
        double best = Double.NEGATIVE_INFINITY;
        int[] order = new int[3];
        for (int i = 0; i < 3; i++) {
            for (int step : new int[] { 1, -1 }) {
                int j = (i + step + 3) % 3, k = (i - step + 3) % 3;
                for (int a : new int[] { 1, -1 }) for (int b : new int[] { 1, -1 }) {
                    int c = (mirror ? -step : step) * a * b;
                    double score = a * columns[i][0] + b * columns[j][1] + c * columns[k][2];
                    if (score <= best + 1e-12) continue;
                    best = score;
                    order[0] = a * (i + 1);
                    order[1] = b * (j + 1);
                    order[2] = c * (k + 1);
                }
            }
        }
        double[][] residual = new double[3][3];
        int[] facing = new int[3];
        for (int i = 0; i < 3; i++) {
            int from = Math.abs(order[i]) - 1, sign = Integer.signum(order[i]);
            facing[i] = sign * axes[from];
            for (int j = 0; j < 3; j++) residual[i][j] = sign * columns[from][j];
        }
        int rx = micros(residual[1][2], residual[2][2]);
        int ry = micros(-residual[0][2], Math.hypot(residual[0][0], residual[0][1]));
        int rz = micros(residual[0][1], residual[0][0]);
        return new BlockTransform(facing[0], facing[1], facing[2], new GridRotation(rx, ry, rz));
    }

    private static int micros(double y, double x) {
        return (int) Math.round(Math.toDegrees(Math.atan2(y, x)) * 1_000_000);
    }
}
