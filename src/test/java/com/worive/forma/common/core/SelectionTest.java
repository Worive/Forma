package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

public class SelectionTest {

    @Test
    public void cancelledFacePullPreservesRedoAndCannotReplaceANewerSelection() {
        Selection selection = Selection.withHistory(2);
        BlockPos a = new BlockPos(1, 1, 1), b = new BlockPos(4, 1, 1);
        selection.commit(new Cuboid(b, a), false);
        selection.resizeActive(new Cuboid(b, b));
        selection.undo();
        Runnable cancel = selection.previewResize(new Cuboid(a, a));
        assertEquals(1, selection.count());
        cancel.run();
        assertEquals(4, selection.count());
        assertEquals(b, selection.activeBox().cornerA);
        assertTrue(selection.canRedo());
        selection.redo();
        assertEquals(b, selection.activeBox().min);
        cancel.run();
        assertEquals(1, selection.count());
        Runnable stale = selection.previewResize(new Cuboid(a, a));
        selection.commit(new Cuboid(b, a), false);
        stale.run();
        assertEquals(4, selection.count());
    }

    @Test
    public void duplicateRejectsAnyOverlapWithoutChangingUndo() {
        Selection selection = Selection.withHistory(8);
        selection.commit(List.of(new Cuboid(0, 0, 0, 1, 0, 0), new Cuboid(0, 2, 0, 1, 2, 0)), false);
        selection.commit(new Cuboid(3, 2, 0, 4, 2, 0), true);
        long revision = selection.revision();
        assertFalse(selection.duplicate(0));
        assertEquals(revision, selection.revision());
        selection.undo();
        assertTrue(selection.duplicate(0));
        assertEquals(8, selection.count());
        assertFalse(selection.duplicate(0));
        selection.undo();
        assertEquals(4, selection.count());
    }

    @Test
    public void directPlacementMatchesStableLayerSortAcrossChunkEdges() {
        Cuboid box = new Cuboid(-19, 3, -1, 16, 7, 18);
        List<BlockPos> sorted = new ArrayList<>();
        box.chunkOrder()
            .forEachRemaining(sorted::add);
        sorted.sort(
            java.util.Comparator.<BlockPos>comparingInt(p -> p.x >> 4)
                .thenComparingInt(p -> p.z >> 4)
                .thenComparingInt(p -> -p.y));
        Iterator<BlockPos> positions = box.placementOrder();
        for (BlockPos pos : sorted) assertEquals(pos, positions.next());
        assertFalse(positions.hasNext());
        assertThrows(NoSuchElementException.class, positions::next);
    }

    @Test
    public void arrangeWholePartsAndUndoInOneStep() {
        Selection selection = Selection.withHistory(8);
        selection.commit(new Cuboid(9, 0, 0, 10, 0, 0), false);
        selection.commit(List.of(new Cuboid(-2, 1, 0, -2, 1, 0), new Cuboid(0, 1, 0, 0, 1, 0)), true);
        selection.commit(new Cuboid(2, 3, 0, 2, 3, 0), true);
        assertFalse(selection.canSpace(2));
        selection.arrange(0, Selection.Arrange.SPACE);
        assertEquals(5, selection.activeBox().min.x);
        assertEquals(9, selection.partBounds(0).min.x);
        assertFalse(selection.allows(-1, 1, 0));
        selection.undo();
        assertEquals(2, selection.activeBox().min.x);
        selection.arrange(1, Selection.Arrange.MAX);
        assertTrue(selection.allows(-2, 3, 0));
        assertEquals(5, selection.count());
        selection.arrange(0, Selection.Arrange.CENTER);
        assertEquals(4, selection.activeBox().min.x);
        selection.undo();
        assertEquals(2, selection.activeBox().min.x);
        selection.arrange(0, Selection.Arrange.MIN);
        assertEquals(-2, selection.activeBox().min.x);
        assertEquals(3, selection.count());
    }

