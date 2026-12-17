package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.PlaceShape;
import com.worive.forma.common.core.Shape.Anchor;
import com.worive.forma.common.core.Shape.Fill;
import com.worive.forma.common.core.Shape.Preview;
import com.worive.forma.common.core.Shape.Type;
import com.worive.forma.common.core.ShapeRepeat.Direction;

public class ShapeTest {

    private static final BlockPos POINT = new BlockPos(-16, 10, -1);

    @Test
    public void pickBaysInBothDirectionsWithGaps() {
        Cuboid first = new Cuboid(POINT, POINT.add(new BlockPos(1, 2, 3)));
        for (Direction direction : Direction.values()) {
            ShapeRepeat group = new ShapeRepeat(5, direction, 2);
            for (int i = 1; i <= 5; i++) {
                Cuboid box = group.bayBounds(first, i);
                assertEquals(i, group.bayAt(first, box.min));
                assertEquals(i, group.bayAt(first, box.max));
                assertEquals(0, group.bayAt(first, box.max.add(new BlockPos(1, 0, 0))));
                assertEquals(0, group.bayAt(first, box.min.add(new BlockPos(0, -1, 0))));
                assertEquals(0, group.bayAt(first, box.max.add(new BlockPos(0, 0, 1))));
            }
        }
    }

