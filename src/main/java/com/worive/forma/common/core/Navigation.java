package com.worive.forma.common.core;

/**
 * Finds where a viewer standing with its feet in a cell can go, like WorldEdit's navigation commands. A standing
 * spot is a free cell with a free cell above it; results are the feet cell, or null when no spot exists.
 */
public final class Navigation {

    /** Looks up blocks. Cells outside the loaded world should count as solid. */
    public interface Space {

        boolean solid(int x, int y, int z);
    }

    public enum Move {

        JUMP("Jump to cursor"),
        THRU("Pass through wall"),
        ASCEND("Ascend to floor above"),
        DESCEND("Descend to floor below"),
        CEIL("Go to ceiling"),
        UNSTUCK("Get unstuck");

        public final String label;

        Move(String label) {
            this.label = label;
        }
    }

    public static final int MAX_THRU = 100;

    private Navigation() {}

    private static boolean free(Space space, int x, int y, int z) {
        return !space.solid(x, y, z) && !space.solid(x, y + 1, z);
    }

    /** The next floor above, past the ceiling over the viewer. */
    public static BlockPos ascend(Space space, BlockPos from, int height) {
        int ceiling = from.y + 2;
        while (ceiling < height && !space.solid(from.x, ceiling, from.z)) ceiling++;
        for (int y = ceiling + 1; y + 1 < height; y++) {
            if (space.solid(from.x, y - 1, from.z) && free(space, from.x, y, from.z)) {
                return new BlockPos(from.x, y, from.z);
            }
        }
        return null;
    }

    /** The next floor below, past the one under the viewer. */
    public static BlockPos descend(Space space, BlockPos from, int height) {
        int floor = from.y - 1;
        while (floor >= 0 && !space.solid(from.x, floor, from.z)) floor--;
        while (floor >= 0 && space.solid(from.x, floor, from.z)) floor--;
        for (; floor >= 0; floor--) {
            if (space.solid(from.x, floor, from.z) && free(space, from.x, floor + 1, from.z)) {
                return new BlockPos(from.x, floor + 1, from.z);
            }
        }
        return null;
    }

    /** The highest standing spot under the first solid block above the viewer. */
    public static BlockPos ceiling(Space space, BlockPos from, int height) {
        for (int y = from.y + 2; y < height; y++) {
            if (space.solid(from.x, y, from.z)) return y - 2 > from.y ? new BlockPos(from.x, y - 2, from.z) : null;
        }
        return null;
    }

    /** The nearest standing spot at or above the viewer's cell, for a viewer inside blocks. */
    public static BlockPos unstuck(Space space, BlockPos from, int height) {
        for (int y = Math.max(0, from.y); y + 1 < height; y++) {
            if (free(space, from.x, y, from.z)) return new BlockPos(from.x, y, from.z);
        }
        return null;
    }

    /** Marches along a look direction through the first wall to the first standing spot beyond it. */
    public static BlockPos through(Space space, double x, double y, double z, double dx, double dy, double dz,
        int height) {
        boolean inside = false;
        for (int step = 1; step <= MAX_THRU; step++) {
            int cx = (int) Math.floor(x + dx * step);
            int cy = (int) Math.floor(y + dy * step);
            int cz = (int) Math.floor(z + dz * step);
            if (cy < 0 || cy + 1 >= height) return null;
            if (space.solid(cx, cy, cz) || space.solid(cx, cy + 1, cz)) inside = true;
            else if (inside) return new BlockPos(cx, cy, cz);
        }
        return null;
    }
}
