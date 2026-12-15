package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DistortTest {

    @Test
    public void theSameSeedAlwaysMovesAPositionTheSameWay() {
        Distort distort = new Distort(8, 4, 1234);
        Distort again = new Distort(8, 4, 1234);
        Distort other = new Distort(8, 4, 1235);
        int moved = 0, differs = 0;
        for (int x = -20; x < 20; x++) for (int z = -20; z < 20; z++) {
            BlockPos pos = new BlockPos(x, 64, z);
            BlockPos source = distort.source(pos);
            assertEquals(source, again.source(pos));
            assertTrue(Math.abs(source.x - x) <= 4 && Math.abs(source.y - 64) <= 4 && Math.abs(source.z - z) <= 4);
            if (!source.equals(pos)) moved++;
            if (!source.equals(other.source(pos))) differs++;
        }
        assertTrue(moved > 400);
        assertTrue(differs > 400);
        // Pinned so a seed keeps meaning the same distortion across versions.
        assertEquals(8.162312497457906E-4, Distort.noise(7, 1.25, -3.5, 9.75), 0);
        assertEquals(new BlockPos(4, 63, -4), distort.source(new BlockPos(3, 64, -5)));
        assertNotEquals(Distort.noise(7, 1.25, -3.5, 9.75), Distort.noise(8, 1.25, -3.5, 9.75), 0);
    }

    @Test
    public void noiseStaysInRangeAndIsContinuous() {
        for (int i = 0; i < 2000; i++) {
            double x = i * 0.137, y = i * -0.071, z = i * 0.29;
            double value = Distort.noise(42, x, y, z);
            assertTrue(value >= -1 && value <= 1);
            assertEquals(value, Distort.noise(42, x + 1e-6, y, z), 1e-4);
        }
    }

    @Test
    public void rejectsSettingsOutsideTheirRanges() {
        assertTrue(new Distort(1, 1, 0).valid());
        assertFalse(new Distort(0, 1, 0).valid());
        assertFalse(new Distort(1, Distort.MAX_STRENGTH + 1, 0).valid());
        assertFalse(new Distort(1, 1, -1).valid());
    }
}