    @Test
    public void archTrimStartsAtTheSpringAndExcludesSolidInfill() {
        for (int bays : new int[] { 1, 3 }) {
            Type type = bays == 1 ? Type.ARCH : Type.ARCADE;
            int width = bays == 1 ? 9 : 24;
            Shape hollow = new Shape(type, Fill.HOLLOW, Anchor.MIN_CORNER, width, 9, 2, bays);
            Shape solid = new Shape(type, Fill.SOLID, Anchor.MIN_CORNER, width, 9, 2, bays);
            // Both profiles spring at y=4, including the shared piers of the 8/7/8 arcade.
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < 9; y++) {
                    boolean expected = y >= 4 && hollow.contains(x, y, 0);
                    assertEquals(expected, hollow.trim(x, y, 0));
                    assertEquals(expected, solid.trim(x, y, 1));
                    if (expected) assertTrue(solid.contains(x, y, 1));
                }
            }
            assertTrue(solid.trim(0, 4, 0));
            assertTrue(solid.trim(1, 4, 0));
            assertFalse(solid.trim(0, 5, 0));
        }
    }

    @Test
    public void wallTrimSpansPiersAndOpeningsWithinLocalBounds() {
        for (Type type : new Type[] { Type.WINDOW_WALL, Type.DOOR_WALL, Type.BOX }) {
            Shape shape = new Shape(type, Fill.SOLID, Anchor.MIN_CORNER, 9, 5, 2);
            for (int x = -1; x <= 9; x++) {
                for (int y = -1; y <= 5; y++) {
                    for (int z = -1; z <= 2; z++) {
                        boolean band = type.wall() && (y == 4 || type == Type.WINDOW_WALL && y == 0);
                        assertEquals(band && shape.contains(x, y, z), shape.trim(x, y, z));
                    }
                }
            }
        }
    }

    @Test
    public void repeatedTrimTracksRotatedAndMirroredLintelsAcrossSkippedBays() {
        Shape doors = new Shape(Type.DOOR_WALL, Fill.SOLID, Anchor.BASE_CENTER, 9, 5, 2, 2);
        BlockPos pin = new BlockPos(-16, 110, -1);
        for (Direction direction : Direction.values()) {
            for (int opening = 0; opening <= 3; opening++) {
                ShapeRepeat row = new ShapeRepeat(3, direction, 2, opening);
                BlockTransform turn = BlockTransform.NONE.rotated(0, -1)
                    .mirrored(2);
                List<BlockPos> original = doors.blocks(pin);
                List<BlockPos> placed = row.blocks(doors, pin, turn, 256, 1000);
                HashSet<BlockPos> expected = new HashSet<>();
                for (int i = 0; i < placed.size(); i++) {
                    if (original.get(i % original.size()).y == pin.y + 4) expected.add(placed.get(i));
                }
                assertEquals(18 * row.occupied(), expected.size());
                assertEquals(expected, row.trimBlocks(doors, pin, turn));
            }
        }
    }

    @Test
    public void openBaysMatchTheCorrespondingSlicesOfARotatedGroup() {
        Shape arch = new Shape(Type.ARCH, Fill.HOLLOW, Anchor.BASE_CENTER, 7, 5, 2);
        BlockTransform turn = BlockTransform.NONE.rotated(1, 1);
        BlockPos pin = new BlockPos(-16, 110, -1);
        int size = arch.blockCount();
        for (Direction direction : Direction.values()) {
            ShapeRepeat group = new ShapeRepeat(5, direction, 3);
            List<BlockPos> all = group.blocks(arch, pin, turn, 256, 5 * size);
            for (int bay = 1; bay <= 5; bay++) {
                ShapeRepeat open = group.withOpening(bay);
                var expected = new java.util.ArrayList<>(all);
                expected.subList((bay - 1) * size, bay * size)
                    .clear();
                assertEquals(expected, open.blocks(arch, pin, turn, 256, 4 * size));
                assertNull(open.blocks(arch, pin, turn, 256, 4 * size - 1));
                Cuboid box = open.bounds(arch, pin, turn);
                for (BlockPos cell : expected) assertTrue(box.contains(cell.x, cell.y, cell.z));
                assertEquals(group, open.withOpening(0));
            }
            assertEquals(
                0,
                group.withOpening(5)
                    .resized(4)
                    .opening());
            assertEquals(
                2,
                group.withOpening(2)
                    .resized(4)
                    .opening());
            assertEquals(
                0,
                group.withOpening(1)
                    .resized(1)
                    .opening());
            assertThrows(IllegalArgumentException.class, () -> group.withOpening(6));
        }
    }

    @Test
    public void repeatUsesSignedWorldSpanAndIncludesTheSourceExactlyOnce() {
        Shape arch = new Shape(Type.ARCH, Fill.HOLLOW, Anchor.BASE_CENTER, 7, 5, 2);
        List<BlockPos> source = arch.blocks(POINT);
        assertEquals(source, ShapeRepeat.SINGLE.blocks(arch, POINT, BlockTransform.NONE, 256, source.size()));
        for (Direction direction : List.of(Direction.EAST, Direction.WEST)) {
            ShapeRepeat row = new ShapeRepeat(3, direction, 2);
            Cuboid bounds = row.bounds(arch, POINT, BlockTransform.NONE);
            assertEquals(25, bounds.max.x - bounds.min.x + 1);
            List<BlockPos> cells = row.blocks(arch, POINT, BlockTransform.NONE, 256, source.size() * 3);
            assertEquals(source.size() * 3, new HashSet<>(cells).size());
            assertEquals(
                cells.size(),
                Shape.previewCells(cells)
                    .count());
            for (int i = 0; i < cells.size(); i++) {
                int dx = (direction == Direction.EAST ? 9 : -9) * (i / source.size());
                assertEquals(
                    source.get(i % source.size())
                        .add(new BlockPos(dx, 0, 0)),
                    cells.get(i));
            }
        }
        BlockTransform turn = BlockTransform.NONE.rotated(1, 1);
        ShapeRepeat joined = new ShapeRepeat(2, Direction.EAST, 0);
        List<BlockPos> cells = joined.blocks(arch, POINT, turn, 256, 200);
        for (int i = 0; i < source.size(); i++) {
            BlockPos landed = turn.apply(source.get(i), arch.bounds(POINT));
            assertEquals(landed, cells.get(i));
            assertEquals(landed.add(new BlockPos(2, 0, 0)), cells.get(i + source.size()));
        }
        assertEquals(4, joined.bounds(arch, POINT, turn).max.x - joined.bounds(arch, POINT, turn).min.x + 1);
    }

    @Test
    public void repeatsRejectPartialGroupsAndCountOccupiedCellsBeforeExpansion() {
        assertThrows(IllegalArgumentException.class, () -> new ShapeRepeat(0, Direction.UP, 0));
        assertThrows(IllegalArgumentException.class, () -> new ShapeRepeat(2, Direction.SOUTH, -1));
        assertThrows(IllegalArgumentException.class, () -> new ShapeRepeat(Integer.MAX_VALUE, Direction.DOWN, 0));
        assertThrows(IllegalArgumentException.class, () -> new ShapeRepeat(3, Direction.EAST, Integer.MAX_VALUE));
        Shape box = new Shape(Type.BOX, Fill.SOLID, Anchor.MIN_CORNER, 64, 16, 64);
        int limit = PlaceShape.MAX_REVISION_CELLS;
        ShapeRepeat pair = new ShapeRepeat(2, Direction.EAST, 0);
        assertEquals(
            limit,
            pair.blocks(box, POINT, BlockTransform.NONE, 256, limit)
                .size());
        assertNull(pair.blocks(box, POINT, BlockTransform.NONE, 256, limit - 1));
        for (int x : new int[] { Integer.MIN_VALUE, 29_999_900, Integer.MAX_VALUE })
            assertNull(pair.blocks(box, new BlockPos(x, 0, 0), BlockTransform.NONE, 256, limit));
        assertNull(new ShapeRepeat(2, Direction.UP, 1).blocks(box, POINT, BlockTransform.NONE, 42, limit));
        assertNull(new ShapeRepeat(2, Direction.DOWN, 0).blocks(box, POINT, BlockTransform.NONE, 256, limit));
        Shape hollow = new Shape(Type.BOX, Fill.HOLLOW, Anchor.MIN_CORNER, 100, 100, 100);
        assertEquals(
            2 * hollow.blockCount(),
            pair.blocks(hollow, POINT, BlockTransform.NONE, 256, limit)
                .size());
    }

    @Test
    public void windowAndDoorOpeningsSpanTheFullDepthWithSingleSharedPiers() {
        for (int count = 1; count <= Shape.MAX_BAYS; count++) {
            for (int width = count * 2 + 1; width <= Shape.MAX_SIZE; width++) {
                Shape windows = new Shape(Type.WINDOW_WALL, Fill.SOLID, Anchor.MIN_CORNER, width, 5, 3, count);
                Shape doors = new Shape(Type.DOOR_WALL, Fill.SOLID, Anchor.MIN_CORNER, width, 5, 3, count);
                int lastPier = 0;
                int spans = 0;
                for (int x = 0; x < width; x++) {
                    assertTrue(windows.contains(x, 0, 0));
                    assertTrue(windows.contains(x, 4, 1));
                    assertTrue(doors.contains(x, 4, 2));
                    boolean pier = doors.contains(x, 0, 0);
                    assertEquals(pier, windows.contains(x, 1, 2));
                    assertEquals(pier, doors.contains(x, 3, 1));
                    if (!pier || x == 0) continue;
                    spans++;
                    int pitch = x - lastPier;
                    assertTrue(pitch >= 2 && pitch >= (width - 1) / count && pitch <= (width - 1 + count - 1) / count);
                    lastPier = x;
                }
                assertEquals(width - 1, lastPier);
                assertEquals(count, spans);
            }
        }
    }

    @Test
    public void wallPreviewAndPlacementOmitOpeningsAndRespectSelectionAndBuildHeight() {
        Shape windows = new Shape(Type.WINDOW_WALL, Fill.SOLID, Anchor.MIN_CORNER, 5, 4, 1, 2);
        Selection selection = new Selection();
        selection.commit(new Cuboid(POINT, POINT.add(new BlockPos(3, 3, 0))), false);
        assertEquals(
            16,
            windows.blocks(POINT)
                .size());
        List<BlockPos> blocks = windows.blocks(POINT, selection, 13);
        assertEquals(8, blocks.size());
        assertFalse(blocks.contains(POINT.add(new BlockPos(1, 1, 0))));
        assertFalse(blocks.contains(POINT.add(new BlockPos(4, 0, 0))));
        assertEquals(
            blocks,
            windows.preview(POINT, selection, 13)
                .surface()
                .stream()
                .map(Shape.Surface::position)
                .toList());
    }

    @Test
    public void gableHasTwoEavesAnOpenInteriorAndAnEvenOrOddRidge() {
        for (int width : new int[] { 9, 10 }) {
            Shape roof = new Shape(Type.GABLE, Fill.HOLLOW, Anchor.MIN_CORNER, width, 5, 6);
            Shape solid = new Shape(Type.GABLE, Fill.SOLID, Anchor.MIN_CORNER, width, 5, 6);
            assertEquals(
                width * 6,
                roof.blocks(POINT)
                    .size());
            for (int x = 0; x < width; x++) {
                int top = Math.min(x, width - x - 1);
                for (int y = 0; y < 5; y++) {
                    assertEquals(y == top, roof.contains(x, y, 0));
                    assertEquals(y <= top, solid.contains(x, y, 5));
                }
            }
        }
    }

    @Test
    public void hipRidgeFollowsTheLongAxisAndShedRisesOnlyOneWay() {
        Shape hip = new Shape(Type.HIP, Fill.HOLLOW, Anchor.BASE_CENTER, 7, 4, 13);
        Shape turned = new Shape(Type.HIP, Fill.HOLLOW, Anchor.BASE_CENTER, 13, 4, 7);
        Shape shed = new Shape(Type.SHED, Fill.HOLLOW, Anchor.BASE_CENTER, 7, 7, 13);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 13; z++) {
            int top = Math.min(Math.min(x, 6 - x), Math.min(z, 12 - z));
            assertTrue(hip.contains(x, top, z));
            assertTrue(turned.contains(z, top, x));
            assertTrue(shed.contains(x, x, z));
        }
        assertEquals(
            91,
            hip.blocks(POINT)
                .size());
        assertEquals(
            91,
            shed.blocks(POINT)
                .size());
    }

    @Test
    public void steepRoofsCoverEveryLevelAndPreviewOnlyAllowedBlocks() {
        Selection selection = new Selection();
        selection.commit(new Cuboid(POINT, POINT.add(new BlockPos(4, 20, 2))), false);
        for (Type type : List.of(Type.GABLE, Type.HIP, Type.SHED, Type.BARREL)) {
            Shape roof = new Shape(type, Fill.HOLLOW, Anchor.MIN_CORNER, 7, 17, 7);
            for (int y = 0; y < 17; y++) {
                boolean occupied = false;
                for (int x = 0; x < 7; x++) occupied |= roof.contains(x, y, 3);
                assertTrue(occupied);
            }
            List<BlockPos> blocks = roof.blocks(POINT, selection, 19);
            Preview preview = roof.preview(POINT, selection, 19);
            assertEquals(blocks.size(), preview.count());
            assertEquals(
                blocks,
                preview.surface()
                    .stream()
                    .map(Shape.Surface::position)
                    .toList());
        }
        Shape barrel = new Shape(Type.BARREL, Fill.HOLLOW, Anchor.BASE_CENTER, 9, 5, 3);
        assertTrue(barrel.contains(1, 3, 0));
        assertTrue(barrel.contains(7, 3, 0));
        assertFalse(barrel.contains(4, 0, 0));
    }

    @Test
    public void archOpensAtGroundLevelAndSolidFillsOnlyAboveTheCurve() {
        Shape arch = new Shape(Type.ARCH, Fill.HOLLOW, Anchor.BASE_CENTER, 9, 7, 2);
        Shape wall = new Shape(Type.ARCH, Fill.SOLID, Anchor.BASE_CENTER, 9, 7, 2);
        for (int z = 0; z < 2; z++) {
            assertTrue(arch.contains(0, 0, z));
            assertFalse(arch.contains(4, 0, z));
            assertTrue(arch.contains(4, 6, z));
            assertFalse(arch.contains(0, 6, z));
            assertTrue(wall.contains(0, 6, z));
            assertFalse(wall.contains(4, 5, z));
        }
        assertTrue(
            wall.blocks(POINT)
                .containsAll(arch.blocks(POINT)));
    }

    @Test
    public void arcadesSharePiersAndKeepTheCrownConnectedAtUnevenWidths() {
        for (int bays = 2; bays <= Shape.MAX_BAYS; bays++) {
            for (int width = Shape.minimumWidth(bays); width <= Shape.MAX_SIZE; width++) {
                Shape arcade = new Shape(Type.ARCADE, Fill.HOLLOW, Anchor.MIN_CORNER, width, 9, 1, bays);
                int piers = 0;
                for (int x = 0; x < width; x++) {
                    if (arcade.contains(x, 0, 0)) piers++;
                    if (x == 0) continue;
                    boolean joined = false;
                    for (int y = 0; y < arcade.height(); y++)
                        joined |= arcade.contains(x, y, 0) && arcade.contains(x - 1, y, 0);
                    assertTrue(joined);
                }
                assertEquals(bays + 1, piers);
            }
        }
    }

    @Test
    public void arcadePreviewAndPlacementShareSelectionAndHeightClipping() {
        Shape arcade = new Shape(Type.ARCADE, Fill.HOLLOW, Anchor.BASE_CENTER, 25, 7, 1);
        Selection selection = new Selection();
        selection.commit(new Cuboid(POINT, POINT.add(new BlockPos(6, 8, 0))), false);
        List<BlockPos> blocks = arcade.blocks(POINT, selection, 15);
        Preview preview = arcade.preview(POINT, selection, 15);
        assertTrue(blocks.contains(POINT.add(new BlockPos(4, 0, 0))));
        assertFalse(blocks.contains(POINT.add(new BlockPos(0, 6, 0))));
        assertFalse(blocks.contains(POINT.add(new BlockPos(-4, 0, 0))));
        assertEquals(
            blocks,
            preview.surface()
                .stream()
                .map(Shape.Surface::position)
                .toList());
    }

    @Test
    public void boxesDistinguishSolidSideWallsAndEnclosedShells() {
        Preview solid = preview(Type.BOX, Fill.SOLID, 5, 4, 3);
        assertEquals(60, solid.count());
        assertEquals(
            54,
            solid.surface()
                .size());
        assertEquals(54, preview(Type.BOX, Fill.HOLLOW, 5, 4, 3).count());
        assertEquals(48, preview(Type.BOX, Fill.SIDE_WALLS, 5, 4, 3).count());
    }

    @Test
    public void ellipsoidsAndCylindersUseIndependentAxesAndDifferentCaps() {
        Preview ellipsoid = preview(Type.ELLIPSOID, Fill.SOLID, 5, 3, 5);
        assertTrue(ellipsoid.count() < 75);
        assertTrue(contains(ellipsoid, -16, 10, -1));
        assertFalse(contains(ellipsoid, -14, 10, 1));

        Preview cylinder = preview(Type.CYLINDER, Fill.SOLID, 5, 3, 5);
        assertEquals(63, cylinder.count());
        assertEquals(36, preview(Type.CYLINDER, Fill.HOLLOW, 5, 3, 5).count());
        assertFalse(contains(preview(Type.CYLINDER, Fill.HOLLOW, 5, 3, 5), -16, 12, -1));
        assertTrue(contains(preview(Type.ELLIPSOID, Fill.HOLLOW, 5, 3, 5), -16, 12, -1));
    }

    @Test
    public void flatShapesUseOneLayerAndHollowKeepsOnlyTheOutline() {
        Selection selection = new Selection();
        Preview rectangle = new Shape(Type.RECTANGLE, Fill.SOLID, Anchor.CENTER, 6, 8, 5).preview(POINT, selection, 11);
        assertEquals(30, rectangle.count());
        assertEquals(30, countAtHeight(rectangle, 10));
        assertTrue(
            rectangle.surface()
                .stream()
                .allMatch(block -> block.exposes(0) && block.exposes(1)));
        Preview outline = preview(Type.RECTANGLE, Fill.HOLLOW, 6, 8, 5);
        assertEquals(18, outline.count());
        assertFalse(contains(outline, -16, 10, -1));

        for (Fill fill : new Fill[] { Fill.SOLID, Fill.HOLLOW }) {
            Preview ellipse = preview(Type.ELLIPSE, fill, 6, 8, 5);
            assertEquals(preview(Type.CYLINDER, fill, 6, 1, 5), ellipse);
        }
    }

    @Test
    public void pyramidsTaperToAnEvenOrOddTipAndCanOpenAtTheBase() {
        Preview pyramid = preview(Type.PYRAMID, Fill.SOLID, 5, 3, 5);
        assertEquals(35, pyramid.count());
        assertEquals(1, countAtHeight(pyramid, 12));
        assertEquals(4, countAtHeight(preview(Type.PYRAMID, Fill.SOLID, 6, 4, 4), 13));
        assertEquals(4, countAtHeight(preview(Type.PYRAMID, Fill.SOLID, 32, 2, 30), 11));
        Preview hollow = preview(Type.PYRAMID, Fill.HOLLOW, 5, 3, 5);
        assertFalse(contains(hollow, -16, 10, -1));
        assertTrue(contains(hollow, -16, 12, -1));
    }

    @Test
    public void anchorModesAndClippingExposeTheCorrectFaces() {
        Selection selection = new Selection();
        Shape centered = new Shape(Type.BOX, Fill.SOLID, Anchor.CENTER, 2, 2, 2);
        Preview belowCeiling = centered.preview(new BlockPos(-16, 256, -1), selection, 256);
        assertEquals(4, belowCeiling.count());
        assertTrue(contains(belowCeiling, -17, 255, -2));
        assertFalse(contains(belowCeiling, -16, 256, -1));
        assertTrue(
            belowCeiling.surface()
                .stream()
                .allMatch(block -> block.exposes(1)));

        Shape corner = new Shape(Type.BOX, Fill.SOLID, Anchor.MIN_CORNER, 5, 5, 5);
        BlockPos inside = POINT.add(new BlockPos(2, 2, 2));
        selection.commit(new Cuboid(inside, inside), false);
        Preview clipped = corner.preview(POINT, selection, 256);
        assertEquals(1, clipped.count());
        assertEquals(
            inside,
            clipped.surface()
                .get(0)
                .position());
        assertEquals(
            63,
            clipped.surface()
                .get(0)
                .faces());
    }

    @Test
    public void shapeBoundsFollowThePinAndUseTheActualLayerCount() {
        BlockPos moved = POINT.add(new BlockPos(-1, 2, 3));
        Shape box = new Shape(Type.BOX, Fill.SOLID, Anchor.CENTER, 4, 2, 6);
        Cuboid bounds = box.bounds(moved);
        assertEquals(new BlockPos(-19, 11, -1), bounds.min);
        assertEquals(new BlockPos(-16, 12, 4), bounds.max);
        Preview preview = box.preview(moved, new Selection(), 256);
        assertTrue(contains(preview, bounds.min.x, bounds.min.y, bounds.min.z));
        assertTrue(contains(preview, bounds.max.x, bounds.max.y, bounds.max.z));

        Shape rectangle = new Shape(Type.RECTANGLE, Fill.SOLID, Anchor.MIN_CORNER, 4, 9, 6);
        Cuboid flatBounds = rectangle.bounds(moved);
        assertEquals(moved, flatBounds.min);
        assertEquals(new BlockPos(-14, 12, 7), flatBounds.max);
    }

    @Test
    public void maximumBoxEmitsOnlyTheOuterFaces() {
        Preview box = preview(Type.BOX, Fill.SOLID, Shape.MAX_SIZE, Shape.MAX_SIZE, Shape.MAX_SIZE);
        assertEquals(1_000_000, box.count());
        assertEquals(
            60_000,
            box.surface()
                .stream()
                .mapToInt(face -> Integer.bitCount(face.faces()))
                .sum());
    }

    @Test
    public void placementIncludesInteriorsAndRespectsPreviewClipping() {
        Shape solid = new Shape(Type.BOX, Fill.SOLID, Anchor.MIN_CORNER, 5, 5, 5);
        Shape hollow = new Shape(Type.BOX, Fill.HOLLOW, Anchor.MIN_CORNER, 5, 5, 5);
        Selection selection = new Selection();
        BlockPos interior = POINT.add(new BlockPos(2, 1, 2));
        selection.commit(new Cuboid(POINT, POINT.add(new BlockPos(3, 4, 3))), false);

        List<BlockPos> blocks = solid.blocks(POINT, selection, 13);
        assertEquals(
            solid.preview(POINT, selection, 13)
                .count(),
            blocks.size());
        assertTrue(blocks.contains(interior));
        assertFalse(contains(solid.preview(POINT, selection, 13), interior.x, interior.y, interior.z));
        assertFalse(blocks.contains(POINT.add(new BlockPos(4, 0, 0))));
        assertFalse(blocks.contains(POINT.add(new BlockPos(0, 3, 0))));

        List<BlockPos> shell = hollow.blocks(POINT, selection, 13);
        assertEquals(
            hollow.preview(POINT, selection, 13)
                .count(),
            shell.size());
        assertFalse(shell.contains(interior));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOversizedPreviews() {
        new Shape(Type.BOX, Fill.SOLID, Anchor.BASE_CENTER, 101, 1, 1);
    }

    private static Preview preview(Type type, Fill fill, int width, int height, int depth) {
        return new Shape(type, fill, Anchor.BASE_CENTER, width, height, depth).preview(POINT, new Selection(), 256);
    }

    private static boolean contains(Preview preview, int x, int y, int z) {
        return preview.surface()
            .stream()
            .anyMatch(
                block -> block.position()
                    .equals(new BlockPos(x, y, z)));
    }

    private static long countAtHeight(Preview preview, int height) {
        return preview.surface()
            .stream()
            .filter(block -> block.position().y == height)
            .count();
    }

    @Test
    public void windingStairsRiseOneBlockPerStepAndLeaveAnOpenWell() {
        Shape spiral = new Shape(Type.SPIRAL, Fill.SOLID, Anchor.MIN_CORNER, 3, 9, 3);
        assertEquals(
            9,
            spiral.blocks(POINT)
                .size());
        assertTrue(spiral.contains(0, 0, 0));
        assertTrue(spiral.contains(2, 2, 0));
        assertTrue(spiral.contains(2, 4, 2));
        assertTrue(spiral.contains(0, 6, 2));
        assertTrue(spiral.contains(0, 8, 0));
        Shape flights = new Shape(Type.SWITCHBACK, Fill.SOLID, Anchor.MIN_CORNER, 5, 13, 7);
        assertEquals(
            35,
            flights.blocks(POINT)
                .size());
        assertTrue(flights.contains(0, 1, 1));
        assertTrue(flights.contains(2, 6, 6));
        assertTrue(flights.contains(4, 7, 5));
        assertFalse(flights.contains(2, 7, 5));
    }
}
