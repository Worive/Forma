package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class SchematicRepeatTest {

    private static final BlockPos ZERO = new BlockPos(0, 0, 0);
    private static final BlockVariant CHEST = new BlockVariant("minecraft:chest", 0);
    private static final byte[] DATA = compressed(32);

    private static byte[] compressed(int bytes) {
        var buffer = new ByteArrayOutputStream();
        try (var out = new GZIPOutputStream(buffer)) {
            out.write(new byte[bytes]);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return buffer.toByteArray();
    }

    @Test
    public void repeatedCompressedDataIsBudgetedAtEveryDestination() {
        var tile = new BlockClipboard(ZERO, List.of(new BlockClipboard.Cell(ZERO, CHEST, compressed(32768))));
        assertFalse(new SchematicRepeat.Grid(16, 16, 16, 0).fits(tile));
        var batch = SchematicRepeat.repeat(tile, new SchematicRepeat.Grid(16, 16, 4, 0));
        assertEquals(1024, batch.blockEntities);
    }

    private static final BlockClipboard SOURCE = BlockClipboard.imported(
        new BlockPos(2, 0, 0),
        List.of(new BlockClipboard.Cell(ZERO, CHEST, DATA)),
        Set.of(new BlockPos(2, 0, 0)),
        List.of());

    @Test
    public void repeatKeepsGapsSeparateFromAirInsideEachCopy() {
        SchematicRepeat.Grid grid = new SchematicRepeat.Grid(2, 2, 3, 1);
        BlockClipboard result = SchematicRepeat.repeat(SOURCE, grid);
        assertEquals(new BlockPos(6, 2, 4), result.extent);
        assertEquals(12, result.blockEntities);
        assertEquals(new BlockPos(4, 2, 4), result.cells.get(11).offset);
        assertSame(DATA, result.cells.get(11).data);
        assertTrue(result.omitted.contains(new BlockPos(6, 2, 4)));
        assertTrue(result.omitted.contains(new BlockPos(3, 0, 0)));
        assertTrue(result.omitted.contains(new BlockPos(0, 1, 0)));
        assertTrue(result.omitted.contains(new BlockPos(4, 2, 3)));
        assertFalse(result.omitted.contains(new BlockPos(5, 2, 4)));
        assertFalse(result.omitted.contains(new BlockPos(4, 2, 4)));
        assertEquals(105 - 24, result.omitted.size());
        assertEquals(105 - 36, result.spacingCells);
        assertEquals(12, result.omittedCells());
        assertEquals(0, SOURCE.spacingCells);
        assertThrows(
            IllegalArgumentException.class,
            () -> SchematicRepeat.repeat(SOURCE, new SchematicRepeat.Grid(16, 16, 16, 32)));
        assertFalse(new SchematicRepeat.Grid(1, 1, 1, -1).fits(SOURCE));
    }
}
