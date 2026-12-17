package com.worive.forma.common.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Material;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;

public class OutputPatternTest {

    private static final List<OutputPattern.Entry> STONE_3_MOSS_1 = List.of(
        new OutputPattern.Entry(new Material(new BlockVariant("minecraft:stone", 0), "Stone"), 3),
        new OutputPattern.Entry(new Material(new BlockVariant("minecraft:mossy_cobblestone", 0), "Moss"), 1));

    private static OutputPattern pattern(OutputPattern.Layout layout) {
        return new OutputPattern(STONE_3_MOSS_1, 42L, layout);
    }

    private static double share(OutputPattern pattern, int size) {
        int first = 0;
        for (int x = 0; x < size; x++) for (int y = 0; y < size; y++) for (int z = 0; z < size; z++) {
            if (pattern.index(new BlockPos(x - 30, y, z + 1000)) == 0) first++;
        }
        return first / (double) (size * size * size);
    }

    @Test
    public void depthFollowsTheLocalTopAcrossSlopesAndStopsAtCaves() {
        OutputPattern pattern = pattern(new OutputPattern.Depth(4));
        Brush.ReadCells hill = (x, y, z) -> y > x + 20 || y == 8 ? Brush.Cell.AIR : Brush.Cell.FULL;
        for (int x = -6; x <= 6; x++) {
            assertEquals(0, pattern.index(new BlockPos(x, 20 + x, 0), hill));
            assertEquals(0, pattern.index(new BlockPos(x, 18 + x, 0), hill));
            assertEquals(1, pattern.index(new BlockPos(x, 17 + x, 0), hill));
            assertEquals(0, pattern.index(new BlockPos(x, 7, 0), hill));
        }
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Depth(0));
    }

    @Test
    public void wearFavorsCornersWithoutTreatingUnloadedNeighborsAsAir() {
        OutputPattern pattern = pattern(new OutputPattern.Wear(3));
        int corners = 0;
        for (int i = 0; i < 256; i++) {
            BlockPos pos = new BlockPos(i, 8, 0);
            Brush.ReadCells edge = (x, y, z) -> x < pos.x || y > 8 || z < 0 ? Brush.Cell.AIR : Brush.Cell.FULL;
            int row = pattern.index(pos, edge);
            assertEquals(row, pattern.index(pos, edge));
            corners += row;
            assertEquals(0, pattern.index(pos, (x, y, z) -> y > 8 ? Brush.Cell.AIR : Brush.Cell.FULL));
            assertEquals(0, pattern.index(pos, (x, y, z) -> y == 8 ? Brush.Cell.FULL : Brush.Cell.UNAVAILABLE));
        }
        assertTrue(corners > 0 && corners < 256);
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Wear(65));
    }

    @Test
    public void shadeUsesTheBrightestExposedFaceAndSeededCoverage() {
        var shade = pattern(new OutputPattern.Shade(100));
        var partial = pattern(new OutputPattern.Shade(40));
        var off = pattern(new OutputPattern.Shade(0));
        Brush.ReadCells south = (x, y, z) -> z > 0 ? Brush.Cell.AIR : Brush.Cell.FULL;
        int covered = 0;
        for (int x = -100; x < 100; x++) {
            BlockPos pos = new BlockPos(x, 10, 0);
            assertEquals(1, shade.index(pos, south));
            assertEquals(0, shade.index(pos, (a, b, c) -> c < 0 ? Brush.Cell.AIR : Brush.Cell.FULL));
            assertEquals(0, shade.index(pos, (a, b, c) -> c > 0 || b > 10 ? Brush.Cell.AIR : Brush.Cell.FULL));
            assertEquals(0, off.index(pos, south));
            assertEquals(partial.index(pos, south), partial.index(pos, south));
            covered += partial.index(pos, south);
        }
        assertTrue(covered > 0 && covered < 200);
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Shade(-1));
    }

    @Test
    public void occlusionRequiresOpaqueNeighborsOutsideAnExposedFace() {
        BlockPos pos = new BlockPos(0, 10, 0);
        var shadow = pattern(new OutputPattern.Occlusion(100));
        Brush.ReadCells corner = (x, y, z) -> y <= 10 || x < 0 || z < 0 ? Brush.Cell.FULL : Brush.Cell.AIR;
        assertEquals(1, shadow.index(pos, corner));
        assertEquals(0, pattern(new OutputPattern.Occlusion(0)).index(pos, corner));
        for (Brush.Cell cell : List.of(Brush.Cell.AIR, Brush.Cell.UNAVAILABLE, Brush.Cell.TRANSPARENT_FULL)) {
            assertEquals(
                0,
                shadow.index(pos, (x, y, z) -> y <= 10 ? Brush.Cell.FULL : x < 0 || z < 0 ? cell : Brush.Cell.AIR));
        }
        for (Brush.Cell cell : Brush.Cell.values()) assertEquals(0, shadow.index(pos, (x, y, z) -> cell));
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Occlusion(101));
    }

    @Test
    public void dampTracksTheNearestGroundBesideEachWallColumn() {
        var damp = pattern(new OutputPattern.Damp(4, 100));
        Brush.ReadCells wall = (x, y, z) -> z == 0 || y <= (z < 0 ? 2 : 10 + x) ? Brush.Cell.FULL : Brush.Cell.AIR;
        for (int x = -4; x <= 4; x++) {
            assertEquals(0, damp.index(new BlockPos(x, 10 + x, 0), wall));
            assertEquals(1, damp.index(new BlockPos(x, 11 + x, 0), wall));
            assertEquals(1, damp.index(new BlockPos(x, 12 + x, 0), wall));
            assertEquals(0, damp.index(new BlockPos(x, 13 + x, 0), wall));
        }
        BlockPos base = new BlockPos(0, 11, 0);
        assertEquals(
            0,
            damp.index(
                base,
                (x, y, z) -> z == 0 ? Brush.Cell.FULL : y >= 11 ? Brush.Cell.AIR : Brush.Cell.UNAVAILABLE));
        assertEquals(0, damp.index(base, (x, y, z) -> Brush.Cell.FULL));
        assertEquals(0, damp.index(base, (x, y, z) -> Brush.Cell.AIR));
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Damp(0, 50));
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Damp(4, 101));
    }

    @Test
    public void dampStrengthAddsColumnsWithoutMovingExistingOnes() {
        var dry = pattern(new OutputPattern.Damp(4, 0));
        var light = pattern(new OutputPattern.Damp(4, 25));
        var heavy = pattern(new OutputPattern.Damp(4, 75));
        Brush.ReadCells wall = (x, y, z) -> z == 0 || y <= 10 ? Brush.Cell.FULL : Brush.Cell.AIR;
        int wet = 0;
        for (int x = -128; x < 128; x++) {
            BlockPos pos = new BlockPos(x, 11, 0);
            assertEquals(0, dry.index(pos, wall));
            int row = light.index(pos, wall);
            assertEquals(row, light.index(new BlockPos(x, 12, 0), wall));
            assertTrue(row <= heavy.index(pos, wall));
            wet += row;
        }
        assertTrue(wet > 0 && wet < 128);
    }

    @Test
    public void freeSpaceLayoutsDependOnlyOnPositionAndSeed() {
        OutputPattern.Layout[] layouts = { new OutputPattern.Uniform(), new OutputPattern.Clustered(5),
            new OutputPattern.Gradient(new BlockPos(0, 0, 0), new BlockPos(20, 9, -4), true, 6) };
        for (OutputPattern.Layout layout : layouts) {
            OutputPattern a = pattern(layout), b = pattern(layout);
            OutputPattern reseeded = new OutputPattern(STONE_3_MOSS_1, 43L, layout);
            int differences = 0;
            // Visit b in reverse, as a different batch or tick slice would.
            for (int i = 0; i < 4096; i++) {
                BlockPos pos = new BlockPos(i % 16 - 8, i / 256, i / 16 % 16);
                BlockPos mirror = new BlockPos(7 - i % 16, 15 - i / 256, 15 - i / 16 % 16);
                assertEquals(a.index(pos), a.index(pos));
                assertEquals(a.index(mirror), b.index(mirror));
                if (a.index(pos) != reseeded.index(pos)) differences++;
            }
            if (!(layout instanceof OutputPattern.Gradient)) assertNotEquals(0, differences);
        }
    }

    @Test
    public void uniformKeepsTheExistingDraw() {
        OutputPattern uniform = new OutputPattern(STONE_3_MOSS_1, 42L);
        assertEquals(new OutputPattern.Uniform(), uniform.layout());
        assertEquals(0.75, share(uniform, 32), 0.02);
    }

    @Test
    public void clustersKeepWeightSharesAndFormPatches() {
        OutputPattern clustered = pattern(new OutputPattern.Clustered(4));
        assertEquals(0.75, share(clustered, 64), 0.04);

        int same = 0, pairs = 0;
        for (int x = 0; x < 63; x++) for (int z = 0; z < 64; z++) {
            pairs++;
            if (clustered.index(new BlockPos(x, 5, z)) == clustered.index(new BlockPos(x + 1, 5, z))) same++;
        }
        // Independent draws at 75/25 match a neighbor 62.5% of the time.
        assertTrue("neighbors matched " + same + " of " + pairs, same / (double) pairs > 0.8);
    }

    @Test
    public void gradientBandsFollowRowsInOrderByWeight() {
        OutputPattern planar = pattern(
            new OutputPattern.Gradient(new BlockPos(0, 0, 0), new BlockPos(0, 100, 0), false, 0));
        assertEquals(0, planar.index(new BlockPos(9, -5, 3)));
        assertEquals(0, planar.index(new BlockPos(9, 74, 3)));
        assertEquals(1, planar.index(new BlockPos(-4, 75, 8)));
        assertEquals(1, planar.index(new BlockPos(0, 400, 0)));

        OutputPattern spherical = pattern(
            new OutputPattern.Gradient(new BlockPos(0, 0, 0), new BlockPos(0, 0, 40), true, 0));
        assertEquals(0, spherical.index(new BlockPos(20, 0, 20)));
        assertEquals(1, spherical.index(new BlockPos(-25, 20, 0)));

        OutputPattern dithered = pattern(
            new OutputPattern.Gradient(new BlockPos(0, 0, 0), new BlockPos(0, 100, 0), false, 16));
        int first = 0, mixed = 0;
        for (int y = 0; y < 100; y++) for (int x = 0; x < 40; x++) {
            int index = dithered.index(new BlockPos(x, y, 0));
            if (index == 0) first++;
            if (y >= 68 && y < 82 && index != planar.index(new BlockPos(x, y, 0))) mixed++;
        }
        assertEquals(0.75, first / 4000.0, 0.02);
        assertTrue(mixed > 0);
        assertEquals(0, dithered.index(new BlockPos(5, 60, 0)));
        assertEquals(1, dithered.index(new BlockPos(5, 90, 0)));
    }

    @Test
    public void rejectsDegenerateLayouts() {
        BlockPos pin = new BlockPos(1, 2, 3);
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Gradient(pin, pin, false, 0));
        assertThrows(IllegalArgumentException.class, () -> new OutputPattern.Clustered(0));
        assertThrows(
            IllegalArgumentException.class,
            () -> new OutputPattern.Gradient(pin, new BlockPos(0, 0, 0), false, OutputPattern.MAX_DITHER + 1));
    }
}
