package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.worive.forma.common.core.BlockPath.Cell;
import com.worive.forma.common.core.BlockPath.Curve;
import com.worive.forma.common.core.BlockPath.Pin;
import com.worive.forma.common.core.BlockPath.Step;

public class BlockPathTest {

    @Test
    public void surfaceMatchesUnequalProfilesByDistanceAndClipsThickness() {
        BlockPath path = new BlockPath(6, false, true).withSurface(new PathSurface(3, 3));
        List<Pin> pins = BlockPath.pins(
            List.of(
                new BlockPos(0, 0, 0),
                new BlockPos(1, 0, 0),
                new BlockPos(8, 0, 0),
                new BlockPos(0, 0, 4),
                new BlockPos(8, 0, 4)));
        var cells = path.cells(pins, new Selection(), 4);
        assertEquals(9 * 5 * 2, cells.size());
        assertEquals(
            1,
            cells.get(new BlockPos(1, 0, 0))
                .pin());
        assertEquals(
            4,
            cells.get(new BlockPos(8, 1, 4))
                .pin());
        assertEquals(
            9 * 5 * 3,
            path.cells(pins, null, 0)
                .size());
    }

    @Test
    public void surfaceThickensVerticalSheetsSidewaysAndRejectsExcessWork() {
        BlockPath path = new BlockPath(0, false, false).withSurface(new PathSurface(2, 2));
        List<BlockPos> wall = List
            .of(new BlockPos(0, 1, 0), new BlockPos(0, 1, 6), new BlockPos(0, 5, 0), new BlockPos(0, 5, 6));
        assertEquals(
            70,
            path.blocks(wall)
                .size());
        assertTrue(
            path.blocks(wall)
                .contains(new BlockPos(1, 5, 6)));
        assertTrue(
            path.blocks(wall.subList(0, 3))
                .isEmpty());
        List<BlockPos> large = List
            .of(new BlockPos(0, 0, 0), new BlockPos(200, 0, 0), new BlockPos(0, 0, 400), new BlockPos(200, 0, 400));
        assertTrue(BlockPath.fits(large));
        assertNull(
            path.withSurface(new PathSurface(2, 12))
                .cells(BlockPath.pins(large), null, 0));
    }

    @Test
    public void smoothSurfaceKeepsBothProfilesIndependent() {
        BlockPath path = new BlockPath(0, true, false);
        List<Pin> pins = BlockPath.pins(
            List.of(
                new BlockPos(0, 0, 0),
                new BlockPos(3, 3, 0),
                new BlockPos(8, 0, 0),
                new BlockPos(0, 0, 4),
                new BlockPos(8, 3, 4)));
        var first = path.centerline(pins.subList(0, 3));
        var surface = path.withSurface(new PathSurface(3, 1));
        assertEquals(
            first,
            surface.centerline(pins)
                .subList(0, first.size()));
        var cells = surface.cells(pins, null, 0);
        for (Pin pin : pins) assertTrue(cells.containsKey(pin.pos()));
    }

    @Test
    public void deckWidthIncludesBothEdgesAndLeavesBothEndsOpen() {
        BlockPath path = new BlockPath(6, false, true).withStepped(true);
        List<Pin> pins = List.of(new Pin(new BlockPos(0, 7, 0), 0), new Pin(new BlockPos(8, 7, 0)));
        for (int radius = 1; radius <= BlockPath.MAX_RADIUS; radius++) {
            PathDeck deck = new PathDeck(radius, true);
            Map<BlockPos, Cell> cells = path.cells(pins, new Selection(), 9, deck);
            assertEquals(9 * (deck.width() + 2), cells.size());
            for (int x = 0; x <= 8; x++) {
                for (int z = -radius; z <= radius; z++) {
                    boolean edge = Math.abs(z) == radius;
                    assertEquals(new Cell(x < 4 ? 0 : 1, Step.BLOCK, -1, edge), cells.get(new BlockPos(x, 7, z)));
                    assertEquals(edge, cells.containsKey(new BlockPos(x, 8, z)));
                }
            }
            assertEquals(
                9 * deck.width(),
                path.cells(pins, new Selection(), 8, deck)
                    .size());
        }
    }

