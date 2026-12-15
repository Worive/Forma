package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;

import org.junit.Test;

public class GroundSnapTest {

    private static final int HEIGHT = 64;
    /** Flat ground whose top block is at y 10. */
    private static final Navigation.Space FLAT = (x, y, z) -> y <= 10;
    /** Ground at y 10, except a step up to y 14 where x is at least 5. */
    private static final Navigation.Space STEP = (x, y, z) -> y <= (x >= 5 ? 14 : 10);

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    @Test
    public void dropsToTheFirstSolidBlockBelow() {
        assertEquals(Integer.valueOf(-9), GroundSnap.shift(List.of(at(0, 20, 0), at(0, 21, 0)), FLAT, HEIGHT));
    }

    @Test
    public void raisesOutOfTerrain() {
        assertEquals(Integer.valueOf(4), GroundSnap.shift(List.of(at(0, 7, 0), at(0, 8, 0)), FLAT, HEIGHT));
    }

    @Test
    public void restingPlacementStaysPut() {
        assertEquals(Integer.valueOf(0), GroundSnap.shift(List.of(at(0, 11, 0)), FLAT, HEIGHT));
    }

    @Test
    public void highestSupportDecidesOverUnevenGround() {
        assertEquals(Integer.valueOf(-5), GroundSnap.shift(List.of(at(0, 20, 0), at(5, 20, 0)), STEP, HEIGHT));
    }

    @Test
    public void onlyTheLowestCellOfAColumnLands() {
        assertEquals(Integer.valueOf(-14), GroundSnap.shift(List.of(at(0, 30, 0), at(0, 25, 0)), FLAT, HEIGHT));
    }

    @Test
    public void columnsOverVoidAreIgnoredWhileOthersHaveSupport() {
        Navigation.Space ledge = (x, y, z) -> x == 0 && y <= 10;
        assertEquals(Integer.valueOf(-9), GroundSnap.shift(List.of(at(0, 20, 0), at(3, 20, 0)), ledge, HEIGHT));
    }

    @Test
    public void noSupportBelowGivesNull() {
        assertNull(GroundSnap.shift(List.of(at(0, 20, 0)), (x, y, z) -> false, HEIGHT));
    }

    @Test
    public void nothingToPlaceGivesNull() {
        assertNull(GroundSnap.shift(List.of(), FLAT, HEIGHT));
    }

    @Test
    public void raiseThatLeavesTheWorldGivesNull() {
        assertNull(GroundSnap.shift(List.of(at(0, 5, 0), at(0, 60, 0)), (x, y, z) -> y <= 62, HEIGHT));
    }

    @Test
    public void negativeCoordinatesKeepColumnsApart() {
        Navigation.Space ground = (x, y, z) -> y <= (x < 0 ? 4 : 10);
        assertEquals(Integer.valueOf(-9), GroundSnap.shift(List.of(at(-1, 20, 0), at(1, 20, 0)), ground, HEIGHT));
    }
}
