package com.worive.forma.common.api;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

public class EditCodecTest {

    @Test
    public void volumeAirUsesItsOwnTagAndSurfacePaintKeepsItsMeaning() throws IOException {
        var air = new BuildRequest.Material(new BlockVariant("minecraft:air", 0), "Air");
        for (boolean volume : List.of(false, true)) {
            var request = new BuildRequest.PaintStroke(
                Set.of(new BlockPos(2, 64, 2)),
                new OutputPattern(air),
                false,
                volume);
            assertEquals(volume ? 62 : 24, input(request).readUnsignedByte());
            assertEquals(request, new EditCodec.Reader(input(request)).request());
        }
    }

    @Test
    public void stackAxisRoundTripsAndVerticalKeepsOriginalTag() throws IOException {
        var pivot = new BlockPos(10, 64, 12);
        for (var axis : Revolve.Axis.values()) {
            var request = new BuildRequest.StackAround(
                List.of(new Cuboid(pivot, pivot)),
                pivot,
                false,
                3,
                -1,
                360,
                true,
                BuildRequest.BlockEntities.SKIP,
                axis);
            assertEquals(axis == Revolve.Axis.Y ? 21 : 55, input(request).readUnsignedByte());
            var decoded = (BuildRequest.StackAround) new EditCodec.Reader(input(request)).request();
            assertEquals(axis, decoded.axis());
            assertEquals(pivot, decoded.pivot());
            assertEquals(
                pivot,
                decoded.selection()
                    .get(0).min);
            assertEquals(
                pivot,
                decoded.selection()
                    .get(0).max);
            assertEquals(-1, decoded.rise());
            assertEquals(request.blockEntities(), decoded.blockEntities());
        }
    }

    @Test
    public void reservedMaskPreservesTerrainRulesAndRejectsInvalidBounds() throws IOException {
        var box = new BlockMask.Reserved(new BlockPos(-4, 60, 0), new BlockPos(2, 70, 5));
        var mask = new BlockMask(
            false,
            List.of(),
            false,
            true,
            false,
            40,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            BlockMask.Face.TOP,
            true,
            BlockMask.Slope.FLAT,
            null,
            List.of(box));
        var request = new BuildRequest.Masked(new BuildRequest.Settle(List.of()), mask);
        assertEquals(60, input(request).readUnsignedByte());
        assertEquals(request, new EditCodec.Reader(input(request)).request());
        // Empty Settle followed by neighbor, face, device, slope, radius and reserved count.
        for (int count : new int[] { 0, BlockMask.MAX_RESERVED + 1 }) {
            byte[] data = input(request).readAllBytes();
            data[11] = (byte) count;
            var reader = new EditCodec.Reader(new DataInputStream(new ByteArrayInputStream(data)));
            org.junit.Assert.assertThrows(IOException.class, reader::request);
        }
        byte[] data = input(request).readAllBytes();
        data[12] = 0;
        var reader = new EditCodec.Reader(new DataInputStream(new ByteArrayInputStream(data)));
        org.junit.Assert.assertThrows(IOException.class, reader::request);
    }

    @Test
    public void savedBuildLookupPreservesIdFormat() throws IOException {
        for (var query : List
            .of(new BuildRequest.SavedBuilds(0, new BlockPos(12, 65, -10)), new BuildRequest.SavedBuilds(23))) {
            assertEquals(query.at() == null ? 33 : 51, input(query).readUnsignedByte());
            assertEquals(query, new EditCodec.Reader(input(query)).request());
        }
    }

