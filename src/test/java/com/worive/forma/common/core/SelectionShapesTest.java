package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

public class SelectionShapesTest {

    @Test
    public void connectedPolygonBridgesSlopesWithoutExpandingTheFootprint() {
        var slope = List.of(new BlockPos(0, 1, 0), new BlockPos(4, 3, 0), new BlockPos(4, 3, 2), new BlockPos(0, 1, 2));
        var thin = cells(SelectionShapes.polygonSurface(slope, 4));
        var joined = cells(SelectionShapes.polygonSurface(slope, 4, SelectionShapes.PolygonMode.CONNECTED));
        var solid = cells(SelectionShapes.polygonSurface(slope, 4, SelectionShapes.PolygonMode.COLUMNS));
        assertEquals(15, thin.size());
        assertEquals(21, joined.size());
        assertTrue(joined.containsAll(thin));
        assertTrue(solid.containsAll(joined));
        assertEquals(45, solid.size());
        assertEquals(30, volume(SelectionShapes.polygonSurface(slope, 3, SelectionShapes.PolygonMode.COLUMNS)));
        var large = List
            .of(new BlockPos(0, 0, 0), new BlockPos(30, 255, 0), new BlockPos(30, 255, 30), new BlockPos(0, 0, 30));
        assertNull(SelectionShapes.polygonSurface(large, 256, SelectionShapes.PolygonMode.COLUMNS));
    }

    @Test
    public void faceInsetsAndBevelsPreserveTheOppositeSideAndNeverCrossTheCenter() {
        Cuboid box = new Cuboid(new BlockPos(-2, 1, -2), new BlockPos(2, 5, 2));
        for (BlockPos n : List.of(new BlockPos(1, 0, 0), new BlockPos(0, 1, 0), new BlockPos(0, 0, 1))) {
            for (int sign : new int[] { -1, 1 }) {
                BlockPos normal = n.times(sign);
                BlockPos tip = new BlockPos(0, 3, 0).add(normal.times(2));
                assertEquals(Set.of(tip), cells(SelectionShapes.faceDetail(box, normal, 2, false)));
                var slices = SelectionShapes.faceDetail(box, normal, 2, true);
                assertEquals(85, cells(slices).size());
                assertEquals(
                    1,
                    slices.get(0)
                        .volume());
                assertEquals(
                    9,
                    slices.get(1)
                        .volume());
                assertEquals(
                    75,
                    slices.get(2)
                        .volume());
                assertFalse(
                    slices.get(2)
                        .contains(tip.x, tip.y, tip.z));
                assertFalse(SelectionShapes.canDetail(box, normal, 3, true));
            }
        }
    }