    @Test
    public void historyRestoresCutPartsActiveBoxAndCoverageAcrossClearAndTransforms() {
        Selection selection = Selection.withHistory(8);
        Cuboid first = new Cuboid(0, 0, 0, 4, 0, 0);
        Cuboid second = new Cuboid(3, 0, 0, 7, 0, 0);
        selection.commit(first, false);
        selection.commit(second, true);
        selection.activate(0);
        selection.subtract(List.of(new Cuboid(2, 0, 0, 2, 0, 0)));
        assertNull(selection.activeBox());
        selection.translate(new BlockPos(10, 0, 0));
        selection.clear();
        long revision = selection.revision();
        selection.undo();
        assertTrue(selection.revision() > revision);
        assertEquals(7, selection.count());
        assertFalse(selection.allows(12, 0, 0));
        selection.undo();
        assertEquals(0, selection.activeIndex());
        assertEquals(
            2,
            selection.parts()
                .size());
        assertEquals(
            2,
            selection.parts()
                .get(0)
                .size());
        assertFalse(selection.allows(2, 0, 0));
        assertTrue(selection.allows(7, 0, 0));
        selection.undo();
        assertEquals(first, selection.activeBox());
        assertEquals(8, selection.count());
        selection.redo();
        selection.redo();
        selection.redo();
        assertEquals(0, selection.count());
        assertFalse(selection.canRedo());
    }

    @Test
    public void historyIsOptInBoundedAndOnlyBranchesForRealChanges() {
        Cuboid box = new Cuboid(0, 0, 0, 1, 0, 0);
        Selection scratch = new Selection();
        scratch.commit(box, false);
        assertFalse(scratch.canUndo());
        Selection selection = Selection.withHistory(2);
        selection.commit(box, false);
        selection.resizeActive(new Cuboid(0, 0, 0, 2, 0, 0));
        selection.commit(new Cuboid(5, 0, 0, 6, 0, 0), false);
        selection.undo();
        assertEquals(3, selection.count());
        selection.undo();
        assertEquals(box, selection.activeBox());
        assertFalse(selection.canUndo());
        selection.commit(box, true);
        selection.reshape(b -> new Cuboid(b.cornerA, b.cornerB));
        assertTrue(selection.canRedo());
        selection.remove(0);
        assertFalse(selection.canRedo());
        selection.undo();
        assertEquals(box.cornerA, selection.activeBox().cornerA);
        assertEquals(box.cornerB, selection.activeBox().cornerB);
    }

    @Test
    public void includesBothCornersAndCrossesNegativeChunkBoundary() {
        Cuboid box = new Cuboid(new BlockPos(-15, 7, 0), new BlockPos(-18, 5, -2));
        assertEquals("4 × 3 × 3", box.dimensions());
        assertEquals(36, box.volume());
        assertTrue(box.contains(-16, 5, -2));
        assertTrue(box.contains(-18, 7, 0));
        assertFalse(box.contains(-19, 5, -2));
    }

    @Test
    public void visitsEveryPositionInEditOrderEvenWithReversedCorners() {
        Cuboid box = new Cuboid(new BlockPos(0, 4, 2), new BlockPos(-1, 3, 1));
        List<BlockPos> visited = new ArrayList<>();
        for (BlockPos pos : box) visited.add(pos);
        assertEquals(
            Arrays.asList(
                new BlockPos(-1, 3, 1),
                new BlockPos(-1, 3, 2),
                new BlockPos(-1, 4, 1),
                new BlockPos(-1, 4, 2),
                new BlockPos(0, 3, 1),
                new BlockPos(0, 3, 2),
                new BlockPos(0, 4, 1),
                new BlockPos(0, 4, 2)),
            visited);

        BlockPos point = box.max;
        Iterator<BlockPos> single = new Cuboid(point, point).iterator();
        assertTrue(single.hasNext());
        assertEquals(point, single.next());
        assertFalse(single.hasNext());
        assertThrows(NoSuchElementException.class, single::next);
    }

