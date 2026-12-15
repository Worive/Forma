package com.worive.forma.common.core;

import java.util.HashMap;
import java.util.Map;

/**
 * Finds the vertical shift that sets a placement's lowest cells on the first solid block below them, or lifts them out
 * of terrain they are buried in. Only the lowest cell of each column is tested, so a piece raised out of terrain can
 * still overlap solid blocks with its upper cells.
 */
public final class GroundSnap {

    private GroundSnap() {}

    /**
     * The shift along Y that rests {@code cells} on the ground, or null when no column has support within
     * {@code height} or the shifted cells would leave the world. Unloaded cells should not count as solid.
     */
    public static Integer shift(Iterable<BlockPos> cells, Navigation.Space ground, int height) {
        Map<Long, BlockPos> bottoms = new HashMap<>();
        int top = Integer.MIN_VALUE;
        int low = Integer.MAX_VALUE;
        for (BlockPos cell : cells) {
            bottoms.merge(((long) cell.x << 32) ^ (cell.z & 0xffffffffL), cell, (a, b) -> a.y <= b.y ? a : b);
            top = Math.max(top, cell.y);
            low = Math.min(low, cell.y);
        }
        Integer shift = null;
        for (BlockPos bottom : bottoms.values()) {
            int rest = rest(ground, bottom, height);
            if (rest >= 0 && (shift == null || rest - bottom.y > shift)) shift = rest - bottom.y;
        }
        if (shift == null || low + shift < 0 || top + shift >= height) return null;
        return shift;
    }

    /** The lowest Y a cell can occupy in its column while resting on ground, or -1 when the column has none. */
    private static int rest(Navigation.Space ground, BlockPos cell, int height) {
        int y = cell.y;
        if (ground.solid(cell.x, y, cell.z)) {
            while (y < height && ground.solid(cell.x, y, cell.z)) y++;
            return y < height ? y : -1;
        }
        do y--; while (y >= 0 && !ground.solid(cell.x, y, cell.z));
        return y >= 0 ? y + 1 : -1;
    }
}
