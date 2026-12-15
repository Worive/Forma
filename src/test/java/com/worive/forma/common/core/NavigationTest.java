package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class NavigationTest {

    /** Stone floors at y 0, 10, and 20, so rooms span y 1-9, 11-15, and 17-19. */
    private static final Navigation.Space FLOORS = (x, y, z) -> y == 0 || y == 10 || y == 16 || y == 20;

    private static BlockPos at(int y) {
        return new BlockPos(5, y, 5);
    }

    @Test
    public void ascendClimbsPastTheCeilingToTheNextFloor() {
        assertEquals(at(17), Navigation.ascend(FLOORS, at(11), 64));
        assertEquals(at(17), Navigation.ascend(FLOORS, at(13), 64));
        assertEquals(at(21), Navigation.ascend(FLOORS, at(17), 64));
        assertNull(Navigation.ascend(FLOORS, at(21), 64));
    }

    @Test
    public void descendDropsPastTheFloorToTheOneBelow() {
        assertEquals(at(11), Navigation.descend(FLOORS, at(17), 64));
        assertEquals(at(1), Navigation.descend(FLOORS, at(11), 64));
        assertNull(Navigation.descend(FLOORS, at(1), 64));
    }

    @Test
    public void ceilingStopsUnderTheFirstSolidBlockAbove() {
        assertEquals(at(14), Navigation.ceiling(FLOORS, at(11), 64));
        assertNull(Navigation.ceiling(FLOORS, at(14), 64));
    }

    @Test
    public void unstuckRisesToTheFirstFreeSpot() {
        assertEquals(at(11), Navigation.unstuck(FLOORS, at(10), 64));
        assertEquals(at(11), Navigation.unstuck(FLOORS, at(11), 64));
    }

    @Test
    public void throughCrossesAWallToTheFirstStandingSpot() {
        Navigation.Space wall = (x, y, z) -> y == 0 || x >= 3 && x <= 4 && y < 5;
        assertEquals(new BlockPos(5, 1, 0), Navigation.through(wall, 0.5, 1.5, 0.5, 1, 0, 0, 64));
        assertNull(Navigation.through(FLOORS, 0.5, 11.5, 0.5, 1, 0, 0, 64));
    }
}