    @Test
    public void smoothDeckKeepsTheLaneClearAndFillsTheOutsideOfTheBend() {
        BlockPath path = new BlockPath(0, true, false);
        List<BlockPos> points = List.of(new BlockPos(0, 7, 0), new BlockPos(16, 7, 0), new BlockPos(16, 7, 16));
        Map<BlockPos, Cell> cells = path.cells(BlockPath.pins(points), null, 0, new PathDeck(2, true));
        for (BlockPos center : path.blocks(points)) {
            assertFalse(
                cells.get(center)
                    .edge());
            assertFalse(cells.containsKey(new BlockPos(center.x, 8, center.z)));
        }
        for (int offset = -2; offset <= 2; offset++) {
            assertEquals(
                Math.abs(offset) == 2,
                cells.get(new BlockPos(0, 7, offset))
                    .edge());
            assertEquals(
                Math.abs(offset) == 2,
                cells.get(new BlockPos(16 + offset, 7, 16))
                    .edge());
        }
        assertTrue(
            cells.get(new BlockPos(18, 7, -1))
                .edge());
        assertTrue(cells.containsKey(new BlockPos(18, 8, -1)));
        assertFalse(
            cells.get(new BlockPos(15, 7, 1))
                .edge());
        assertFalse(cells.containsKey(new BlockPos(-1, 7, 0)));
        assertFalse(cells.containsKey(new BlockPos(16, 7, 17)));
    }

    @Test
    public void narrowShallowDeckHasCurbsOnBothSidesAtEveryColumn() {
        BlockPath path = new BlockPath(0, false, false);
        List<BlockPos> points = List.of(new BlockPos(0, 1, 0), new BlockPos(10, 1, 1));
        Map<BlockPos, Cell> cells = path.cells(BlockPath.pins(points), null, 0, new PathDeck(1, true));
        for (int x = 0; x <= 10; x++) {
            assertTrue(cells.containsKey(new BlockPos(x, 2, -1)) || cells.containsKey(new BlockPos(x, 2, 0)));
            assertTrue(cells.containsKey(new BlockPos(x, 2, 1)) || cells.containsKey(new BlockPos(x, 2, 2)));
        }
    }

    @Test
    public void narrowDiagonalDeckKeepsAFaceConnectedLaneBetweenCurbs() {
        BlockPath path = new BlockPath(0, false, false);
        List<BlockPos> points = List.of(new BlockPos(0, 1, 0), new BlockPos(10, 1, 10));
        Map<BlockPos, Cell> cells = path.cells(BlockPath.pins(points), null, 0, new PathDeck(1, true));
        for (BlockPos center : path.blocks(points)) assertFalse(
            cells.get(center)
                .edge());
    }

    @Test
    public void slopingDiagonalDeckHasOnlyOneSurfacePerColumnAndHonorsLimits() {
        BlockPath path = new BlockPath(0, false, false);
        List<Pin> pins = BlockPath.pins(List.of(new BlockPos(0, 1, 0), new BlockPos(12, 4, 12)));
        PathDeck deck = new PathDeck(2, false);
        Map<BlockPos, Cell> cells = path.cells(pins, null, 0, deck);
        for (int x = 2; x <= 10; x++) {
            for (int dz = -3; dz <= 3; dz++) {
                int y = (int) Math.round(1 + (2 * x + dz) / 8.0);
                assertEquals(
                    Math.abs(dz) == 3,
                    cells.get(new BlockPos(x, y, x + dz))
                        .edge());
            }
        }
        assertEquals(
            cells.size(),
            cells.keySet()
                .stream()
                .map(p -> new BlockPos(p.x, 0, p.z))
                .distinct()
                .count());
        List<Pin> tooLong = List.of(pins.get(0), new Pin(new BlockPos(BlockPath.MAX_LENGTH + 1, 1, 0)));
        assertTrue(
            path.cells(tooLong, null, 0, deck)
                .isEmpty());
    }

