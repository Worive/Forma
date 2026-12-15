package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class LiquidColumnTest {

    @Test
    public void stopsAtSupportAndNeverGoesBelowWorld() {
        BlockPos top = new BlockPos(-1, 2, 4);
        BlockPos middle = new BlockPos(-1, 1, 4);
        BlockPos bottom = new BlockPos(-1, 0, 4);
        assertEquals(List.of(top, middle), LiquidColumn.cells(top, 20, cell -> !cell.equals(bottom)));
        assertEquals(List.of(top, middle, bottom), LiquidColumn.cells(top, 3, cell -> true));
        assertEquals(List.of(top), LiquidColumn.cells(top, 1, cell -> true));
        assertTrue(
            LiquidColumn.cells(top, 20, cell -> !cell.equals(top))
                .isEmpty());
        assertEquals(
            150,
            LiquidColumn.cells(new BlockPos(-1, 200, 4), 150, cell -> true)
                .size());
        assertTrue(
            LiquidColumn.cells(top, LiquidColumn.MAX_LENGTH + 1, cell -> true)
                .isEmpty());
    }
}
