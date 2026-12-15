package com.worive.forma.common.core;

/**
 * Any combination of quarter turns and mirrors, applied about the middle of a span. Each component names the old axis
 * (1 = X, 2 = Y, 3 = Z) that becomes this new axis, negative when it is reversed. Turns of a span with sides of
 * different parity land half a block off center, rounded the same way every time.
 */
public record BlockTransform(int x, int y, int z) {

    public static final BlockTransform NONE = new BlockTransform(1, 2, 3);

    /** Forge side numbering: down, up, north, south, west, east. */
    private static final int[][] SIDES = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };

    public BlockTransform {
        int seen = 1 << Math.abs(x) | 1 << Math.abs(y) | 1 << Math.abs(z);
        if (seen != 0b1110) throw new IllegalArgumentException("Not an axis permutation: " + x + ", " + y + ", " + z);
    }

    public boolean identity() {
        return equals(NONE);
    }

    /**
     * A further quarter turn about the world axis 0 (X), 1 (Y), or 2 (Z), clockwise as seen looking along that axis
     * toward its positive end when {@code sign} is positive, or toward its negative end otherwise.
     */
    public BlockTransform rotated(int axis, int sign) {
        int b = (axis + 1) % 3;
        int c = (axis + 2) % 3;
        BlockTransform result = this;
        // A right-handed quarter turn about +axis takes b to c and c to −b; about −axis it is three of them.
        for (int i = 0; i < (sign > 0 ? 1 : 3); i++) {
            int[] axes = result.components();
            int[] turned = axes.clone();
            turned[c] = axes[b];
            turned[b] = -axes[c];
            result = new BlockTransform(turned[0], turned[1], turned[2]);
        }
        return result;
    }

    /** A further mirror across the world axis 0 (X), 1 (Y), or 2 (Z). */
    public BlockTransform mirrored(int axis) {
        int[] axes = components();
        axes[axis] = -axes[axis];
        return new BlockTransform(axes[0], axes[1], axes[2]);
    }

    /** Whether the result is a mirror image, which swaps left- and right-handed details such as door hinges. */
    public boolean flipsHand() {
        int[] axes = components();
        int inversions = 0;
        for (int i = 0; i < 3; i++) {
            for (int j = i + 1; j < 3; j++) if (Math.abs(axes[i]) > Math.abs(axes[j])) inversions++;
        }
        int negatives = (x < 0 ? 1 : 0) + (y < 0 ? 1 : 0) + (z < 0 ? 1 : 0);
        return (inversions + negatives) % 2 == 1;
    }

    /** Where a vector points afterwards. */
    public int[] apply(int[] vector) {
        int[] axes = components();
        int[] result = new int[3];
        for (int i = 0; i < 3; i++) result[i] = Integer.signum(axes[i]) * vector[Math.abs(axes[i]) - 1];
        return result;
    }

    /** Where a vector of any length points afterwards. */
    public double[] apply(double[] vector) {
        int[] axes = components();
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) result[i] = Integer.signum(axes[i]) * vector[Math.abs(axes[i]) - 1];
        return result;
    }

    /**
     * Where a point inside {@code span}, such as an entity's position, lands: with its cell, at the same spot within.
     */
    public double[] apply(double[] point, Cuboid span) {
        BlockPos cell = new BlockPos(
            (int) Math.floor(point[0]),
            (int) Math.floor(point[1]),
            (int) Math.floor(point[2]));
        BlockPos landed = apply(cell, span);
        double[] within = apply(
            new double[] { point[0] - cell.x - 0.5, point[1] - cell.y - 0.5, point[2] - cell.z - 0.5 });
        return new double[] { landed.x + 0.5 + within[0], landed.y + 0.5 + within[1], landed.z + 0.5 + within[2] };
    }

    /**
     * An entity yaw in degrees (0 faces south, 90 west) afterwards, or NaN when a turn about X or Z points the
     * entity straight up or down.
     */
    public float yaw(float yaw) {
        double radians = Math.toRadians(yaw);
        double[] look = apply(new double[] { -Math.sin(radians), 0, Math.cos(radians) });
        if (Math.abs(look[0]) < 1e-6 && Math.abs(look[2]) < 1e-6) return Float.NaN;
        return (float) Math.toDegrees(Math.atan2(-look[0], look[2]));
    }

    /** Where a Forge side from 0 (down) to 5 (east) faces afterwards. */
    public int side(int side) {
        int[] turned = apply(SIDES[side]);
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i][0] == turned[0] && SIDES[i][1] == turned[1] && SIDES[i][2] == turned[2]) return i;
        }
        throw new IllegalStateException();
    }

    /** Where a cell of {@code span} lands. */
    public BlockPos apply(BlockPos pos, Cuboid span) {
        int[] min = { span.min.x, span.min.y, span.min.z };
        int[] max = { span.max.x, span.max.y, span.max.z };
        int[] p = { pos.x, pos.y, pos.z };
        // Doubled offsets from the span's middle stay whole for spans of any parity.
        int[] doubled = new int[3];
        for (int i = 0; i < 3; i++) doubled[i] = 2 * p[i] - min[i] - max[i];
        int[] turned = apply(doubled);
        int[] landed = landedMin(min, max);
        int[] size = landedSize(min, max);
        return new BlockPos(
            (turned[0] + 2 * landed[0] + size[0] - 1) / 2,
            (turned[1] + 2 * landed[1] + size[1] - 1) / 2,
            (turned[2] + 2 * landed[2] + size[2] - 1) / 2);
    }

    /** The cell of {@code span} that lands on {@code pos}. */
    public BlockPos source(BlockPos pos, Cuboid span) {
        int[] min = { span.min.x, span.min.y, span.min.z };
        int[] max = { span.max.x, span.max.y, span.max.z };
        int[] landed = landedMin(min, max);
        int[] size = landedSize(min, max);
        int[] p = { pos.x, pos.y, pos.z };
        int[] axes = components();
        int[] doubled = new int[3];
        for (int i = 0; i < 3; i++) {
            doubled[Math.abs(axes[i]) - 1] = Integer.signum(axes[i]) * (2 * p[i] - 2 * landed[i] - size[i] + 1);
        }
        return new BlockPos(
            (doubled[0] + min[0] + max[0]) / 2,
            (doubled[1] + min[1] + max[1]) / 2,
            (doubled[2] + min[2] + max[2]) / 2);
    }

    /** Where a box inside {@code span} lands. */
    public Cuboid apply(Cuboid box, Cuboid span) {
        return new Cuboid(apply(box.min, span), apply(box.max, span));
    }

    /** Where each old axis ends up, such as "X → −Z · Y → Y · Z → X". */
    public String describe() {
        String[] names = { "X", "Y", "Z" };
        int[] axes = components();
        StringBuilder text = new StringBuilder();
        for (int old = 0; old < 3; old++) {
            for (int now = 0; now < 3; now++) {
                if (Math.abs(axes[now]) != old + 1) continue;
                if (text.length() > 0) text.append(" · ");
                text.append(names[old])
                    .append(" → ")
                    .append(axes[now] < 0 ? "−" : "")
                    .append(names[now]);
            }
        }
        return text.toString();
    }

    private int[] components() {
        return new int[] { x, y, z };
    }

    private int[] landedSize(int[] min, int[] max) {
        int[] axes = components();
        int[] size = new int[3];
        for (int i = 0; i < 3; i++) {
            int from = Math.abs(axes[i]) - 1;
            size[i] = max[from] - min[from] + 1;
        }
        return size;
    }

    private int[] landedMin(int[] min, int[] max) {
        int[] size = landedSize(min, max);
        int[] landed = new int[3];
        for (int i = 0; i < 3; i++) landed[i] = Math.floorDiv(min[i] + max[i] - size[i] + 1, 2);
        return landed;
    }
}