    @Test
    public void segmentsConnectFaceByFaceAndPinEveryPoint() {
        List<BlockPos> pins = List.of(new BlockPos(0, 3, 0), new BlockPos(4, 7, 4), new BlockPos(9, 7, 0));
        List<BlockPos> blocks = new BlockPath(0, false, false).blocks(pins, new Selection(), 256);
        assertTrue(blocks.containsAll(pins));
        for (int i = 1; i < blocks.size(); i++) {
            BlockPos a = blocks.get(i - 1);
            BlockPos b = blocks.get(i);
            assertEquals(1, Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z));
        }
    }

    @Test
    public void smoothCurvePassesThroughThePinsAndRoundsCorners() {
        List<BlockPos> pins = List.of(new BlockPos(0, 16, 0), new BlockPos(16, 16, 0), new BlockPos(16, 16, 16));
        List<BlockPos> straight = new BlockPath(0, false, false).blocks(pins, new Selection(), 256);
        List<BlockPos> smooth = new BlockPath(0, true, false).blocks(pins, new Selection(), 256);
        assertTrue(smooth.containsAll(pins));
        assertTrue(
            smooth.stream()
                .anyMatch(cell -> cell.z < 0));
        assertTrue(
            straight.stream()
                .allMatch(cell -> cell.z >= 0));
    }

    @Test
    public void smoothTangentsChangeOnlyTheirOwnSpan() {
        BlockPos start = new BlockPos(0, 16, 0);
        BlockPos corner = new BlockPos(16, 16, 0);
        BlockPos end = new BlockPos(16, 16, 16);
        BlockPath path = new BlockPath(0, true, false);
        List<Pin> flat = List.of(new Pin(start), new Pin(corner, Pin.INHERIT, 0, 0), new Pin(end));
        List<Pin> bent = List.of(new Pin(start), new Pin(corner, Pin.INHERIT, BlockPath.MAX_STRENGTH, 0), new Pin(end));
        List<BlockPos> flatCells = List.copyOf(
            path.cells(flat, null, 0)
                .keySet());
        List<BlockPos> bentCells = List.copyOf(
            path.cells(bent, null, 0)
                .keySet());

        assertTrue(bentCells.containsAll(List.of(start, corner, end)));
        assertConnected(bentCells);
        assertFalse(
            flatCells.stream()
                .anyMatch(cell -> cell.z < 0));
        assertTrue(
            bentCells.stream()
                .anyMatch(cell -> cell.z < 0));
        assertEquals(
            flatCells.stream()
                .filter(cell -> cell.z > 0)
                .toList(),
            bentCells.stream()
                .filter(cell -> cell.z > 0)
                .toList());
        BlockPath sag = path.withCurve(Curve.SAG);
        assertEquals(sag.cells(flat, null, 0), sag.cells(bent, null, 0));
    }

    @Test
    public void hollowFootprintSkipsTheInteriorAndPreviewMatchesClippedPlacement() {
        BlockPos start = new BlockPos(1, 4, 8);
        List<BlockPos> pins = List.of(start, new BlockPos(12, 4, 8));
        Selection selection = new Selection();
        selection.commit(new Cuboid(start, new BlockPos(10, 5, 10)), false);
        BlockPath solid = new BlockPath(2, false, false);
        BlockPath hollow = new BlockPath(2, false, true);
        BlockPos interior = new BlockPos(4, 4, 8);
        List<BlockPos> blocks = hollow.blocks(pins, selection, 5);
        assertTrue(
            solid.blocks(pins, selection, 5)
                .contains(interior));
        assertFalse(blocks.contains(interior));
        assertTrue(blocks.contains(new BlockPos(4, 4, 10)));
        assertTrue(
            blocks.stream()
                .allMatch(cell -> cell.y == 4 && cell.x <= 10));
        assertEquals(
            blocks.size(),
            hollow.preview(pins, selection, 5)
                .count());
    }

    @Test
    public void refusesPointsThatWouldExtendThePathPastTheBudget() {
        BlockPos start = new BlockPos(0, 20, 0);
        BlockPos end = new BlockPos(BlockPath.MAX_LENGTH - 6, 20, 0);
        assertTrue(BlockPath.canAppend(List.of(start, end), new BlockPos(end.x, 23, 3)));
        assertFalse(BlockPath.canAppend(List.of(start, end), new BlockPos(end.x, 23, 4)));
        assertFalse(BlockPath.canAppend(List.of(start, end), end));
        assertTrue(
            new BlockPath(1, false, false)
                .blocks(List.of(start, new BlockPos(BlockPath.MAX_LENGTH + 1, 20, 0)), new Selection(), 256)
                .isEmpty());
    }

    @Test
    public void sagHangsACatenaryBetweenPinsAndArchesWhenInverted() {
        List<BlockPos> pins = List.of(new BlockPos(0, 40, 0), new BlockPos(20, 40, 0));
        BlockPath sag = new BlockPath(0, Curve.SAG, false, 25, false, false);
        List<BlockPos> hanging = sag.blocks(pins, new Selection(), 256);
        assertTrue(hanging.containsAll(pins));
        assertConnected(hanging);
        // A quarter-span sag drops 5 blocks at mid-span.
        assertEquals(35, lowest(hanging, 10));
        assertEquals(
            35,
            hanging.stream()
                .mapToInt(cell -> cell.y)
                .min()
                .getAsInt());
        // A catenary is flatter at its bottom than a V: the quarter points sit well below the chord's midpoint drop.
        assertTrue(lowest(hanging, 5) < 38);
        assertEquals(lowest(hanging, 5), lowest(hanging, 15));

        List<BlockPos> arch = sag.withInverted(true)
            .blocks(pins, new Selection(), 256);
        assertTrue(arch.containsAll(pins));
        assertEquals(
            45,
            arch.stream()
                .mapToInt(cell -> cell.y)
                .max()
                .getAsInt());
        assertEquals(
            List.of(pins.get(0), new BlockPos(1, 40, 0)),
            sag.withSlack(0)
                .blocks(pins)
                .subList(0, 2));
    }

    @Test
    public void pinRadiusOverridesBlendAlongTheSegmentAndCellsBelongToTheNearestPin() {
        List<Pin> pins = List.of(new Pin(new BlockPos(0, 20, 0)), new Pin(new BlockPos(12, 20, 0), 2));
        Map<BlockPos, Cell> cells = new BlockPath(0, false, false).cells(pins, new Selection(), 256);
        assertTrue(cells.containsKey(new BlockPos(12, 22, 0)));
        assertFalse(cells.containsKey(new BlockPos(1, 21, 0)));
        assertEquals(
            0,
            cells.get(new BlockPos(2, 20, 0))
                .pin());
        assertEquals(
            1,
            cells.get(new BlockPos(10, 20, 0))
                .pin());
    }

    @Test
    public void stepsPutUphillStairsOnColumnTopsAndSlabsOnHumps() {
        BlockPath stepped = new BlockPath(0, false, false).withStepped(true);
        Map<BlockPos, Cell> climb = stepped
            .cells(List.of(new Pin(new BlockPos(0, 10, 0)), new Pin(new BlockPos(3, 13, 0))), null, 0);
        for (int x = 1; x <= 3; x++) {
            assertEquals(new Cell(x < 2 ? 0 : 1, Step.STAIRS, 5), climb.get(new BlockPos(x, 10 + x, 0)));
            assertEquals(
                Step.BLOCK,
                climb.get(new BlockPos(x, 9 + x, 0))
                    .step());
        }
        assertEquals(
            Step.BLOCK,
            climb.get(new BlockPos(0, 10, 0))
                .step());

        // Walking the same slope the other way still ascends east; along Z the stairs face south or north.
        Map<BlockPos, Cell> descent = stepped
            .cells(List.of(new Pin(new BlockPos(3, 13, 0)), new Pin(new BlockPos(0, 10, 0))), null, 0);
        assertEquals(
            List.of(5, 5),
            descent.values()
                .stream()
                .filter(cell -> cell.step() == Step.STAIRS)
                .map(Cell::facing)
                .toList());
        Map<BlockPos, Cell> north = stepped
            .cells(List.of(new Pin(new BlockPos(0, 10, 0)), new Pin(new BlockPos(0, 12, -2))), null, 0);
        assertEquals(
            List.of(2),
            north.values()
                .stream()
                .filter(cell -> cell.step() == Step.STAIRS)
                .map(Cell::facing)
                .toList());

        Map<BlockPos, Cell> hump = stepped.cells(
            BlockPath.pins(
                List.of(
                    new BlockPos(0, 10, 0),
                    new BlockPos(1, 11, 0),
                    new BlockPos(1, 10, 0),
                    new BlockPos(2, 10, 0))),
            null,
            0);
        assertEquals(
            Step.SLAB,
            hump.get(new BlockPos(1, 11, 0))
                .step());

        // A gentle slope steps once, at the column where it rises.
        Map<BlockPos, Cell> gentle = stepped
            .cells(List.of(new Pin(new BlockPos(0, 10, 0)), new Pin(new BlockPos(4, 11, 0))), null, 0);
        assertEquals(
            1,
            gentle.values()
                .stream()
                .filter(cell -> cell.step() == Step.STAIRS)
                .count());

        assertTrue(
            stepped.withRadius(1)
                .cells(List.of(new Pin(new BlockPos(0, 10, 0)), new Pin(new BlockPos(3, 13, 0))), null, 0)
                .values()
                .stream()
                .allMatch(cell -> cell.step() == Step.BLOCK));
    }

    @Test
    public void stepFamiliesMapToVanillaStairsAndSlabs() {
        StepBlocks bricks = StepBlocks.of(new BlockVariant("minecraft:stonebrick", 0));
        assertEquals(new BlockVariant("minecraft:stone_brick_stairs", 0), bricks.stairs(5));
        assertEquals(new BlockVariant("minecraft:stone_brick_stairs", 1), bricks.stairs(4));
        assertEquals(new BlockVariant("minecraft:stone_brick_stairs", 2), bricks.stairs(3));
        assertEquals(new BlockVariant("minecraft:stone_brick_stairs", 3), bricks.stairs(2));
        assertEquals(new BlockVariant("minecraft:stone_slab", 5), bricks.slab());
        assertEquals(
            new BlockVariant("minecraft:wooden_slab", 5),
            StepBlocks.of(new BlockVariant("minecraft:planks", 5))
                .slab());
        assertNull(StepBlocks.of(new BlockVariant("minecraft:stone", 0)));
        assertNull(StepBlocks.of(new BlockVariant("minecraft:stonebrick", 1)));
    }

    private static int lowest(List<BlockPos> cells, int x) {
        return cells.stream()
            .filter(cell -> cell.x == x)
            .mapToInt(cell -> cell.y)
            .min()
            .getAsInt();
    }

    private static void assertConnected(List<BlockPos> blocks) {
        for (int i = 1; i < blocks.size(); i++) {
            BlockPos a = blocks.get(i - 1);
            BlockPos b = blocks.get(i);
            assertEquals(1, Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z));
        }
    }
}