    @Test
    public void detachSectionHasItsOwnWireFormatAndBounds() throws IOException {
        var cells = List.of(new BlockPos(-5, 65, 3), new BlockPos(2, 70, 4));
        var request = new BuildRequest.DetachSection(11, 12, "remaining", cells);
        assertEquals(50, input(request).readUnsignedByte());
        assertEquals(request, new EditCodec.Reader(input(request)).request());
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.DetachSection(11, 11, "a", cells));
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.DetachSection(11, 12, "", cells));
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.DetachSection(11, 12, "a", List.of()));
        org.junit.Assert.assertThrows(
            IllegalArgumentException.class,
            () -> new BuildRequest.DetachSection(11, 12, "a".repeat(BuildRequest.PlaceShape.MAX_RECIPE + 1), cells));
        org.junit.Assert.assertThrows(
            IllegalArgumentException.class,
            () -> new BuildRequest.DetachSection(
                11,
                12,
                "a",
                java.util.Collections.nCopies(BuildRequest.PlaceShape.MAX_REVISION_CELLS + 1, cells.get(0))));
    }

    @Test
    public void conflictLocationIsAnOptionalResultSuffix() throws IOException {
        var pos = new BlockPos(-200, 64, 32);
        var bytes = new ByteArrayOutputStream();
        var writer = new EditCodec.Writer(new DataOutputStream(bytes));
        writer.result(new BuildResult("Blocked", BuildTimeline.EMPTY, null, false, BuildResult.Outcome.BLOCKED));
        byte[] original = bytes.toByteArray();
        var legacy = new EditCodec.Reader(new DataInputStream(new ByteArrayInputStream(original))).result();
        org.junit.Assert.assertNull(legacy.conflict());
        bytes.reset();
        writer.result(new BuildResult("Blocked", BuildTimeline.EMPTY, null, false, BuildResult.Outcome.BLOCKED, pos));
        assertArrayEquals(original, java.util.Arrays.copyOf(bytes.toByteArray(), original.length));
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(
            pos,
            new EditCodec.Reader(input).result()
                .conflict());
        assertEquals(0, input.available());
    }

    @Test
    public void reviewedPasteDistinguishesNoRemovalsFromAnUnreviewedPaste() throws IOException {
        var origin = new BlockPos(0, 0, 0);
        var source = new BlockClipboard(origin, List.of());
        for (var review : List
            .of(Map.<BlockPos, BlockVariant>of(), Map.of(origin, new BlockVariant("minecraft:wool", 3)))) {
            var paste = new BuildRequest.Paste(
                source,
                origin,
                BlockTransform.NONE.rotatedDegrees(1, 37),
                true,
                BuildRequest.BlockEntities.SKIP,
                BuildRequest.Entities.SKIP,
                false,
                review);
            assertEquals(
                paste.transform(),
                ((BuildRequest.Paste) new EditCodec.Reader(input(paste)).request()).transform());
            assertEquals(review, ((BuildRequest.Paste) new EditCodec.Reader(input(paste)).request()).reviewedClears());
        }
    }

    @Test
    public void quickStampKeepsEmptyOnlyAcrossTheWire() throws IOException {
        var origin = new BlockPos(0, 0, 0);
        var source = new BlockClipboard(
            origin,
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))));
        var quick = new BuildRequest.Paste(
            source,
            origin,
            BlockTransform.NONE,
            false,
            BuildRequest.BlockEntities.SKIP,
            BuildRequest.Entities.SKIP,
            true);
        assertEquals(47, input(quick).readUnsignedByte());
        assertTrue(((BuildRequest.Paste) new EditCodec.Reader(input(quick)).request()).emptyOnly());
        assertEquals(19, input(new BuildRequest.Paste(source, origin)).readUnsignedByte());
        org.junit.Assert.assertThrows(
            IllegalArgumentException.class,
            () -> new BuildRequest.Paste(
                source,
                origin,
                BlockTransform.NONE,
                true,
                BuildRequest.BlockEntities.SKIP,
                BuildRequest.Entities.SKIP,
                true));
    }

    @Test
    public void palettePairsSurfaceLayoutsAndNeighborCompositionRoundTrip() throws IOException {
        var stone = new BlockVariant("minecraft:stone", 0);
        var brick = new BlockVariant("minecraft:brick_block", 0);
        var a = new BlockMask.Entry(stone, false);
        var b = new BlockMask.Entry(brick, false);
        var rows = List.of(
            new OutputPattern.Entry(new BuildRequest.Material(brick, "Brick"), 1),
            new OutputPattern.Entry(new BuildRequest.Material(stone, "Stone"), 2));
        var pairs = new BuildRequest.Replace(List.of(), List.of(a, b), new OutputPattern(rows, 0), false, true);
        assertEquals(45, input(pairs).readUnsignedByte());
        assertEquals(0, pairs.sourceRow(stone.registry(), 0));
        assertEquals(1, pairs.sourceRow(brick.registry(), 0));
        assertEquals(-1, pairs.sourceRow(stone.registry(), 1));
        org.junit.Assert.assertThrows(
            IllegalArgumentException.class,
            () -> new BuildRequest.Replace(List.of(), List.of(a, a), pairs.pattern(), false, true));
        org.junit.Assert.assertThrows(
            IllegalArgumentException.class,
            () -> new BuildRequest.Replace(List.of(), List.of(a), pairs.pattern(), false, true));
        var mask = new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(a),
            List.of(b),
            List.of(),
            false,
            true);
        var masked = new BuildRequest.Masked(pairs, mask);
        assertEquals(46, input(masked).readUnsignedByte());
        var protectedRim = new BuildRequest.Masked(
            pairs,
            new BlockMask(
                false,
                List.of(),
                false,
                false,
                false,
                null,
                null,
                List.of(a),
                List.of(b),
                List.of(),
                false,
                true,
                BlockMask.Face.RIM,
                true));
        assertEquals(52, input(protectedRim).readUnsignedByte());
        assertEquals(protectedRim, new EditCodec.Reader(input(protectedRim)).request());
        assertEquals(masked, new EditCodec.Reader(input(masked)).request());
        for (var layout : List.of(
            new OutputPattern.Depth(6),
            new OutputPattern.Wear(4),
            new OutputPattern.Damp(8, 61),
            new OutputPattern.Shade(42),
            new OutputPattern.Occlusion(84))) {
            var replace = new BuildRequest.Replace(List.of(), List.of(a), new OutputPattern(rows, 7, layout));
            assertEquals(2, input(replace).readUnsignedByte());
            assertEquals(replace, new EditCodec.Reader(input(replace)).request());
        }
    }

    @Test
    public void terrainMasksKeepIndependentRulesAndRejectOversizedRadii() throws IOException {
        var brick = new BlockMask.Entry(new BlockVariant("minecraft:stonebrick", 2), true);
        for (int radius : new int[] { 0, 1, 3 }) {
            var proximity = radius == 0 ? null : new BlockMask.Proximity(List.of(brick), radius, radius == 3);
            var mask = new BlockMask(
                true,
                List.of(brick),
                false,
                false,
                true,
                10,
                70,
                List.of(brick),
                List.of(),
                List.of(brick),
                true,
                true,
                BlockMask.Face.TOP,
                true,
                BlockMask.Slope.STEP,
                proximity);
            var request = new BuildRequest.Masked(new BuildRequest.Settle(List.of()), mask);
            assertEquals(53, input(request).readUnsignedByte());
            assertEquals(request, new EditCodec.Reader(input(request)).request());
        }
        // Terrain wrapper, empty Settle, neighbor mode, face, skip devices, slope, radius.
        byte[] invalid = { 53, 11, 0, 0, 0, 0, 0, 0, 0, 0, -1 };
        var reader = new EditCodec.Reader(new DataInputStream(new ByteArrayInputStream(invalid)));
        org.junit.Assert.assertThrows(IOException.class, reader::request);
    }

    @Test
    public void mixedVegetationAndReferenceHeightBrushesRoundTrip() throws IOException {
        BlockPos at = new BlockPos(-5, 64, 3);
        for (var plant : List.of(BuildRequest.Vegetation.Plant.MEADOW, BuildRequest.Vegetation.Plant.WOODS)) {
            var request = new BuildRequest.Vegetation(List.of(new Cuboid(at, at)), plant, 47, -412L);
            var decoded = (BuildRequest.Vegetation) new EditCodec.Reader(input(request)).request();
            assertEquals(plant, decoded.plant());
            assertEquals(request.density(), decoded.density());
            assertEquals(request.seed(), decoded.seed());
            assertEquals(
                at,
                decoded.selection()
                    .get(0).min);
        }
        for (var mode : List.of(Terrain.Mode.BLEND, Terrain.Mode.RIVERBED)) {
            var request = new BuildRequest.Sculpt(
                List.of(at),
                7,
                Brush.Footprint.SPHERE,
                mode,
                4,
                true,
                List.of(),
                Terrain.Intent.KEEP);
            assertEquals(request, new EditCodec.Reader(input(request)).request());
        }
    }

    @Test
    public void customFalloffUsesAnExplicitTagAndLegacySculptKeepsRound() throws IOException {
        for (Terrain.Falloff curve : Terrain.Falloff.values()) {
            var request = new BuildRequest.Sculpt(
                List.of(new BlockPos(-5, 64, 3)),
                7,
                Brush.Footprint.SPHERE,
                Terrain.Mode.ROUGHEN,
                4,
                true,
                List.of(),
                Terrain.Intent.KEEP,
                Symmetry.OFF,
                curve);
            assertEquals(curve == Terrain.Falloff.ROUND ? 25 : 35, input(request).readUnsignedByte());
            assertEquals(request, new EditCodec.Reader(input(request)).request());
        }
    }

    @Test
    public void sculptTaperHasItsOwnTagAndRejectsInvalidWidths() throws IOException {
        for (var curve : List.of(Terrain.Falloff.ROUND, Terrain.Falloff.SOFT)) {
            var request = new BuildRequest.Sculpt(
                List.of(new BlockPos(-5, 64, 3)),
                7,
                Brush.Footprint.SPHERE,
                Terrain.Mode.RAISE,
                4,
                true,
                List.of(),
                Terrain.Intent.KEEP,
                Symmetry.OFF,
                curve,
                45);
            assertEquals(54, input(request).readUnsignedByte());
            assertEquals(request, new EditCodec.Reader(input(request)).request());
            DataInputStream encoded = input(request);
            byte[] bytes = new byte[encoded.available()];
            encoded.readFully(bytes);
            for (int invalid : new int[] { 0, 101, 255 }) {
                bytes[bytes.length - 1] = (byte) invalid;
                var reader = new EditCodec.Reader(new DataInputStream(new ByteArrayInputStream(bytes)));
                org.junit.Assert.assertThrows(IOException.class, reader::request);
            }
        }
    }

    @Test
    public void stackRunAndFixedStepHaveDistinctWireTagsAndKeepTheirOffsets() throws IOException {
        BlockPos pin = new BlockPos(-5, 60, 0);
        for (boolean distributed : new boolean[] { false, true }) {
            var request = new BuildRequest.Stack(
                List.of(new Cuboid(pin, pin)),
                new BlockPos(9, 0, -9),
                6,
                true,
                true,
                BuildRequest.BlockEntities.SKIP,
                BuildRequest.Entities.SKIP,
                distributed);
            assertEquals(distributed ? 34 : 20, input(request).readUnsignedByte());
            var decoded = (BuildRequest.Stack) new EditCodec.Reader(input(request)).request();
            assertEquals(distributed, decoded.distributed());
            assertEquals(distributed ? new BlockPos(2, 0, -2) : new BlockPos(9, 0, -9), decoded.step());
            assertEquals(request.offsets(), decoded.offsets());
            assertEquals(
                distributed ? new BlockPos(9, 0, -9) : new BlockPos(54, 0, -54),
                decoded.offsets()
                    .get(11));
        }
    }

    @Test
    public void shapeRevisionHasItsOwnWireOperation() throws IOException {
        var stone = new BuildRequest.Material(new BlockVariant("minecraft:stone", 0), "Stone");
        for (long parent : new long[] { -1, 0, 101 }) {
            var request = new BuildRequest.PlaceShape(
                List.of(new BlockPos(2, 4, 6)),
                stone,
                Map.of(),
                Math.max(0, parent),
                parent == -1 ? 0 : 102,
                parent == -1 ? "" : "recipe");
            assertEquals(request, new EditCodec.Reader(input(request)).request());
        }
    }

    @Test
    public void preservesMaskedPlacementAndClipboardData() throws IOException {
        BlockPos first = new BlockPos(0, 0, 0);
        BlockPos last = new BlockPos(3, 0, 0);
        var cells = List
            .of(new BlockClipboard.Cell(first, new BlockVariant("minecraft:chest", 2), new byte[] { 1, 2 }));
        var boxes = List.of(new Cuboid(first, first), new Cuboid(last, last));
        var clipboard = BlockClipboard.restored(
            last,
            cells,
            boxes,
            Set.of(last),
            List.of(new BlockClipboard.Entity(0.5, 0, 0.5, new byte[] { 3, 4 })));
        var request = new BuildRequest.Masked(
            new BuildRequest.SettleAfter(new BuildRequest.Paste(clipboard, new BlockPos(-10, 64, 10))),
            new BlockMask(true, List.of(), false, true, false, 64, null));

        DataInputStream input = input(request);
        var decoded = (BuildRequest.Masked) new EditCodec.Reader(input).request();
        var paste = (BuildRequest.Paste) ((BuildRequest.SettleAfter) decoded.edit()).edit();
        assertEquals(request.mask(), decoded.mask());
        assertEquals(new BlockPos(-10, 64, 10), paste.anchor());
        assertEquals(2, paste.clipboard().region.size());
        assertEquals(last, paste.clipboard().region.get(1).min);
        assertEquals(Set.of(last), paste.clipboard().omitted);
        assertEquals(cells.get(0).block, paste.clipboard().cells.get(0).block);
        assertArrayEquals(new byte[] { 1, 2 }, paste.clipboard().cells.get(0).data);
        assertArrayEquals(
            new byte[] { 3, 4 },
            paste.clipboard().entities.get(0)
                .data());
        assertEquals(0, input.available());
    }

    @Test
    public void refusesAnOversizedSelectionBeforeStartingAnEdit() throws IOException {
        var box = new Cuboid(new BlockPos(-1000, 0, -1000), new BlockPos(1000, 200, 1000));
        try {
            new EditCodec.Reader(input(new BuildRequest.Copy(List.of(box)))).request();
            fail("Accepted a selection with more than a million cells");
        } catch (IOException expected) {
            assertTrue(
                expected.getMessage()
                    .contains("network limit"));
        }
    }

    @Test
    public void recolorAllowsSharedDestinationsButNotOverlappingPositions() throws IOException {
        var a = new BlockVariant("minecraft:stone", 0);
        var b = new BlockVariant("minecraft:wool", 7);
        var c = new BlockVariant("minecraft:wool", 4);
        var first = new BuildRequest.Recolor.Row(a, c, List.of(new BlockPos(-2, 64, 3)));
        var second = new BuildRequest.Recolor.Row(b, c, List.of(new BlockPos(-2, 65, 3)));
        var edit = new BuildRequest.Recolor(List.of(first, second));
        assertEquals(edit, new EditCodec.Reader(input(edit)).request());
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.Recolor(List.of(first, first)));
    }

    private static DataInputStream input(BuildRequest value) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new EditCodec.Writer(new DataOutputStream(bytes)).request(value);
        return new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
    }

    @Test
    public void multipartSwapsAreUnambiguousOnTheWire() throws IOException {
        var positions = List.of(new BlockPos(8, 151, -20));
        var red = new BlockVariant("chisel:rubyBlock", 8);
        var blue = new BlockVariant("Ztones:tile.azurBlock", 2);
        var strip = new BuildRequest.Recolor.Row(red, blue, positions, true);
        var cover = new BuildRequest.Recolor.Row(blue, red, positions, true);
        var edit = new BuildRequest.Recolor(List.of(strip, cover));
        assertEquals(edit, new EditCodec.Reader(input(edit)).request());
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.Recolor(List.of(strip, strip)));
        var whole = new BuildRequest.Recolor.Row(red, blue, positions);
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.Recolor(List.of(whole, cover)));
        org.junit.Assert
            .assertThrows(IllegalArgumentException.class, () -> new BuildRequest.Recolor(List.of(strip, whole)));
    }
}
