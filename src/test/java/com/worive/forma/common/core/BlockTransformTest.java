package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class BlockTransformTest {

    // Sides of different lengths and parities, so turns must swap and round them.
    private static final Cuboid SPAN = new Cuboid(new BlockPos(10, 5, -3), new BlockPos(13, 7, -2));
    private static final int[][] SIDES = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };

    private static List<BlockTransform> all() {
        int[][] orders = { { 1, 2, 3 }, { 1, 3, 2 }, { 2, 1, 3 }, { 2, 3, 1 }, { 3, 1, 2 }, { 3, 2, 1 } };
        List<BlockTransform> all = new ArrayList<>();
        for (int[] order : orders) {
            for (int signs = 0; signs < 8; signs++) {
                all.add(
                    new BlockTransform(
                        (signs & 1) == 0 ? order[0] : -order[0],
                        (signs & 2) == 0 ? order[1] : -order[1],
                        (signs & 4) == 0 ? order[2] : -order[2]));
            }
        }
        return all;
    }

    @Test
    public void degreeTurnsKeepEveryCellAndInvertEvenAfterTiltingAndMirroring() {
        for (int axis = 0; axis < 3; axis++) {
            for (int degrees = -180; degrees <= 180; degrees++) {
                BlockTransform turn = BlockTransform.NONE.rotatedDegrees(axis, degrees);
                assertTrue(
                    turn.rotatedDegrees(axis, -degrees)
                        .identity());
                if (degrees == 90) assertEquals(BlockTransform.NONE.rotated(axis, 1), turn);
                for (BlockTransform t : List.of(
                    turn,
                    turn.rotatedDegrees((axis + 1) % 3, 32)
                        .mirrored(2))) {
                    Cuboid bounds = t.apply(SPAN, SPAN);
                    for (BlockPos cell : SPAN) {
                        BlockPos to = t.apply(cell, SPAN);
                        assertTrue(bounds.contains(to.x, to.y, to.z));
                        assertEquals(cell, t.source(to, SPAN));
                    }
                }
            }
        }
    }

    @Test
    public void oneDegreeMovesTheTipOfALongRow() {
        Cuboid row = new Cuboid(new BlockPos(-60, 64, 0), new BlockPos(60, 64, 0));
        BlockTransform turn = BlockTransform.NONE.rotatedDegrees(1, 1);
        assertEquals(new BlockPos(60, 64, -1), turn.apply(row.max, row));
        assertEquals(-1, turn.yaw(0), 0.001);
        assertEquals(BlockTransform.NONE.rotated(1, 1), turn.rotatedDegrees(1, 89));
    }

    @Test
    public void everyCellLandsInsideTheLandedSpanAndMapsBack() {
        for (BlockTransform t : all()) {
            Cuboid landed = t.apply(SPAN, SPAN);
            assertEquals(SPAN.volume(), landed.volume());
            Set<BlockPos> seen = new HashSet<>();
            for (BlockPos pos : SPAN) {
                BlockPos to = t.apply(pos, SPAN);
                assertTrue(t + " " + pos, landed.contains(to.x, to.y, to.z));
                assertTrue(seen.add(to));
                assertEquals(pos, t.source(to, SPAN));
            }
        }
    }

    @Test
    public void ctrlRTurnsClockwiseSeenFromAboveAndFourTurnsUndoIt() {
        Cuboid span = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 0, 2));
        BlockTransform quarter = BlockTransform.NONE.rotated(1, -1);
        // The north edge's middle moves to the east edge's middle.
        assertEquals(new BlockPos(2, 0, 1), quarter.apply(new BlockPos(1, 0, 0), span));
        assertEquals(5, quarter.side(2));
        for (int axis = 0; axis < 3; axis++) {
            BlockTransform t = BlockTransform.NONE;
            for (int i = 0; i < 4; i++) t = t.rotated(axis, 1);
            assertTrue(t.identity());
            assertTrue(
                BlockTransform.NONE.rotated(axis, 1)
                    .rotated(axis, -1)
                    .identity());
        }
    }

    @Test
    public void aTiltStandsALyingPieceUp() {
        Cuboid lying = new Cuboid(new BlockPos(0, 10, 0), new BlockPos(4, 10, 0));
        Cuboid standing = BlockTransform.NONE.rotated(2, 1)
            .apply(lying, lying);
        assertEquals("1 × 5 × 1", standing.dimensions());
        assertEquals(new BlockPos(2, 8, 0), standing.min);
    }

    /**
     * Composing rounds the half-block center offset once, so a sequence of steps may land up to a block away, but the
     * shape is the same.
     */
    @Test
    public void composedTurnsAndMirrorsMatchApplyingThemInSequence() {
        for (BlockTransform t : all()) {
            Cuboid landed = t.apply(SPAN, SPAN);
            for (int axis = 0; axis < 3; axis++) {
                BlockTransform turn = BlockTransform.NONE.rotated(axis, 1);
                BlockTransform mirror = BlockTransform.NONE.mirrored(axis);
                assertSameShape(turn, t, t.rotated(axis, 1), landed);
                assertSameShape(mirror, t, t.mirrored(axis), landed);
                for (int side = 0; side < 6; side++) {
                    assertEquals(
                        turn.side(t.side(side)),
                        t.rotated(axis, 1)
                            .side(side));
                }
            }
        }
    }

    private static void assertSameShape(BlockTransform step, BlockTransform first, BlockTransform composed,
        Cuboid landed) {
        BlockPos shift = null;
        for (BlockPos pos : SPAN) {
            BlockPos inSequence = step.apply(first.apply(pos, SPAN), landed);
            BlockPos once = composed.apply(pos, SPAN);
            BlockPos difference = new BlockPos(once.x - inSequence.x, once.y - inSequence.y, once.z - inSequence.z);
            if (shift == null) shift = difference;
            assertEquals(shift, difference);
        }
        assertTrue(Math.abs(shift.x) <= 1 && Math.abs(shift.y) <= 1 && Math.abs(shift.z) <= 1);
    }

    @Test
    public void sidesFollowTheBlockPositions() {
        Cuboid span = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 4, 4));
        BlockPos center = new BlockPos(2, 2, 2);
        for (BlockTransform t : all()) {
            BlockPos landedCenter = t.apply(center, span);
            for (int side = 0; side < 6; side++) {
                int[] step = SIDES[side];
                BlockPos next = t.apply(new BlockPos(2 + step[0], 2 + step[1], 2 + step[2]), span);
                int[] turned = SIDES[t.side(side)];
                assertEquals(
                    new BlockPos(landedCenter.x + turned[0], landedCenter.y + turned[1], landedCenter.z + turned[2]),
                    next);
            }
        }
    }

    @Test
    public void mirrorsFlipHandednessAndTurnsDoNot() {
        assertFalse(
            BlockTransform.NONE.rotated(0, 1)
                .rotated(1, -1)
                .flipsHand());
        assertTrue(
            BlockTransform.NONE.mirrored(0)
                .rotated(2, 1)
                .flipsHand());
        assertFalse(
            BlockTransform.NONE.mirrored(0)
                .mirrored(1)
                .flipsHand());
        assertEquals(
            "X → −Z · Y → Y · Z → X",
            BlockTransform.NONE.rotated(1, 1)
                .describe());
    }

    @Test
    public void entityPositionsAndYawsTurnAndMirrorWithTheirCells() {
        Cuboid square = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 3));
        // Clockwise from above, as Ctrl+R turns: the north-west corner goes north-east, and south faces west.
        BlockTransform clockwise = BlockTransform.NONE.rotated(1, -1);
        double[] turned = clockwise.apply(new double[] { 0.25, 0.5, 0.75 }, square);
        assertEquals(3.25, turned[0], 1e-9);
        assertEquals(0.5, turned[1], 1e-9);
        assertEquals(0.25, turned[2], 1e-9);
        assertEquals(90, clockwise.yaw(0), 1e-4);
        assertEquals(180, Math.abs(clockwise.yaw(90)), 1e-4);

        BlockTransform mirror = BlockTransform.NONE.mirrored(0);
        double[] mirrored = mirror.apply(new double[] { 0.25, 0.5, 1.75 }, square);
        assertEquals(3.75, mirrored[0], 1e-9);
        assertEquals(1.75, mirrored[2], 1e-9);
        assertEquals(0, mirror.yaw(0), 1e-4);
        assertEquals(-90, mirror.yaw(90), 1e-4);
        // A turn about a horizontal axis points a level look straight up or down.
        assertTrue(
            Float.isNaN(
                BlockTransform.NONE.rotated(0, 1)
                    .yaw(0)));

        // A point keeps its place within the cell it shares with a block.
        for (BlockTransform transform : all()) {
            double[] at = transform.apply(new double[] { 11.5, 6.5, -2.5 }, SPAN);
            BlockPos cell = transform.apply(new BlockPos(11, 6, -3), SPAN);
            assertEquals(cell.x + 0.5, at[0], 1e-9);
            assertEquals(cell.y + 0.5, at[1], 1e-9);
            assertEquals(cell.z + 0.5, at[2], 1e-9);
        }
    }
}
