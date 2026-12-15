package com.worive.forma.common.core;

/**
 * Moves each position by seeded 3D value noise, so the same seed always moves a position by the same offset. Scale is
 * the noise's feature size in blocks, and strength the most blocks a position moves on each axis.
 */
public record Distort(int scale, int strength, int seed) {

    public static final int MAX_SCALE = 64;
    public static final int MAX_STRENGTH = 16;
    public static final int MAX_SEED = 999_999;

    public boolean valid() {
        return scale >= 1 && scale <= MAX_SCALE
            && strength >= 1
            && strength <= MAX_STRENGTH
            && seed >= 0
            && seed <= MAX_SEED;
    }

    /** The position {@code pos} copies its block from. */
    public BlockPos source(BlockPos pos) {
        double x = pos.x / (double) scale, y = pos.y / (double) scale, z = pos.z / (double) scale;
        long base = seed * 3L;
        return new BlockPos(
            pos.x + (int) Math.round(strength * noise(base, x, y, z)),
            pos.y + (int) Math.round(strength * noise(base + 1, x, y, z)),
            pos.z + (int) Math.round(strength * noise(base + 2, x, y, z)));
    }

    /** Smooth value noise from −1 to 1: random values on the integer lattice, blended with smoothstep. */
    public static double noise(long seed, double x, double y, double z) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = fade(x - x0), fy = fade(y - y0), fz = fade(z - z0);
        double result = 0;
        for (int corner = 0; corner < 8; corner++) {
            int dx = corner & 1, dy = corner >> 1 & 1, dz = corner >> 2 & 1;
            double weight = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
            result += weight * lattice(seed, x0 + dx, y0 + dy, z0 + dz);
        }
        return result;
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lattice(long seed, int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL
            + y * 0x165667B19E3779F9L
            + z * 0xD6E8FEB86659FD93L;
        // SplitMix64's finalizer spreads the sum's bits.
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-52 - 1;
    }
}
