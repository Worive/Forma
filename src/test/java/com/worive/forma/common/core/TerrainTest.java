package com.worive.forma.common.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import org.junit.Test;

import com.worive.forma.common.core.Brush.Footprint;
import com.worive.forma.common.core.Terrain.Area;
import com.worive.forma.common.core.Terrain.Mode;

public class TerrainTest {

    @Test
    public void smoothingCanPauseWithinEveryPassWithoutChangingResults() {
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos pos : new Cuboid(-4, 0, -4, 4, 6, 4)) cells.add(pos);
        Function<BlockPos, String> solid = p -> p.y <= (p.x > 0 ? 2 : 4) ? "stone" : null;
        for (Terrain.Intent intent : Terrain.Intent.values()) {
            PlanSteps steps = new PlanSteps();
            Map<BlockPos, String> changes = new java.util.HashMap<>();
            Terrain.smooth(steps, cells, solid, 3, intent, changes::put);
            for (int i = 0; i < 4 * cells.size(); i++) assertFalse(steps.step());
            assertTrue(changes.isEmpty());
            steps.complete();
            assertEquals(Terrain.smooth(cells, solid, 3, intent), changes);
        }
    }

    private static final BlockPos SPIKE = new BlockPos(0, 65, 0);
    private static final List<BlockPos> DAB = Collections.singletonList(new BlockPos(10, 64, -3));

    @Test
    public void footprintSetsColumnsAndWindows() {
        Area sphere = Terrain.area(DAB, 5, Footprint.SPHERE);
        assertEquals(5, sphere.width);
        assertEquals(8, sphere.minX);
        assertTrue(sphere.edits(column(sphere, 10, -3)));
        assertFalse(sphere.edits(column(sphere, 8, -5)));
        assertEquals(62, sphere.low(column(sphere, 10, -3)));
        assertEquals(66, sphere.high(column(sphere, 10, -3)));
    }

    @Test
    public void raiseFallsOffTowardTheEdgeAndFlattenLevelsToTheTarget() {
        Area area = Terrain.area(DAB, 5, Footprint.CYLINDER);
        int[] heights = new int[area.columns()];
        Arrays.fill(heights, 64);
        heights[column(area, 12, -3)] = Terrain.NONE;

        int[] raised = Terrain.reshape(area, heights, Mode.RAISE, 4, 0);
        assertEquals(68, raised[column(area, 10, -3)]);
        assertEquals(67, raised[column(area, 11, -3)]);
        assertEquals(Terrain.NONE, raised[column(area, 12, -3)]);
        assertEquals(64, raised[column(area, 8, -5)]);

        int[] lowered = Terrain.reshape(area, heights, Mode.LOWER, 4, 0);
        assertEquals(60, lowered[column(area, 10, -3)]);

        heights[column(area, 9, -3)] = 61;
        int[] flat = Terrain.reshape(area, heights, Mode.FLATTEN, 1, 63);
        assertEquals(63, flat[column(area, 9, -3)]);
        assertEquals(63, flat[column(area, 10, -2)]);
    }

    @Test
    public void curvesKeepTheLegacyRoundValuesAndRespectTheFootprint() {
        Area area = Terrain.area(DAB, 5, Footprint.CUBE);
        int[] heights = new int[area.columns()];
        int[] soft = Terrain.reshape(area, heights, Mode.RAISE, 5, 0, Terrain.Falloff.SOFT);
        assertEquals(5, soft[column(area, 10, -3)]);
        assertEquals(0, soft[column(area, 8, -5)]);
        assertTrue(soft[column(area, 11, -3)] < 4);
        int[] rounded = Terrain.reshape(area, heights, Mode.RAISE, 5, 0, Terrain.Falloff.ROUND);
        assertArrayEquals(Terrain.reshape(area, heights, Mode.RAISE, 5, 0), rounded);
        assertEquals(4, rounded[column(area, 11, -3)]);
        assertEquals(0, rounded[column(area, 8, -5)]);
        int[] linear = Terrain.reshape(area, heights, Mode.LOWER, 5, 0, Terrain.Falloff.LINEAR);
        assertEquals(-5, linear[column(area, 10, -3)]);
        assertEquals(-3, linear[column(area, 11, -3)]);
        assertEquals(-1, linear[column(area, 12, -3)]);
        int[] flat = Terrain.reshape(area, heights, Mode.RAISE, 5, 0, Terrain.Falloff.FLAT);
        assertTrue(
            Arrays.stream(flat)
                .allMatch(h -> h == 5));
        Area round = Terrain.area(DAB, 5, Footprint.CYLINDER);
        assertEquals(0, Terrain.reshape(round, heights, Mode.RAISE, 5, 0, Terrain.Falloff.FLAT)[0]);
    }

    @Test
    public void narrowerTaperWidensTheCenterAndStillGradesTheRim() {
        Area area = Terrain.area(DAB, 5, Footprint.CUBE);
        int[] heights = new int[area.columns()];
        int center = column(area, 10, -3);
        int shoulder = column(area, 11, -3);
        int rim = column(area, 12, -3);
        for (Mode mode : List.of(Mode.RAISE, Mode.LOWER, Mode.BLEND, Mode.RIVERBED)) {
            int sign = mode == Mode.LOWER || mode == Mode.RIVERBED ? -1 : 1;
            int target = mode == Mode.BLEND ? 5 : 0;
            int[] half = Terrain.reshape(area, heights, mode, 5, target, Terrain.Falloff.LINEAR, 50);
            assertEquals(5 * sign, half[center]);
            assertEquals(5 * sign, half[shoulder]);
            assertEquals(2 * sign, half[rim]);
            assertEquals(0, half[0]);
        }
        assertEquals(3, Terrain.reshape(area, heights, Mode.RAISE, 5, 0, Terrain.Falloff.ROUND, 50)[rim]);
        assertEquals(5, Terrain.reshape(area, heights, Mode.RAISE, 5, 0, Terrain.Falloff.SOFT, 1)[rim]);
    }

    @Test
    public void blendGradesBothSidesOfAFoundationWithoutOvershooting() {
        Area area = Terrain.area(DAB, 5, Footprint.CUBE);
        int[] heights = new int[area.columns()];
        Arrays.fill(heights, 60);
        heights[column(area, 11, -3)] = 68;
        int[] graded = Terrain.reshape(area, heights, Mode.BLEND, 3, 64, Terrain.Falloff.LINEAR);
        assertEquals(63, graded[column(area, 10, -3)]);
        assertEquals(66, graded[column(area, 11, -3)]);
        assertEquals(60, graded[0]);
        int[] second = Terrain.reshape(area, graded, Mode.BLEND, 3, 64, Terrain.Falloff.FLAT);
        assertEquals(64, second[column(area, 10, -3)]);
        assertEquals(64, second[column(area, 11, -3)]);
    }

    @Test
    public void riverbedHasGradedBanksAndDoesNotRaiseOrDeepenLowGround() {
        Area area = Terrain.area(DAB, 5, Footprint.CUBE);
        int[] heights = new int[area.columns()];
        Arrays.fill(heights, 64);
        heights[column(area, 10, -2)] = 50;
        int[] river = Terrain.reshape(area, heights, Mode.RIVERBED, 5, 64, Terrain.Falloff.LINEAR);
        assertEquals(59, river[column(area, 10, -3)]);
        assertEquals(61, river[column(area, 11, -3)]);
        assertEquals(63, river[column(area, 12, -3)]);
        assertEquals(50, river[column(area, 10, -2)]);
        assertEquals(59, Terrain.reshape(area, river, Mode.RIVERBED, 5, 64)[column(area, 10, -3)]);
    }

    @Test
    public void terraceSnapsBothSidesOfTheFirstLevelAndPreservesGaps() {
        Area area = Terrain.area(DAB, 3, Footprint.CUBE);
        int[] heights = { 59, 60, 61, 62, 63, 64, 65, 66, Terrain.NONE };
        int[] stepped = Terrain.reshape(area, heights, Mode.TERRACE, 3, 63);
        assertArrayEquals(new int[] { 60, 60, 60, 63, 63, 63, 66, 66, Terrain.NONE }, stepped);
        assertArrayEquals(stepped, Terrain.reshape(area, stepped, Mode.TERRACE, 3, 63));
        assertEquals(59, heights[0]);
    }

    @Test
    public void talusMovesLooseLayersOnlyAcrossSharedEdgesAndStopsAtOneBlockSlopes() {
        Area area = Terrain.area(DAB, 3, Footprint.CUBE);
        int n = Terrain.NONE;
        int[] heights = { n, n, 70, 60, n, n, 60, 68, 68 };
        assertArrayEquals(
            new int[] { n, n, 70, 60, n, n, 62, 66, 68 },
            Terrain.reshape(area, heights, Mode.TALUS, 2, 0));
        int[] hill = { 65, 65, 65, 65, 55, 65, 65, 65, 65 };
        int[] slope = Terrain.reshape(area, hill, Mode.TALUS, 3, 0);
        assertEquals(58, slope[4]);
        assertEquals(
            Arrays.stream(hill)
                .sum(),
            Arrays.stream(slope)
                .sum());
        int[] ramp = { 61, 62, 63, 61, 62, 63, 61, 62, 63 };
        assertArrayEquals(ramp, Terrain.reshape(area, ramp, Mode.TALUS, 8, 0));
    }

    @Test
    public void rougheningIsBoundedAndFollowsTheWorldRatherThanDabOrder() {
        List<BlockPos> dabs = List.of(new BlockPos(-8, 64, -3), new BlockPos(4, 64, -3));
        Area area = Terrain.area(dabs, 21, Footprint.CYLINDER);
        int[] heights = new int[area.columns()];
        int[] rough = Terrain.reshape(area, heights, Mode.ROUGHEN, 5, 0);
        Area reversed = Terrain.area(List.of(dabs.get(1), dabs.get(0)), 21, Footprint.CYLINDER);
        assertArrayEquals(rough, Terrain.reshape(reversed, heights, Mode.ROUGHEN, 5, 0));
        assertTrue(
            Arrays.stream(rough)
                .anyMatch(h -> h < 0));
        assertTrue(
            Arrays.stream(rough)
                .anyMatch(h -> h > 0));
        for (int i = 0; i < rough.length; i++) {
            assertTrue(Math.abs(rough[i]) <= 5);
            if (!area.edits(i)) assertEquals(0, rough[i]);
        }
    }

    @Test
    public void smoothingInThreeDimensionsCutsASpikeFillsATrenchAndKeepsFlatGround() {
        Set<BlockPos> inside = new HashSet<>();
        Terrain.addVolume(inside, 7, Footprint.CUBE, new BlockPos(0, 64, 0));
        assertEquals(343, inside.size());

        // Ground up to y = 64 with a one-block spike, and a one-wide trench such as a river bed along X.
        Function<BlockPos, String> world = pos -> pos.y <= 64 && !(pos.z == 2 && pos.y >= 63) || pos.equals(SPIKE)
            ? pos.y == 64 ? "grass" : "dirt"
            : null;
        Map<BlockPos, String> changes = Terrain.smooth(inside, world, 1, Terrain.Intent.KEEP);
        assertTrue(changes.containsKey(SPIKE));
        assertNull(changes.get(SPIKE));
        // The trench gets shallower from the bottom up, and its new floor is surface.
        assertEquals("grass", changes.get(new BlockPos(0, 63, 2)));
        assertFalse(changes.containsKey(new BlockPos(0, 64, -2)));
        assertFalse(changes.containsKey(new BlockPos(0, 65, -2)));
        // More passes fill it to the surface.
        assertEquals(
            "grass",
            Terrain.smooth(inside, world, 4, Terrain.Intent.KEEP)
                .get(new BlockPos(0, 64, 2)));

        Function<BlockPos, String> flat = pos -> pos.y <= 64 ? "stone" : null;
        assertTrue(
            Terrain.smooth(inside, flat, 5, Terrain.Intent.KEEP)
                .isEmpty());
    }

    @Test
    public void smoothingRoundsACliffEdgeAndKeepsGrassOnTheNewTop() {
        Set<BlockPos> inside = new HashSet<>();
        Terrain.addVolume(inside, 9, Footprint.SPHERE, new BlockPos(0, 66, 0));
        Function<BlockPos, String> cliff = pos -> {
            int top = pos.z >= 0 ? 68 : 64;
            return pos.y > top ? null : pos.y == top ? "grass" : "dirt";
        };
        Map<BlockPos, String> changes = Terrain.smooth(inside, cliff, 3, Terrain.Intent.KEEP);
        assertNull(changes.get(new BlockPos(0, 68, 0)));
        assertTrue(changes.containsKey(new BlockPos(0, 68, 0)));
        assertEquals("grass", changes.get(new BlockPos(0, 67, 0)));
        // The filled foot of the cliff is a new top too.
        assertEquals("grass", changes.get(new BlockPos(0, 65, -1)));
    }

    @Test
    public void erodeWearsAwayAndBuildUpFillsWhereKeepVolumeLeavesTerrain() {
        Set<BlockPos> inside = new HashSet<>();
        Terrain.addVolume(inside, 7, Footprint.CUBE, new BlockPos(0, 64, 0));
        // A plateau edge Keep volume leaves in place, and an inside corner it leaves empty.
        Function<BlockPos, String> step = pos -> pos.y <= 64 && (pos.x <= 0 || pos.y <= 63) ? "stone" : null;
        BlockPos edge = new BlockPos(0, 64, 0);
        BlockPos corner = new BlockPos(1, 64, 0);
        Map<BlockPos, String> keep = Terrain.smooth(inside, step, 1, Terrain.Intent.KEEP);
        assertFalse(keep.containsKey(edge));
        assertFalse(keep.containsKey(corner));
        Map<BlockPos, String> erode = Terrain.smooth(inside, step, 1, Terrain.Intent.ERODE);
        assertTrue(erode.containsKey(edge));
        assertNull(erode.get(edge));
        assertTrue(
            erode.values()
                .stream()
                .allMatch(Objects::isNull));
        Map<BlockPos, String> build = Terrain.smooth(inside, step, 1, Terrain.Intent.BUILD_UP);
        assertEquals("stone", build.get(corner));
        assertTrue(
            build.values()
                .stream()
                .allMatch(Objects::nonNull));

        Function<BlockPos, String> flat = pos -> pos.y <= 64 ? "stone" : null;
        for (Terrain.Intent intent : Terrain.Intent.values()) for (int passes = 1; passes <= 16; passes++) assertTrue(
            intent + " " + passes,
            Terrain.smooth(inside, flat, passes, intent)
                .isEmpty());
    }

    @Test
    public void intentThresholdsStayBetweenFlatGroundAndHalf() {
        for (int passes = 1; passes <= 16; passes++) {
            double erode = Terrain.threshold(Terrain.Intent.ERODE, passes);
            double build = Terrain.threshold(Terrain.Intent.BUILD_UP, passes);
            assertTrue(erode > 0.5 && erode < 0.75);
            assertEquals(1, erode + build, 1e-12);
        }
        assertEquals(0.5, Terrain.threshold(Terrain.Intent.KEEP, 4), 0);
    }

    @Test
    public void strokeKeepsTheStrongestFalloffWhereDabsOverlap() {
        List<BlockPos> dabs = Arrays.asList(new BlockPos(0, 64, 0), new BlockPos(2, 64, 0));
        Area area = Terrain.area(dabs, 3, Footprint.CUBE);
        assertEquals(5, area.width);
        int[] heights = new int[area.columns()];
        Arrays.fill(heights, 64);
        int[] raised = Terrain.reshape(area, heights, Mode.RAISE, 3, 0);
        assertEquals(67, raised[column(area, 0, 0)]);
        assertEquals(67, raised[column(area, 2, 0)]);
        assertEquals(66, raised[column(area, 1, 0)]);
    }

    @Test
    public void blocksFallOntoFixedCellsAndTheColumnFloor() {
        boolean[] filled = { false, true, false, true, false, false, true };
        boolean[] fixed = { false, false, false, true, false, false, false };
        assertArrayEquals(new int[] { 1, -1, -1, 3, 6, -1, -1 }, Terrain.fall(filled, fixed));
    }

    @Test
    public void looseCellsSinkThroughAirAndLiquidOntoSupport() {
        // Bottom up: stone, water, water, sand, air, stone, air, gravel, sand.
        boolean[] loose = { false, false, false, true, false, false, false, true, true };
        boolean[] passable = { false, true, true, false, true, false, true, false, false };
        // The sand replaces the lowest water, the upper water stays, and the gravel pile lands on the upper stone.
        assertArrayEquals(new int[] { 0, 3, 2, -1, 4, 5, 7, 8, -1 }, Terrain.settle(loose, passable));
    }

    @Test
    public void supportedLooseCellsStayPut() {
        boolean[] loose = { true, true, false };
        boolean[] passable = { false, false, true };
        assertArrayEquals(new int[] { 0, 1, 2 }, Terrain.settle(loose, passable));
    }

    private static int column(Area area, int x, int z) {
        return x - area.minX + (z - area.minZ) * area.width;
    }

    @Test
    public void naturalizeLayersEachRunOfGroundFromItsTop() {
        // Bottom up: 6 ground, a gap, 2 ground, then air above.
        boolean[] ground = { true, true, true, true, true, true, false, true, true, false };
        assertArrayEquals(new int[] { 5, 4, 3, 2, 1, 0, -1, 1, 0, -1 }, Terrain.naturalLevels(ground));
    }

    @Test
    public void floatingClustersAreThoseWithNoAnchoredCell() {
        Set<BlockPos> grounded = new HashSet<>(List.of(new BlockPos(0, 65, 0), new BlockPos(1, 66, 1)));
        Set<BlockPos> floating = new HashSet<>(List.of(new BlockPos(10, 80, 0), new BlockPos(10, 81, 0)));
        Set<BlockPos> tree = new HashSet<>(grounded);
        tree.addAll(floating);
        // The diagonal neighbor joins the grounded log to the leaf, but the cluster at y 80 stays apart.
        assertEquals(floating, Terrain.floating(tree, pos -> pos.y == 65));
        assertTrue(
            Terrain.floating(grounded, pos -> pos.y == 65)
                .isEmpty());
    }
}
