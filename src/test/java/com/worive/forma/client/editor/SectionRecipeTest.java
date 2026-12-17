package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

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

    private static final BlockVariant WHITE = new BlockVariant("minecraft:wool", 0);
    private static final BlockVariant STONE = new BlockVariant("minecraft:stone", 0);
    private static final BlockClipboard PAIR = new BlockClipboard(
        EXTENT,
        List.of(new Cell(ZERO, WOOL), new Cell(EXTENT, WHITE)));

    @Test
    public void fixedEndsSurviveSharingWithOrWithoutNamedMaterials() {
        var run = new ShapeRepeat(3, ShapeRepeat.Direction.UP, 1).ends(2, 3);
        for (var names : List.of(Map.<BlockVariant, String>of(), Map.of(WOOL, "Window"))) {
            var recipe = new SectionRecipe(PAIR, PIN, run, Map.of(WOOL, WHITE), names);
            String code = recipe.encode();
            assertTrue(code.startsWith("S4:"));
            var loaded = SectionRecipe.decode(code);
            assertEquals(run, loaded.repeat());
            assertEquals(names, loaded.roles());
            assertEquals(
                WHITE,
                loaded.substitutions()
                    .get(WOOL));
            assertEquals(code, loaded.encode());
            assertNull(SectionRecipe.decode(code.replace("S4:", "S3:")));
        }
    }

    @Test
    public void mergesAndSwapsKeepOriginalVariantsAndEncodeInPaletteOrder() {
        String plain = encode(PAIR);
        assertTrue(SectionRecipe.matches(plain));
        assertEquals(plain, new SectionRecipe(PAIR, PIN, ROW, Map.of()).encode());
        assertTrue(
            SectionRecipe.decode(plain)
                .substitutions()
                .isEmpty());
        for (var changes : List.of(Map.of(WOOL, STONE, WHITE, STONE), Map.of(WOOL, WHITE, WHITE, WOOL))) {
            Map<BlockVariant, BlockVariant> reverse = new LinkedHashMap<>();
            reverse.put(WHITE, changes.get(WHITE));
            reverse.put(WOOL, changes.get(WOOL));
            SectionRecipe recipe = new SectionRecipe(PAIR, PIN, ROW, reverse);
            reverse.clear();
            String text = recipe.encode();
            assertTrue(text.startsWith("S2:"));
            assertTrue(SectionRecipe.matches(text));
            SectionRecipe restored = SectionRecipe.decode(text);
            assertEquals(changes, restored.substitutions());
            assertEquals(plain, encode(restored.source()));
            assertEquals(text, restored.encode());
            assertNull(SectionRecipe.decode("S1:" + text.substring(3)));
        }
    }

    @Test
    public void namedOriginalsSurviveSwapsMergesAndUnchangedOutputs() {
        var roles = Map.of(WOOL, "Wall", WHITE, "Trim");
        for (var changes : List.of(
            Map.<BlockVariant, BlockVariant>of(),
            Map.of(WOOL, WHITE, WHITE, WOOL),
            Map.of(WOOL, STONE, WHITE, STONE))) {
            String text = new SectionRecipe(PAIR, PIN, ROW, changes, roles).encode();
            assertTrue(text.startsWith("S3:"));
            SectionRecipe restored = SectionRecipe.decode(text);
            assertEquals(roles, restored.roles());
            assertEquals(changes, restored.substitutions());
            assertEquals(text, restored.encode());
            assertNull(SectionRecipe.decode("S2:" + text.substring(3)));
        }
        assertEquals("", new SectionRecipe(PAIR, PIN, ROW, Map.of(), Map.of(STONE, "Unknown")).encode());
        for (String invalid : List.of("", " ", " Wall", "a\nb", "§c", "x".repeat(25))) {
            assertEquals("", new SectionRecipe(PAIR, PIN, ROW, Map.of(), Map.of(WOOL, invalid)).encode());
        }
    }

    @Test
    public void refusesUnknownOriginalsAndInvalidReplacements() throws IOException {
        assertEquals("", new SectionRecipe(PAIR, PIN, ROW, Map.of(STONE, WOOL)).encode());
        for (BlockVariant invalid : List.of(
            WOOL,
            new BlockVariant("minecraft:air", 0),
            new BlockVariant("minecraft:wool", -1),
            new BlockVariant("minecraft:wool", 16),
            new BlockVariant("", 0))) {
            assertEquals("", new SectionRecipe(PAIR, PIN, ROW, Map.of(WOOL, invalid)).encode());
            assertNull(SectionRecipe.decode(withOverrides(invalid, 0)));
        }
        assertNull(SectionRecipe.decode(withOverrides(STONE)));
        assertNull(SectionRecipe.decode(withOverrides(STONE, 2)));
        assertNull(SectionRecipe.decode(withOverrides(STONE, 0, 0)));
        assertNull(SectionRecipe.decode(withOverrides(STONE, 1, 0)));
        assertNull(SectionRecipe.decode(withOverrides(STONE, 0, 1, 2)));
    }

    private static String withOverrides(BlockVariant replacement, int... indices) throws IOException {
        byte[] source = Base64.getDecoder()
            .decode(encode(PAIR).substring(3));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(source));
            DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            in.transferTo(out);
            out.writeShort(indices.length);
            for (int index : indices) {
                out.writeShort(index);
                out.writeUTF(replacement.registry());
                out.writeByte(replacement.metadata());
            }
        }
        return "S2:" + Base64.getEncoder()
            .encodeToString(bytes.toByteArray());
    }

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
