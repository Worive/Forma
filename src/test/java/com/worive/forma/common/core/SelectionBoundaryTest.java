package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class SelectionBoundaryTest {

    @Test
    public void wallsExcludeCapsAndAdjacentBoxesHaveNoSeam() {
        List<Cuboid> boxes = Arrays.asList(
            new Cuboid(new BlockPos(0, 0, 0), new BlockPos(0, 2, 2)),
            new Cuboid(new BlockPos(1, 0, 0), new BlockPos(2, 2, 2)));
        SelectionBoundary walls = new SelectionBoundary(boxes, false);
        SelectionBoundary faces = new SelectionBoundary(boxes, true);

        assertEquals(24, count(boxes, walls));
        assertEquals(26, count(boxes, faces));
        for (Cuboid box : boxes) {
            for (BlockPos pos : box) {
                assertEquals(walls.exposed(pos), SelectionBoundary.exposed(boxes, box, pos, false));
                assertEquals(faces.exposed(pos), SelectionBoundary.exposed(boxes, box, pos, true));
            }
        }
        assertFalse(walls.exposed(new BlockPos(1, 2, 1)));
        assertTrue(faces.exposed(new BlockPos(1, 2, 1)));
    }

    @Test
    public void topAndBottomLayersSkipCellsCoveredByAnAdjoiningBox() {
        Cuboid lower = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 0));
        Cuboid upper = new Cuboid(new BlockPos(0, 2, 0), new BlockPos(0, 3, 0));
        List<Cuboid> boxes = Arrays.asList(lower, upper);

        assertTrue(SelectionBoundary.exposedVertically(boxes, lower, new BlockPos(1, 1, 0), 1));
        assertFalse(SelectionBoundary.exposedVertically(boxes, lower, new BlockPos(0, 1, 0), 1));
        assertFalse(SelectionBoundary.exposedVertically(boxes, lower, new BlockPos(1, 0, 0), 1));
        assertTrue(SelectionBoundary.exposedVertically(boxes, upper, new BlockPos(0, 3, 0), 1));
        assertTrue(SelectionBoundary.exposedVertically(boxes, lower, new BlockPos(0, 0, 0), -1));
        assertFalse(SelectionBoundary.exposedVertically(boxes, upper, new BlockPos(0, 2, 0), -1));
    }

    @Test
    public void interiorRetreatsOneCellPerLayerWithoutRetreatingAtBoxSeams() {
        List<Cuboid> boxes = Arrays.asList(
            new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 4, 4)),
            new Cuboid(new BlockPos(2, 0, 0), new BlockPos(4, 4, 4)));
        SelectionBoundary shell = new SelectionBoundary(boxes, true);
        assertEquals(
            27,
            shell.interior(1)
                .size());
        assertEquals(Collections.singleton(new BlockPos(2, 2, 2)), shell.interior(2));
        assertTrue(
            shell.interior(3)
                .isEmpty());
    }

    private static int count(List<Cuboid> boxes, SelectionBoundary boundary) {
        int count = 0;
        for (Cuboid box : boxes) {
            for (BlockPos pos : box) {
                if (boundary.exposed(pos)) count++;
            }
        }
        return count;
    }

    @Test
    public void centerIsOneCellPerOddAxisAndTwoPerEvenAxis() {
        Cuboid odd = SelectionBoundary.center(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 2, 6)));
        assertEquals(new BlockPos(2, 1, 3), odd.min);
        assertEquals(new BlockPos(2, 1, 3), odd.max);

        Cuboid even = SelectionBoundary.center(new Cuboid(new BlockPos(-4, 1, 0), new BlockPos(-1, 4, 4)));
        assertEquals(new BlockPos(-3, 2, 2), even.min);
        assertEquals(new BlockPos(-2, 3, 2), even.max);
        assertEquals(4, even.volume());
    }

    @Test
    public void overlayFillsJustAboveTheHighestSolidCellInsideTheBox() {
        Cuboid box = new Cuboid(new BlockPos(0, 2, 0), new BlockPos(0, 6, 0));
        assertEquals(5, SelectionBoundary.overlayY(box, y -> y <= 4));
        assertEquals(3, SelectionBoundary.overlayY(box, y -> y == 2));
        assertEquals(-1, SelectionBoundary.overlayY(box, y -> false));
        assertEquals(-1, SelectionBoundary.overlayY(box, y -> y <= 6));
    }

    @Test
    public void aboveAndBelowColumnsSkipTheTargetAndSpanTheRadiusSquare() {
        BlockPos target = new BlockPos(10, 64, -5);
        Cuboid above = SelectionBoundary.column(target, 2, 3, true);
        assertEquals(new BlockPos(8, 65, -7), above.min);
        assertEquals(new BlockPos(12, 67, -3), above.max);
        Cuboid below = SelectionBoundary.column(target, 2, 3, false);
        assertEquals(new BlockPos(8, 61, -7), below.min);
        assertEquals(new BlockPos(12, 63, -3), below.max);
    }
}
