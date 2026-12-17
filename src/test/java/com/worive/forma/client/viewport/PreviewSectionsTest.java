package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.util.BitSet;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class PreviewSectionsTest {

    @Test
    public void sparseOrOversizedClipboardDoesNotAllocateItsBoundingBox() {
        assertNull(PreviewSections.dense(new BlockPos(10000, 50, 10000), 50));
        assertNull(PreviewSections.dense(new BlockPos(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE), 1));
        assertNull(PreviewSections.dense(new BlockPos(1023, 255, 1023), Integer.MAX_VALUE));
    }

    @Test
    public void schematicOverTheModelLimitSkipsBothRenderersBeforeAccessingGraphics() {
        int limit = WorldViewport.MAX_MODELED_CLIPBOARD_CELLS;
        BlockClipboard.Cell stone = new BlockClipboard.Cell(
            new BlockPos(0, 0, 0),
            new BlockVariant("minecraft:stone", 0));
        BlockClipboard oversized = new BlockClipboard(new BlockPos(255, 2, 255), Collections.nCopies(limit + 1, stone));
        assertNull(SchematicThumbnail.render(oversized));
        try (SchematicThumbnail.Viewer viewer = new SchematicThumbnail.Viewer()) {
            assertFalse(viewer.render(oversized, new Rect(0, 0, 160, 120), 0, 0, 1));
        }
    }

    @Test
    public void flatLightingRequiresEveryExposedFaceToPointOutsideTheClipboard() {
        for (int height : new int[] { 1, 3 }) {
            PreviewSections grid = PreviewSections.dense(new BlockPos(4, height - 1, 3), 20 * height);
            Object[] cells = new Object[grid.volume];
            java.util.Arrays.fill(cells, Boolean.TRUE);
            for (int y = 0; y < height; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 5; x++) {
                BlockPos p = new BlockPos(x, y, z);
                assertEquals(x > 0 && x < 4 && y == 1 && z > 0 && z < 3, grid.interior(p));
                for (int missing = 0; missing < cells.length; missing++) {
                    int dx = Math.abs(x - missing % 5);
                    int dy = Math.abs(y - missing / 20);
                    int dz = Math.abs(z - missing / 5 % 4);
                    cells[missing] = null;
                    assertEquals(dx + dy + dz != 1, grid.onlyOuterFaces(cells, p));
                    cells[missing] = Boolean.TRUE;
                }
            }
        }
    }

    @Test
    public void selectionUnionClipsSlabsRowsAndStripsToNegativeSectionOrigins() {
        BlockPos origin = new BlockPos(-32, 48, -16);
        SelectionSection section = new SelectionSection(origin);
        BitSet expected = new BitSet();
        for (Cuboid box : List.of(
            new Cuboid(new BlockPos(-34, 47, -17), new BlockPos(-16, 49, 1)),
            new Cuboid(new BlockPos(-32, 51, -5), new BlockPos(-17, 58, 2)),
            new Cuboid(new BlockPos(-26, 49, -19), new BlockPos(-25, 65, -2)),
            new Cuboid(new BlockPos(-16, 53, -8), new BlockPos(0, 62, -3)))) {
            section.include(box);
            for (BlockPos p : new Cuboid(origin, origin.add(new BlockPos(15, 15, 15)))) {
                if (box.contains(p.x, p.y, p.z)) expected.set(SelectionSection.index(p.x, p.y, p.z));
            }
            assertEquals(expected, section.mask);
        }
    }

    @Test
    public void eachChangeInvalidatesExactlyTheSectionsThatCanSampleIt() {
        PreviewSections grid = PreviewSections.dense(new BlockPos(32, 16, 29), 33 * 17 * 30);
        assertEquals(12, grid.count);
        assertEquals(-1, grid.index(33, 0, 0));
        assertEquals(-1, grid.index(-1, 1, 0));
        assertEquals(-1, grid.index(0, 17, 0));
        assertEquals(-1, grid.index(0, 0, 30));
        int index = 0;
        for (int y = 0; y <= 16; y++) for (int z = 0; z <= 29; z++) for (int x = 0; x <= 32; x++) {
            assertEquals(index, grid.index(x, y, z));
            BitSet actual = new BitSet();
            grid.invalidate(actual, index++);
            BitSet expected = new BitSet();
            for (int i = Math.max(0, x - 1); i <= Math.min(32, x + 1); i++)
                for (int j = Math.max(0, y - 1); j <= Math.min(16, y + 1); j++)
                    for (int k = Math.max(0, z - 1); k <= Math.min(29, z + 1); k++)
                        expected.set(i / 16 + 3 * (k / 16 + 2 * (j / 16)));
            assertEquals(expected, actual);
        }
        assertEquals(grid.volume, index);
    }
}