    @Test
    public void polygonCoversInteriorAndOutlineAcrossHeightRange() {
        List<BlockPos> triangle = Arrays.asList(new BlockPos(0, 64, 0), new BlockPos(4, 70, 0), new BlockPos(0, 64, 4));
        List<Cuboid> boxes = SelectionShapes.polygon(triangle, 62, 63);
        Set<BlockPos> covered = cells(boxes);
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                boolean inside = x >= 0 && z >= 0 && x + z <= 4;
                assertEquals(x + ", " + z, inside, covered.contains(new BlockPos(x, 62, z)));
                assertEquals(inside, covered.contains(new BlockPos(x, 63, z)));
            }
        }
        assertEquals(30, covered.size());
        assertEquals(30, volume(boxes));
        // Columns with equal spans merge, so a rectangle becomes one box.
        List<BlockPos> square = Arrays
            .asList(new BlockPos(-3, 0, -2), new BlockPos(2, 0, -2), new BlockPos(2, 0, 1), new BlockPos(-3, 0, 1));
        assertEquals(
            1,
            SelectionShapes.polygon(square, 0, 0)
                .size());
    }

    @Test
    public void polygonExcludesConcaveNotch() {
        List<BlockPos> u = Arrays.asList(
            new BlockPos(0, 0, 0),
            new BlockPos(4, 0, 0),
            new BlockPos(4, 0, 4),
            new BlockPos(3, 0, 4),
            new BlockPos(3, 0, 1),
            new BlockPos(1, 0, 1),
            new BlockPos(1, 0, 4),
            new BlockPos(0, 0, 4));
        Set<BlockPos> covered = cells(SelectionShapes.polygon(u, 0, 0));
        assertTrue(covered.contains(new BlockPos(1, 0, 3)));
        assertFalse(covered.contains(new BlockPos(2, 0, 2)));
        assertFalse(covered.contains(new BlockPos(2, 0, 4)));
        assertEquals(22, covered.size());
    }

    @Test
    public void mergeCoversEachCellExactlyOnce() {
        Random random = new Random(7);
        Set<BlockPos> blocks = new HashSet<>();
        for (int i = 0; i < 400; i++) blocks.add(new BlockPos(random.nextInt(8), random.nextInt(8), random.nextInt(8)));
        List<Cuboid> boxes = SelectionShapes.merge(blocks);
        assertEquals(blocks, cells(boxes));
        assertEquals(blocks.size(), volume(boxes));
        assertTrue(boxes.size() < blocks.size());

        Set<BlockPos> solid = new HashSet<>();
        for (BlockPos pos : new Cuboid(new BlockPos(-2, 3, 5), new BlockPos(1, 6, 9))) solid.add(pos);
        assertEquals(
            1,
            SelectionShapes.merge(solid)
                .size());
    }

    @Test
    public void connectedStopsAtGapsAndRange() {
        Set<BlockPos> stone = new HashSet<>();
        for (int x = 0; x < 10; x++) stone.add(new BlockPos(x, 0, 0));
        stone.add(new BlockPos(0, 0, 2));
        Set<BlockPos> found = SelectionShapes.connected(new BlockPos(0, 0, 0), 3, stone::contains);
        Set<BlockPos> expected = new HashSet<>();
        for (int x = 0; x <= 3; x++) expected.add(new BlockPos(x, 0, 0));
        assertEquals(expected, found);
        assertTrue(
            SelectionShapes.connected(new BlockPos(0, 0, 1), 3, stone::contains)
                .isEmpty());
    }

    @Test
    public void wandStrokeUsesOneLimitAndRangeAroundEachSample() {
        BlockPos first = new BlockPos(0, 0, 0), second = new BlockPos(5, 0, 0);
        Set<BlockPos> samples = Set.of(first, second);
        var steps = SelectionShapes.steps(false, false, true, false);
        Set<BlockPos> result = SelectionShapes.connected(samples, 1, p -> p.z == 0, p -> false, 0, steps, 50);
        assertEquals(6, result.size());
        assertFalse(result.contains(new BlockPos(2, 0, 0)));
        assertTrue(result.contains(new BlockPos(6, 0, 0)));
        assertEquals(samples, SelectionShapes.connected(samples, 1, p -> true, p -> false, 0, steps, 2));
    }

    @Test
    public void wandSamplesKeepMetadataPairedWithTheRightBlock() {
        var samples = Map.of("stone", Set.of(0, 1), "brick", Set.of(2));
        assertTrue(SelectionShapes.Match.EXACT.matches(samples, "brick", 2, false, true));
        assertFalse(SelectionShapes.Match.EXACT.matches(samples, "brick", 1, false, true));
        assertTrue(SelectionShapes.Match.ANY_METADATA.matches(samples, "stone", 2, false, true));
        assertFalse(SelectionShapes.Match.ANY_METADATA.matches(samples, "sand", 0, false, true));
    }

    @Test
    public void matchModesCompareVariantTypeSolidityOrAir() {
        assertTrue(SelectionShapes.Match.EXACT.matches("stone", 1, "stone", 1, false, true));
        assertFalse(SelectionShapes.Match.EXACT.matches("stone", 1, "stone", 2, false, true));
        assertTrue(SelectionShapes.Match.ANY_METADATA.matches("stone", 1, "stone", 2, false, true));
        assertFalse(SelectionShapes.Match.ANY_METADATA.matches("stone", 1, "dirt", 1, false, true));
        assertTrue(SelectionShapes.Match.SOLID.matches("stone", 0, "dirt", 0, false, true));
        assertFalse(SelectionShapes.Match.SOLID.matches("stone", 0, "torch", 0, false, false));
        assertTrue(SelectionShapes.Match.NON_AIR.matches("stone", 0, "torch", 0, false, false));
        assertFalse(SelectionShapes.Match.NON_AIR.matches("stone", 0, "air", 0, true, false));
    }

    @Test
    public void stepsFollowDirectionToggles() {
        assertEquals(
            6,
            SelectionShapes.steps(true, true, true, false)
                .size());
        assertEquals(
            26,
            SelectionShapes.steps(true, true, true, true)
                .size());
        assertEquals(
            4,
            SelectionShapes.steps(false, false, true, false)
                .size());
        assertEquals(
            8,
            SelectionShapes.steps(false, false, true, true)
                .size());
        assertEquals(List.of(new BlockPos(0, 1, 0)), SelectionShapes.steps(true, false, false, true));
        // Up with horizontal and diagonal climbs a staircase but never steps down.
        for (BlockPos step : SelectionShapes.steps(true, false, true, true)) assertTrue(step.y >= 0);
    }

    @Test
    public void gapJumpsAirUpToTheGivenRun() {
        Set<BlockPos> stone = new HashSet<>(
            List.of(new BlockPos(0, 0, 0), new BlockPos(2, 0, 0), new BlockPos(5, 0, 0), new BlockPos(6, 0, 0)));
        // x = 1 and 3..4 are air, x = 7 is a different block that gaps may not cross.
        Set<BlockPos> air = new HashSet<>(List.of(new BlockPos(1, 0, 0), new BlockPos(3, 0, 0), new BlockPos(4, 0, 0)));
        List<BlockPos> line = List.of(new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0));
        BlockPos seed = new BlockPos(0, 0, 0);
        assertEquals(Set.of(seed), SelectionShapes.connected(seed, 10, stone::contains, air::contains, 0, line, 100));
        assertEquals(
            Set.of(seed, new BlockPos(2, 0, 0)),
            SelectionShapes.connected(seed, 10, stone::contains, air::contains, 1, line, 100));
        assertEquals(stone, SelectionShapes.connected(seed, 10, stone::contains, air::contains, 2, line, 100));
        assertEquals(
            Set.of(seed, new BlockPos(2, 0, 0)),
            SelectionShapes.connected(seed, 3, stone::contains, air::contains, 2, line, 100));
        assertTrue(
            SelectionShapes.connected(new BlockPos(1, 0, 0), 10, stone::contains, air::contains, 2, line, 100)
                .isEmpty());
    }

    @Test
    public void keepMergesTheCellsTheFilterAccepts() {
        List<Cuboid> kept = SelectionShapes
            .keep(List.of(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 3, 3))), pos -> pos.y < 2);
        assertEquals(1, kept.size());
        assertEquals(new BlockPos(0, 0, 0), kept.get(0).min);
        assertEquals(new BlockPos(3, 1, 3), kept.get(0).max);
    }

    @Test
    public void connectedStopsAtBlockLimit() {
        assertEquals(
            SelectionShapes.MAX_CONNECTED,
            SelectionShapes.connected(new BlockPos(0, 0, 0), SelectionShapes.MAX_RANGE, pos -> true)
                .size());
    }

    @Test
    public void columnsCountTheFootprintOnce() {
        Random random = new Random(7);
        for (int round = 0; round < 50; round++) {
            List<Cuboid> boxes = new ArrayList<>();
            Set<BlockPos> footprint = new HashSet<>();
            for (int i = 0; i < 4; i++) {
                BlockPos a = new BlockPos(random.nextInt(12) - 6, random.nextInt(4), random.nextInt(12) - 6);
                Cuboid box = new Cuboid(a, a.add(new BlockPos(random.nextInt(5), 0, random.nextInt(5))));
                boxes.add(box);
                for (BlockPos pos : box) footprint.add(new BlockPos(pos.x, 0, pos.z));
            }
            assertEquals(footprint.size(), SelectionShapes.columns(boxes));
        }
    }

    private static Set<BlockPos> cells(List<Cuboid> boxes) {
        Set<BlockPos> cells = new HashSet<>();
        for (Cuboid box : boxes) for (BlockPos pos : box) cells.add(pos);
        return cells;
    }

    private static long volume(List<Cuboid> boxes) {
        long volume = 0;
        for (Cuboid box : boxes) volume += box.volume();
        return volume;
    }

    @Test
    public void ellipsoidMatchesShapeVoxelizationAndClipsToWorld() {
        BlockPos center = new BlockPos(10, 1, -4);
        List<Cuboid> boxes = SelectionShapes.solid(false, center, 2, 3, 2, 0, 256);
        Set<BlockPos> expected = new HashSet<>();
        for (BlockPos cell : new Shape(Shape.Type.ELLIPSOID, Shape.Fill.SOLID, Shape.Anchor.CENTER, 5, 7, 5)
            .blocks(center)) if (cell.y >= 0) expected.add(cell);
        assertEquals(expected, cells(boxes));
        assertTrue(expected.contains(center));
        assertTrue(expected.contains(new BlockPos(12, 1, -4)));
        assertFalse(expected.contains(new BlockPos(12, 4, -4)));
        assertEquals(volume(boxes), expected.size());
        // The sphere is a hair wider than its radius, so axis points at the radius are inside.
        assertTrue(cells(SelectionShapes.solid(false, center, 5, 5, 5, 0, 256)).contains(new BlockPos(15, 1, -4)));
        assertNull(SelectionShapes.solid(true, center, 30, 0, 30, 64, 256));
    }

    @Test
    public void cylinderRisesFromTheCenterBlock() {
        BlockPos center = new BlockPos(0, 10, 0);
        Set<BlockPos> covered = cells(SelectionShapes.solid(true, center, 3, 0, 3, 4, 256));
        assertTrue(covered.contains(new BlockPos(3, 10, 0)));
        assertTrue(covered.contains(new BlockPos(0, 13, 3)));
        assertFalse(covered.contains(new BlockPos(0, 9, 0)));
        assertFalse(covered.contains(new BlockPos(0, 14, 0)));
        assertFalse(covered.contains(new BlockPos(3, 10, 3)));
        assertEquals(4 * cells(SelectionShapes.solid(true, center, 3, 0, 3, 1, 256)).size(), covered.size());
        assertEquals(1, cells(SelectionShapes.solid(true, new BlockPos(0, 255, 0), 0, 0, 0, 5, 256)).size());
    }

    @Test
    public void chunksCoverWholeColumnsOfNeighboringChunks() {
        List<Cuboid> one = SelectionShapes.chunks(new BlockPos(-1, 70, 17), 0, 256);
        assertEquals(1, one.size());
        assertEquals(new BlockPos(-16, 0, 16), one.get(0).min);
        assertEquals(new BlockPos(-1, 255, 31), one.get(0).max);
        List<Cuboid> nine = SelectionShapes.chunks(new BlockPos(-1, 70, 17), 1, 256);
        assertEquals(1, nine.size());
        assertEquals(new BlockPos(-32, 0, 0), nine.get(0).min);
        assertEquals(new BlockPos(15, 255, 47), nine.get(0).max);
    }

    @Test
    public void convexHullFillsTheTetrahedronAndNeedsAVolume() {
        List<BlockPos> corners = Arrays
            .asList(new BlockPos(0, 0, 0), new BlockPos(4, 0, 0), new BlockPos(0, 4, 0), new BlockPos(0, 0, 4));
        Set<BlockPos> covered = cells(SelectionShapes.convex(corners, 256));
        Set<BlockPos> expected = new HashSet<>();
        for (int x = 0; x <= 4; x++) for (int y = 0; y <= 4; y++)
            for (int z = 0; z <= 4; z++) if (x + y + z <= 4) expected.add(new BlockPos(x, y, z));
        assertEquals(expected, covered);
        assertEquals(35, covered.size());

        // Points inside the hull change nothing, and the eight cube corners fill the whole cube.
        List<BlockPos> cube = new ArrayList<>();
        for (int i = 0; i < 8; i++) cube.add(new BlockPos(i & 1, (i >> 1 & 1) * 3, (i >> 2 & 1) * 2 - 5));
        cube.add(new BlockPos(0, 1, -4));
        assertEquals(2 * 4 * 3, cells(SelectionShapes.convex(cube, 256)).size());

        List<BlockPos> flat = Arrays
            .asList(new BlockPos(0, 5, 0), new BlockPos(4, 5, 0), new BlockPos(0, 5, 4), new BlockPos(4, 5, 4));
        assertFalse(SelectionShapes.hullSpansVolume(flat));
        assertNull(SelectionShapes.convex(flat, 256));
        assertNull(
            SelectionShapes.convex(
                Arrays.asList(
                    new BlockPos(0, 0, 0),
                    new BlockPos(500, 60, 500),
                    new BlockPos(0, 60, 500),
                    new BlockPos(500, 0, 0)),
                256));
    }
}
