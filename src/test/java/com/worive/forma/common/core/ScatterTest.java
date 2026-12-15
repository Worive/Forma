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