    @Test
    public void unionCountsTripleOverlapOnceAndMatchesVoxelReference() {
        Selection selection = new Selection();
        Set<String> voxels = new HashSet<>();
        Random random = new Random(42);
        for (int i = 0; i < 45; i++) {
            Cuboid box = new Cuboid(randomPoint(random), randomPoint(random));
            for (int x = box.min.x; x <= box.max.x; x++) {
                for (int y = box.min.y; y <= box.max.y; y++) {
                    for (int z = box.min.z; z <= box.max.z; z++) {
                        voxels.add(new BlockPos(x, y, z).toString());
                    }
                }
            }
            selection.commit(box, true);
            assertEquals(voxels.size(), selection.count());
        }
        for (int x = -10; x <= 10; x++) {
            for (int y = -10; y <= 10; y++) {
                for (int z = -10; z <= 10; z++) {
                    assertEquals(voxels.contains(new BlockPos(x, y, z).toString()), selection.allows(x, y, z));
                }
            }
        }
    }

    @Test
    public void largeSelectionUsesLongCountAndSupportsReplacementAndClear() {
        Selection selection = new Selection();
        selection.commit(
            new Cuboid(new BlockPos(-30_000_000, 0, -30_000_000), new BlockPos(29_999_999, 255, 29_999_999)),
            true);
        assertEquals(921_600_000_000_000_000L, selection.count());
        selection.commit(new Cuboid(new BlockPos(-1, 16, 0), new BlockPos(-1, 16, 0)), false);
        assertEquals(1, selection.count());
        assertTrue(selection.allows(-1, 16, 0));
        assertFalse(selection.allows(-2, 16, 0));
        selection.clear();
        assertEquals(0, selection.count());
        assertTrue(selection.allows(-2, 16, 0));
    }

    @Test
    public void resizingLastBoxRecountsOverlapAndKeepsTheBoxEditable() {
        Selection selection = new Selection();
        Cuboid first = new Cuboid(new BlockPos(-17, 5, 0), new BlockPos(-16, 5, 0));
        selection.commit(first, false);
        selection.commit(new Cuboid(new BlockPos(-16, 5, 0), new BlockPos(-15, 5, 0)), true);
        selection.resizeActive(new Cuboid(new BlockPos(-16, 5, 0), new BlockPos(-16, 5, 0)));
        assertEquals(2, selection.count());
        assertEquals(
            2,
            selection.outlines()
                .size());
        assertFalse(selection.allows(-15, 5, 0));
        BlockPos a = new BlockPos(-14, 5, 0);
        BlockPos b = new BlockPos(-16, 5, 0);
        selection.resizeActive(new Cuboid(a, b));
        assertEquals(
            a,
            selection.outlines()
                .get(1).cornerA);
        assertEquals(
            b,
            selection.outlines()
                .get(1).cornerB);
        assertEquals(4, selection.count());
        assertEquals(
            first,
            selection.outlines()
                .get(0));
        assertEquals(
            4,
            selection.disjointSnapshot()
                .stream()
                .mapToLong(Cuboid::volume)
                .sum());
    }

    @Test
    public void reselectsAndEditsAnEarlierBoxThenRemovesOverlappingCoverage() {
        Selection selection = new Selection();
        Cuboid first = new Cuboid(new BlockPos(-2, 5, 0), new BlockPos(0, 5, 0));
        Cuboid second = new Cuboid(new BlockPos(0, 5, 0), new BlockPos(2, 5, 0));
        selection.commit(first, false);
        selection.commit(second, true);
        long revision = selection.revision();
        selection.activate(0);
        assertEquals(revision, selection.revision());
        assertEquals(first, selection.activeBox());

        Cuboid resized = new Cuboid(new BlockPos(-1, 5, 0), new BlockPos(1, 5, 0));
        selection.resizeActive(resized);
        assertEquals(Arrays.asList(resized, second), selection.outlines());
        assertEquals(4, selection.count());
        assertFalse(selection.allows(-2, 5, 0));

        selection.activate(1);
        selection.remove(0);
        assertEquals(0, selection.activeIndex());
        assertEquals(second, selection.activeBox());
        assertEquals(3, selection.count());
        assertFalse(selection.allows(-1, 5, 0));
        assertTrue(selection.allows(1, 5, 0));
        selection.remove(0);
        assertEquals(-1, selection.activeIndex());
        assertTrue(
            selection.disjointSnapshot()
                .isEmpty());
    }

