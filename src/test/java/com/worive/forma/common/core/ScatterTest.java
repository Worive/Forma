package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class ScatterTest {

    @Test
    public void preparedGroundCanBeReusedAcrossSettingsChanges() {
        List<BlockPos> sites = flat(16, 5);
        sites.add(new BlockPos(2, 8, 2));
        List<BlockPos> extents = List.of(new BlockPos(2, 1, 0));
        PlanSteps preparation = new PlanSteps();
        Iterable<BlockPos> snapshot = sites::iterator;
        Scatter.Ground ground = Scatter.prepareGround(preparation, snapshot);
        preparation.complete();
        List<BlockPos> original = List.copyOf(sites);
        sites.clear();
        for (Scatter.Settings settings : List.of(
            new Scatter.Settings(100, 4, false, false, 1),
            new Scatter.Settings(60, 2, true, true, 2),
            new Scatter.Settings(100, 4, false, false, 1))) {
            List<Scatter.Copy> copies = new ArrayList<>();
            PlanSteps plan = new PlanSteps();
            Scatter.pick(plan, ground, extents, settings, (candidate, copy, accept) -> {
                copies.add(copy);
                accept.run();
            });
            plan.complete();
            assertEquals(Scatter.pick(original, extents, settings, copy -> true), copies);
        }
    }

    @Test
    public void largeFootprintsYieldAndWaitForAcceptanceBeforeCheckingSpacing() {
        PlanSteps steps = new PlanSteps();
        List<BlockPos> ground = List.of(new BlockPos(-1, 4, 0), new BlockPos(0, 6, 0));
        List<Scatter.Copy> accepted = new ArrayList<>();
        Scatter.pick(
            steps,
            ground,
            List.of(new BlockPos(31, 0, 31)),
            new Scatter.Settings(100, 4, false, false, 1),
            (candidate, copy, accept) -> {
                int[] remaining = { 1024 };
                candidate.until(() -> --remaining[0] == 0);
                candidate.then(() -> {
                    accepted.add(copy);
                    accept.run();
                });
            });
        for (int i = 0; i < 1024; i++) assertFalse(steps.step());
        assertTrue(accepted.isEmpty());
        steps.complete();
        assertEquals(1, accepted.size());
        assertEquals(
            6,
            accepted.get(0)
                .anchor().y);
    }

    @Test
    public void rejectingEveryLargeFlatCopyCostsLinearSteps() {
        List<BlockPos> ground = flat(64, 64);
        PlanSteps steps = new PlanSteps();
        Set<BlockPos> attempts = new HashSet<>();
        Scatter.pick(
            steps,
            ground,
            List.of(new BlockPos(63, 0, 63)),
            new Scatter.Settings(100, 0, false, false, 1),
            (candidate, copy, accept) -> attempts.add(copy.anchor()));
        int work = 0;
        while (!steps.step()) assertTrue(++work <= 4 * ground.size());
        assertEquals(ground.size(), attempts.size());
    }

    @Test
    public void unevenFootprintsMatchFullScanAcrossTurnsAndMissingColumns() {
        List<BlockPos> ground = new ArrayList<>();
        for (int x = -17; x <= 17; x++) for (int z = -15; z <= 15; z++) {
            if ((x + z) % 3 != 0) ground.add(new BlockPos(x, x * z, z));
        }
        ground.add(new BlockPos(-1, 300, 0));
        BlockPos extent = new BlockPos(17, 2, 12);
        List<Scatter.Copy> copies = Scatter
            .pick(ground, List.of(extent), new Scatter.Settings(100, 0, true, true, 19), copy -> true);
        assertEquals(ground.size(), copies.size());
        for (Scatter.Copy copy : copies) {
            Cuboid box = copy.landed(extent);
            int highest = Integer.MIN_VALUE;
            for (BlockPos site : ground) {
                if (box.contains(site.x, box.min.y, site.z)) highest = Math.max(highest, site.y);
            }
            assertEquals(highest, box.min.y);
        }
    }

    private static List<BlockPos> flat(int size, int y) {
        List<BlockPos> ground = new ArrayList<>();
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) ground.add(new BlockPos(x, y, z));
        return ground;
    }

    @Test
    public void sameInputsPickTheSameCopiesWhateverTheScanOrder() {
        List<BlockPos> ground = flat(32, 5);
        List<BlockPos> extents = List.of(new BlockPos(2, 3, 1), new BlockPos(0, 0, 0));
        Scatter.Settings settings = new Scatter.Settings(20, 4, true, true, 42);
        List<Scatter.Copy> first = Scatter.pick(ground, extents, settings, copy -> true);
        List<BlockPos> shuffled = new ArrayList<>(ground);
        Collections.reverse(shuffled);
        assertEquals(first, Scatter.pick(shuffled, extents, settings, copy -> true));
        assertFalse(first.isEmpty());
        assertNotEquals(
            first,
            Scatter.pick(ground, extents, new Scatter.Settings(20, 4, true, true, 43), copy -> true));
    }

    @Test
    public void copiesKeepTheirSpacingAndUseEverySource() {
        List<BlockPos> extents = List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 1));
        List<Scatter.Copy> copies = Scatter
            .pick(flat(40, 0), extents, new Scatter.Settings(100, 6, false, false, 7), copy -> true);
        Set<Integer> sources = new HashSet<>();
        for (int i = 0; i < copies.size(); i++) {
            sources.add(
                copies.get(i)
                    .source());
            assertTrue(
                copies.get(i)
                    .transform()
                    .identity());
            for (int j = 0; j < i; j++) {
                BlockPos a = center(copies.get(i), extents), b = center(copies.get(j), extents);
                int dx = a.x - b.x, dz = a.z - b.z;
                assertTrue("copies closer than 6", dx * dx + dz * dz >= 36);
            }
        }
        assertEquals(Set.of(0, 1), sources);
    }

    @Test
    public void turnsAndMirrorsAreQuarterTurnsAboutYAndXMirrors() {
        Set<BlockTransform> seen = new HashSet<>();
        for (Scatter.Copy copy : Scatter.pick(
            flat(24, 0),
            List.of(new BlockPos(2, 1, 0)),
            new Scatter.Settings(100, 0, true, true, 3),
            copy -> true)) {
            seen.add(copy.transform());
            assertEquals(
                2,
                copy.transform()
                    .y());
        }
        assertEquals(8, seen.size());
    }

    @Test
    public void copyRestsOnTheHighestGroundUnderItsFootprint() {
        List<BlockPos> ground = new ArrayList<>(List.of(new BlockPos(0, 4, 0), new BlockPos(1, 7, 0)));
        List<Scatter.Copy> copies = Scatter
            .pick(ground, List.of(new BlockPos(1, 2, 0)), new Scatter.Settings(100, 10, false, false, 1), copy -> true);
        assertEquals(1, copies.size());
        Cuboid landed = copies.get(0)
            .landed(new BlockPos(1, 2, 0));
        assertEquals(7, landed.min.y);
        assertEquals(1, landed.max.x - landed.min.x);
    }

    @Test
    public void aRejectedCopyKeepsNoRoom() {
        List<BlockPos> ground = flat(10, 0);
        List<BlockPos> extents = List.of(new BlockPos(0, 0, 0));
        Scatter.Settings settings = new Scatter.Settings(100, 3, false, false, 9);
        List<Scatter.Copy> all = Scatter.pick(ground, extents, settings, copy -> true);
        BlockPos refused = all.get(0)
            .anchor();
        List<Scatter.Copy> some = Scatter.pick(
            ground,
            extents,
            settings,
            copy -> !copy.anchor()
                .equals(refused));
        assertFalse(
            some.stream()
                .anyMatch(
                    copy -> copy.anchor()
                        .equals(refused)));
        assertTrue(some.size() >= all.size() - 1);
        assertTrue(
            Scatter.pick(ground, extents, new Scatter.Settings(0, 0, false, false, 9), copy -> true)
                .isEmpty());
    }

    private static BlockPos center(Scatter.Copy copy, List<BlockPos> extents) {
        Cuboid box = copy.landed(extents.get(copy.source()));
        return new BlockPos((box.min.x + box.max.x) / 2, 0, (box.min.z + box.max.z) / 2);
    }
}
