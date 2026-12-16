package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard.Cell;
import com.worive.forma.common.core.ShapeRepeat.Direction;

public class BuildSectionTest {

    private static final BlockPos ZERO = new BlockPos(0, 0, 0);
    private static final BlockPos PIN = new BlockPos(10, 10, 10);
    private static final BlockPos EXTENT = new BlockPos(3, 2, 1);
    private static final BlockVariant WOOL = new BlockVariant("minecraft:wool", 15);
    private static final Cell STONE = new Cell(ZERO, new BlockVariant("minecraft:stone", 0));
    private static final Cell AIR = new Cell(EXTENT, new BlockVariant("minecraft:air", 0));
    private static final Cell ACCENT = new Cell(new BlockPos(1, 2, 0), WOOL);
    private static final BuildSection SECTION = new BuildSection(
        new BlockClipboard(EXTENT, List.of(STONE, AIR, ACCENT)));

    @Test
    public void preservesMarginsMaterialsAndOrderAcrossOpening() {
        assertEquals(EXTENT, SECTION.source().extent);
        assertEquals(List.of(STONE, ACCENT), SECTION.source().cells);
        ShapeRepeat repeat = new ShapeRepeat(3, Direction.WEST, 1, 2);
        Map<BlockPos, BlockVariant> cells = SECTION.cells(PIN, repeat, 13, 4);
        assertEquals(
            List.of(PIN, new BlockPos(11, 12, 10), new BlockPos(0, 10, 10), new BlockPos(1, 12, 10)),
            List.copyOf(cells.keySet()));
        assertEquals(List.of(STONE.block, WOOL, STONE.block, WOOL), List.copyOf(cells.values()));
        assertThrows(UnsupportedOperationException.class, cells::clear);
        assertNull(SECTION.cells(PIN, repeat, 13, 3));
        assertNull(SECTION.cells(PIN, repeat, 12, 4));
    }

    @Test
    public void edgeOpeningsExcludeOnlyTheSkippedBay() {
        for (Direction direction : Direction.values()) {
            BlockPos start = switch (direction) {
                case EAST -> new BlockPos(15, 10, 10);
                case WEST -> new BlockPos(5, 10, 10);
                case UP -> new BlockPos(10, 14, 10);
                case DOWN -> new BlockPos(10, 6, 10);
                case SOUTH -> new BlockPos(10, 10, 13);
                case NORTH -> new BlockPos(10, 10, 7);
            };
            ShapeRepeat repeat = new ShapeRepeat(2, direction, 1, 1);
            assertEquals(start, SECTION.bounds(PIN, repeat).min);
            assertEquals(start.add(EXTENT), SECTION.bounds(PIN, repeat).max);
            assertEquals(PIN, SECTION.bounds(PIN, repeat.withOpening(2)).min);
            assertEquals(PIN.add(EXTENT), SECTION.bounds(PIN, repeat.withOpening(2)).max);
        }
    }

    @Test
    public void rejectsUnsupportedClipboardData() {
        for (Cell invalid : List.of(
            AIR,
            new Cell(null, WOOL),
            new Cell(ZERO, null),
            new Cell(ZERO, WOOL, new byte[0]),
            new Cell(new BlockPos(-1, 0, 0), WOOL),
            new Cell(new BlockPos(0, 0, 2), WOOL),
            new Cell(ZERO, new BlockVariant(" ", 0)),
            new Cell(ZERO, new BlockVariant("mod:block", -1)),
            new Cell(ZERO, new BlockVariant("mod:block", 16)))) {
            reject(new BlockClipboard(EXTENT, List.of(invalid)));
        }
        reject(null);
        reject(new BlockClipboard(EXTENT, List.of()));
        reject(new BlockClipboard(EXTENT, List.of(STONE, STONE)));
        reject(BlockClipboard.imported(EXTENT, List.of(STONE), Set.of(EXTENT), List.of()));
        reject(
            BlockClipboard
                .imported(EXTENT, List.of(STONE), Set.of(), List.of(new BlockClipboard.Entity(0, 0, 0, new byte[0]))));
    }

    private static void reject(BlockClipboard clipboard) {
        assertThrows(IllegalArgumentException.class, () -> new BuildSection(clipboard));
    }

    @Test
    public void checksOccupiedCountBeforeExpanding() {
        List<Cell> cells = new ArrayList<>();
        BlockPos extent = new BlockPos(8192, 0, 0);
        for (int i = 0; i < 8192; i++) cells.add(new Cell(new BlockPos(i, 0, 0), WOOL));
        BuildSection full = new BuildSection(new BlockClipboard(extent, cells));
        assertNull(full.cells(PIN, new ShapeRepeat(524288, Direction.SOUTH, 0), 256, Integer.MAX_VALUE));
        cells.add(new Cell(extent, WOOL));
        reject(new BlockClipboard(extent, cells));
    }

    @Test
    public void rejectsWorldEdgesAndOverflowEvenWithSparseCells() {
        assertNull(SECTION.cells(new BlockPos(29999997, 0, 0), ShapeRepeat.SINGLE, 256, 2));
        assertNull(SECTION.cells(new BlockPos(0, 0, -30000000), new ShapeRepeat(2, Direction.NORTH, 0), 256, 4));
        assertNull(SECTION.cells(ZERO, new ShapeRepeat(2, Direction.DOWN, 0), 256, 4));
        BuildSection huge = new BuildSection(new BlockClipboard(new BlockPos(Integer.MAX_VALUE, 0, 0), List.of(STONE)));
        assertNull(huge.cells(PIN, ShapeRepeat.SINGLE, 256, 1));
        assertNull(huge.cells(ZERO, new ShapeRepeat(3, Direction.WEST, 0), 256, 3));
    }
}
