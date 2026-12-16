package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockClipboard.Cell;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.ShapeRepeat;

public class SectionRecipeTest {

    private static final BlockPos PIN = new BlockPos(-500, 60, 200);
    private static final BlockPos ZERO = new BlockPos(0, 0, 0);
    private static final BlockPos EXTENT = new BlockPos(32, 16, 17);
    private static final ShapeRepeat ROW = new ShapeRepeat(5, ShapeRepeat.Direction.NORTH, 3, 2);
    private static final BlockVariant WOOL = new BlockVariant("minecraft:wool", 15);

    private static String encode(BlockClipboard source) {
        return new SectionRecipe(source, PIN, ROW).encode();
    }

    @Test
    public void fullSectionPreservesOrderVariantsAirMarginsAndOpening() {
        List<Cell> cells = new ArrayList<>();
        BlockVariant white = new BlockVariant("minecraft:wool", 0);
        for (int i = 0; i < 8192; i++) {
            cells.add(new Cell(new BlockPos(i % 32, i / 32 % 16, i / 512), i % 2 == 0 ? WOOL : white));
        }
        String text = encode(new BlockClipboard(EXTENT, cells));
        assertTrue(text.startsWith("S1:"));
        assertTrue(text.length() <= BuildRequest.PlaceShape.MAX_RECIPE);
        SectionRecipe restored = SectionRecipe.decode(text);
        assertEquals(PIN, restored.pin());
        assertEquals(ROW, restored.repeat());
        assertEquals(EXTENT, restored.source().extent);
        assertEquals(cells.size(), restored.source().cells.size());
        for (int i = 0; i < cells.size(); i++) {
            assertEquals(cells.get(i).offset, restored.source().cells.get(i).offset);
            assertEquals(cells.get(i).block, restored.source().cells.get(i).block);
        }
        cells.add(new Cell(EXTENT, WOOL));
        assertEquals("", encode(new BlockClipboard(EXTENT, cells)));
    }

    @Test
    public void invalidSourcesAreNeverPartiallySaved() {
        Cell cell = new Cell(ZERO, WOOL);
        assertEquals("", encode(new BlockClipboard(EXTENT, List.of())));
        assertEquals("", encode(new BlockClipboard(EXTENT, List.of(cell, cell))));
        assertEquals("", encode(new BlockClipboard(ZERO, List.of(new Cell(EXTENT, WOOL)))));
        assertEquals("", encode(new BlockClipboard(EXTENT, List.of(new Cell(ZERO, WOOL, new byte[0])))));
        assertEquals("", encode(BlockClipboard.imported(EXTENT, List.of(cell), Set.of(EXTENT), List.of())));
        assertEquals(
            "",
            encode(
                BlockClipboard.imported(
                    EXTENT,
                    List.of(cell),
                    Set.of(),
                    List.of(new BlockClipboard.Entity(0, 0, 0, new byte[0])))));
        for (BlockVariant invalid : List.of(
            new BlockVariant("minecraft:wool", -1),
            new BlockVariant("minecraft:wool", 16),
            new BlockVariant("minecraft:air", 0),
            new BlockVariant("", 0))) {
            assertEquals("", encode(new BlockClipboard(EXTENT, List.of(new Cell(ZERO, invalid)))));
        }
    }

    @Test
    public void oversizedPaletteDoesNotTruncate() {
        Random random = new Random(42);
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            cells.add(
                new Cell(
                    new BlockPos(i % 32, i / 32 % 16, i / 512),
                    new BlockVariant("mod:" + Long.toHexString(random.nextLong()), 0)));
        }
        assertEquals("", encode(new BlockClipboard(EXTENT, cells)));
    }

    @Test
    public void rejectsWrongVersionTruncationTrailingBytesAndExcessiveInflation() throws IOException {
        String text = encode(new BlockClipboard(EXTENT, List.of(new Cell(ZERO, WOOL))));
        assertNull(SectionRecipe.decode(null));
        assertNull(SectionRecipe.decode("S2:" + text.substring(3)));
        assertNull(SectionRecipe.decode("S1:!"));
        assertNull(SectionRecipe.decode(text.substring(0, text.length() - 4)));
        assertNull(SectionRecipe.decode(text + "AAAA"));
        assertNull(SectionRecipe.decode("S1:" + "A".repeat(BuildRequest.PlaceShape.MAX_RECIPE)));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
            out.write(new byte[1024 * 1024]);
        }
        assertNull(
            SectionRecipe.decode(
                "S1:" + Base64.getEncoder()
                    .encodeToString(bytes.toByteArray())));
    }
}