    private static BlockPos randomPoint(Random random) {
        return new BlockPos(random.nextInt(17) - 8, random.nextInt(17) - 8, random.nextInt(17) - 8);
    }

    @Test
    public void subtractCutsPartsAndDropsEmptyOnes() {
        Selection selection = new Selection();
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(9, 9, 9)), false);
        selection.commit(new Cuboid(new BlockPos(20, 0, 0), new BlockPos(21, 1, 1)), true);
        long revision = selection.revision();
        selection.subtract(List.of(new Cuboid(new BlockPos(30, 0, 0), new BlockPos(31, 0, 0))));
        assertEquals(revision, selection.revision());

        selection.subtract(
            Arrays.asList(
                new Cuboid(new BlockPos(2, 2, 2), new BlockPos(5, 5, 5)),
                new Cuboid(new BlockPos(19, -1, -1), new BlockPos(22, 2, 2))));
        assertEquals(
            1000 - 64,
            selection.parts()
                .get(0)
                .stream()
                .mapToLong(Cuboid::volume)
                .sum());
        assertEquals(
            1,
            selection.parts()
                .size());
        assertEquals(1000 - 64, selection.count());
        assertEquals(
            selection.count(),
            selection.disjointSnapshot()
                .stream()
                .mapToLong(Cuboid::volume)
                .sum());
        assertEquals(0, selection.activeIndex());
        assertFalse(
            selection.allows(3, 3, 3) && selection.outlines()
                .stream()
                .anyMatch(box -> box.contains(3, 3, 3)));
        assertTrue(
            selection.outlines()
                .stream()
                .anyMatch(box -> box.contains(1, 1, 1)));
        assertNull(selection.activeBox());

        selection.subtract(List.of(new Cuboid(new BlockPos(-5, -5, -5), new BlockPos(20, 20, 20))));
        assertEquals(0, selection.count());
        assertTrue(
            selection.parts()
                .isEmpty());
        assertEquals(-1, selection.activeIndex());
    }

    @Test
    public void intersectKeepsOverlapAndDropsPartsOutsideIt() {
        Selection selection = new Selection();
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(9, 9, 9)), false);
        selection.commit(new Cuboid(new BlockPos(20, 0, 0), new BlockPos(21, 1, 1)), true);
        long revision = selection.revision();
        selection.intersect(
            Arrays.asList(
                new Cuboid(new BlockPos(0, 0, 0), new BlockPos(9, 9, 9)),
                new Cuboid(new BlockPos(20, 0, 0), new BlockPos(21, 1, 1))));
        assertEquals(revision, selection.revision());

        selection.intersect(
            Arrays.asList(
                new Cuboid(new BlockPos(5, 5, 5), new BlockPos(14, 14, 14)),
                new Cuboid(new BlockPos(-3, 0, 0), new BlockPos(0, 0, 0))));
        assertEquals(125 + 1, selection.count());
        assertEquals(
            1,
            selection.parts()
                .size());
        assertEquals(0, selection.activeIndex());
        assertTrue(selection.allows(0, 0, 0));
        assertFalse(selection.allows(1, 0, 0));

        selection.intersect(List.of(new Cuboid(new BlockPos(50, 0, 0), new BlockPos(51, 0, 0))));
        assertEquals(0, selection.count());
        assertEquals(-1, selection.activeIndex());
    }
}
