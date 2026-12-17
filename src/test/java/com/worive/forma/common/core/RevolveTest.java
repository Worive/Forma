package com.worive.forma.common.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.Test;

import com.worive.forma.common.core.Revolve.Landing;

public class RevolveTest {

    private static final BlockPos PIVOT = new BlockPos(10, 64, 10);

    private static BlockPos at(int u, int y, int w) {
        return new BlockPos(PIVOT.x + u, y, PIVOT.z + w);
    }

    private static Set<BlockPos> cells(BlockPos... cells) {
        return new HashSet<>(Set.of(cells));
    }

    @Test
    public void uprightCopiesStepAlongTheAxleAndTurnWithTheEditor() {
        BlockPos top = at(0, 68, 0);
        var x = Revolve.Axis.X.landings(cells(top), PIVOT, false, 3, 1, 360);
        var z = Revolve.Axis.Z.landings(cells(top), PIVOT, false, 3, -1, 360);
        assertEquals(new Landing(top, 1), x.get(at(1, 64, 4)));
        assertEquals(new Landing(top, 2), x.get(at(2, 60, 0)));
        assertEquals(new Landing(top, 1), z.get(at(-4, 64, -1)));
        assertEquals(new Landing(top, 3), z.get(at(4, 64, -3)));
        assertEquals(BlockTransform.NONE.rotated(0, 1), Revolve.Axis.X.transform(1));
        assertEquals(BlockTransform.NONE.rotated(2, 1), Revolve.Axis.Z.transform(1));
    }

    @Test
    public void uprightSweepsRespectPivotArcAndSourceExclusion() {
        BlockPos top = at(2, 68, 0);
        var arc = Revolve.Axis.X.landings(cells(top), PIVOT, true, 1, 0, 90);
        assertEquals(new Landing(top, 1), arc.get(at(2, 64, 4)));
        assertFalse(arc.containsKey(at(2, 60, 0)));
        assertFalse(arc.containsKey(top));
        var wheel = Revolve.Axis.Z.landings(cells(at(0, 68, 2)), PIVOT, true, 1, 0, 360);
        assertTrue(wheel.containsKey(at(-4, 64, 2)));
        assertTrue(wheel.containsKey(at(0, 60, 2)));
        assertTrue(
            wheel.keySet()
                .stream()
                .allMatch(pos -> pos.z == PIVOT.z + 2));
        assertThrows(
            IllegalArgumentException.class,
            () -> Revolve.Axis.Z.landings(cells(at(0, 500, 0)), PIVOT, true, 1, 0, 360));
    }

    @Test
    public void quarterTurnCopiesLandClockwiseSeenFromAbove() {
        Map<BlockPos, Landing> landed = Revolve.copies(cells(at(3, 64, 0)), PIVOT, 3, 0);
        // East, then south, west, and north.
        assertEquals(new Landing(at(3, 64, 0), 1), landed.get(at(0, 64, 3)));
        assertEquals(new Landing(at(3, 64, 0), 2), landed.get(at(-3, 64, 0)));
        assertEquals(new Landing(at(3, 64, 0), 3), landed.get(at(0, 64, -3)));
        assertEquals(3, landed.size());
    }

    @Test
    public void quarterTurnFacingMatchesTheCellTurn() {
        assertArrayEquals(
            new int[] { 0, 0, 1 },
            Revolve.transform(1)
                .apply(new int[] { 1, 0, 0 }));
        assertTrue(
            Revolve.transform(4)
                .identity());
    }

    @Test
    public void quarterTurnCopiesKeepTheShapeOfABlock() {
        Set<BlockPos> bar = cells(at(2, 64, 0), at(3, 64, 0), at(4, 64, 0), at(2, 65, 0));
        Map<BlockPos, Landing> landed = Revolve.copies(bar, PIVOT, 3, 0);
        assertEquals(
            Set.of(at(0, 64, 2), at(0, 64, 3), at(0, 64, 4), at(0, 65, 2)),
            landed.keySet()
                .stream()
                .filter(pos -> pos.z > PIVOT.z)
                .collect(Collectors.toSet()));
        assertEquals(12, landed.size());
    }

