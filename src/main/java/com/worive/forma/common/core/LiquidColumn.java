package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Plans a frozen single-block-wide fall without writing through support or below the world. */
public final class LiquidColumn {

    public static final int MAX_LENGTH = 256;

    private LiquidColumn() {}

    public static List<BlockPos> cells(BlockPos top, int length, Predicate<BlockPos> open) {
        List<BlockPos> cells = new ArrayList<>();
        if (top == null || length < 1 || length > MAX_LENGTH) return cells;
        int bottom = Math.max(0, top.y - length + 1);
        for (int y = top.y; y >= bottom; y--) {
            BlockPos cell = new BlockPos(top.x, y, top.z);
            if (!open.test(cell)) break;
            cells.add(cell);
        }
        return cells;
    }
}