    @Test
    public void offQuarterCopiesSnapToCellsAndKeepFacing() {
        // A sparse source would disappear here if the nearest destination were sampled backwards.
        BlockPos source = at(5, 64, 0);
        Map<BlockPos, Landing> landed = Revolve.copies(cells(source), PIVOT, 7, 0);
        assertEquals(new Landing(source, 0), landed.get(at(4, 64, 4)));
        assertEquals(new Landing(source, 1), landed.get(at(0, 64, 5)));
        assertEquals(7, landed.size());
        assertTrue(Revolve.snaps(7));
        assertFalse(Revolve.snaps(3));
        assertFalse(Revolve.snaps(1));
    }

    @Test
    public void snappedCollisionsKeepTheClosestRotatedCenter() {
        BlockPos near = at(1, 64, 0);
        BlockPos far = at(2, 64, 0);
        Map<BlockPos, Landing> landed = Revolve.copies(cells(far, near), PIVOT, 7, 0);
        assertEquals(new Landing(near, 0), landed.get(at(1, 64, 1)));
    }

    @Test
    public void copiesRiseForSpirals() {
        Map<BlockPos, Landing> landed = Revolve.copies(cells(at(2, 64, 0)), PIVOT, 3, -1);
        assertEquals(Set.of(at(0, 63, 2), at(-2, 62, 0), at(0, 61, -2)), landed.keySet());
    }

    @Test
    public void theSourceIsNeverADestination() {
        Set<BlockPos> column = cells(at(0, 64, 0), at(1, 64, 0));
        Map<BlockPos, Landing> landed = Revolve.copies(column, PIVOT, 3, 0);
        assertFalse(landed.containsKey(at(0, 64, 0)));
        assertEquals(3, landed.size());
    }

    @Test
    public void fullRevolveMakesARingWithoutHoles() {
        Map<BlockPos, Landing> landed = Revolve.sweep(cells(at(4, 64, 0)), PIVOT, 360);
        for (int u = -6; u <= 6; u++) for (int w = -6; w <= 6; w++) {
            boolean ring = Math.round(Math.sqrt(u * u + w * w)) == 4;
            boolean source = u == 4 && w == 0;
            assertEquals(u + "," + w, ring && !source, landed.containsKey(at(u, 64, w)));
        }
        assertEquals(
            1,
            landed.get(at(0, 64, 4))
                .turns());
        assertEquals(
            2,
            landed.get(at(-4, 64, 0))
                .turns());
    }

    @Test
    public void partialRevolveStopsAtItsAngle() {
        Map<BlockPos, Landing> landed = Revolve.sweep(cells(at(4, 64, 0)), PIVOT, 90);
        assertTrue(landed.containsKey(at(0, 64, 4)));
        assertTrue(landed.containsKey(at(3, 64, 3)));
        assertNull(landed.get(at(-4, 64, 0)));
        assertNull(landed.get(at(0, 64, -4)));
    }

    @Test
    public void revolveKeepsEachHeightsRadius() {
        Set<BlockPos> profile = cells(at(3, 64, 0), at(2, 65, 0), at(1, 66, 0));
        Map<BlockPos, Landing> landed = Revolve.sweep(profile, PIVOT, 360);
        assertEquals(
            at(2, 65, 0),
            landed.get(at(-2, 65, 0))
                .from());
        assertNull(landed.get(at(-3, 65, 0)));
        assertEquals(
            at(1, 66, 0),
            landed.get(at(0, 66, -1))
                .from());
    }

    @Test
    public void tooLargeResultsAreRefused() {
        Set<BlockPos> far = cells(at(2000, 64, 0));
        assertThrows(IllegalArgumentException.class, () -> Revolve.sweep(far, PIVOT, 360));
    }
}
