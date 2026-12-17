package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.worive.forma.common.core.Brush.Cell;
import com.worive.forma.common.core.Brush.FaceBlock;
import com.worive.forma.common.core.Brush.Footprint;

public class BrushTest {

    @Test
    public void highlightedFalloffMatchesOverlappingDabsOnLevelGround() {
        for (int taper : new int[] { 1, 45, 100 }) checkHighlights(taper);
    }

    private void checkHighlights(int taper) {
        List<BlockPos> dabs = List.of(new BlockPos(-5, 64, 3), new BlockPos(-3, 64, 3), new BlockPos(-3, 64, 4));
        for (Footprint footprint : Footprint.values()) for (Terrain.Falloff curve : Terrain.Falloff.values()) {
            for (Terrain.Mode mode : List.of(Terrain.Mode.RAISE, Terrain.Mode.LOWER, Terrain.Mode.ROUGHEN)) {
                Terrain.Profile profile = new Terrain.Profile(mode, 3, curve, taper);
                Set<BlockPos> highlighted = new HashSet<>();
                BlockPos prior = null;
                for (BlockPos dab : dabs) {
                    var marks = Brush.preview(
                        dab,
                        prior,
                        7,
                        footprint,
                        false,
                        new Selection(),
                        (x, y, z) -> y <= 64 ? Cell.FULL : Cell.AIR,
                        Symmetry.OFF,
                        Integer.MAX_VALUE,
                        profile);
                    for (FaceBlock mark : marks) highlighted.add(mark.position);
                    prior = dab;
                }
                Terrain.Area area = Terrain.area(dabs, 7, footprint);
                int[] changes = Terrain.reshape(area, new int[area.columns()], mode, 3, 0, curve, taper);
                Set<BlockPos> affected = new HashSet<>();
                for (int i = 0; i < changes.length; i++) {
                    if (changes[i] != 0) affected.add(new BlockPos(area.x(i), 64, area.z(i)));
                }
                assertEquals(footprint + " " + profile, affected, highlighted);
            }
        }
    }

    @Test
    public void selectionLimitsAffectedBlocksAndUnloadedNeighborsDoNotExposeFaces() {
        Selection selection = new Selection();
        selection.commit(new Cuboid(new BlockPos(-16, 3, 0), new BlockPos(-16, 3, 0)), false);
        List<FaceBlock> blocks = Brush
            .preview(new BlockPos(-17, 3, 0), 3, Footprint.CUBE, false, selection, (x, y, z) -> {
                if (y > 3) return Cell.AIR;
                return x == -15 ? Cell.UNAVAILABLE : Cell.FULL;
            });
        assertEquals(1, blocks.size());
        FaceBlock result = blocks.get(0);
        assertEquals(-16, result.position.x);
        assertTrue(result.exposes(1));
        assertFalse(result.exposes(5));
        assertEquals(1, Integer.bitCount(result.faces));
    }

    @Test
    public void partialNeighborsExposeFacesWithoutBecomingTargets() {
        List<FaceBlock> blocks = Brush
            .preview(new BlockPos(0, 64, 0), 3, Footprint.CUBE, false, new Selection(), (x, y, z) -> {
                if (x == 0 && y == 64 && z == 0) return Cell.FULL;
                if (x == 1 && y == 64 && z == 0) return Cell.NON_OCCLUDING;
                return Cell.UNSUPPORTED;
            });
        assertEquals(1, blocks.size());
        assertTrue(
            blocks.get(0)
                .exposes(5));
        assertEquals(1, Integer.bitCount(blocks.get(0).faces));
    }

    @Test
    public void evenSizeHasExactlyTheRequestedSideLength() {
        List<FaceBlock> blocks = Brush.preview(
            new BlockPos(-16, 3, 0),
            2,
            Footprint.CUBE,
            false,
            new Selection(),
            (x, y, z) -> y == 3 ? Cell.FULL : Cell.AIR);
        assertEquals(4, blocks.size());
        assertEquals(-17, blocks.get(0).position.x);
        assertEquals(-1, blocks.get(0).position.z);
        assertEquals(-16, blocks.get(3).position.x);
        assertEquals(0, blocks.get(3).position.z);
    }

    @Test
    public void sphereAndCylinderIncludeDifferentDepthsWithoutPaintingAir() {
        BlockPos center = new BlockPos(0, 64, 0);
        Selection selection = new Selection();
        Brush.ReadCells world = (x, y, z) -> y > center.y ? Cell.AIR : Cell.FULL;
        List<FaceBlock> surface = Brush.preview(center, 5, Footprint.SPHERE, false, selection, world);
        List<FaceBlock> sphere = Brush.preview(center, 5, Footprint.SPHERE, true, selection, world);
        List<FaceBlock> cylinder = Brush.preview(center, 5, Footprint.CYLINDER, true, selection, world);
        assertEquals(21, surface.size());
        assertEquals(51, sphere.size());
        assertEquals(63, cylinder.size());
        assertTrue(
            sphere.stream()
                .anyMatch(cell -> cell.position.y == 62 && cell.faces == 0));
        assertTrue(
            sphere.stream()
                .allMatch(cell -> cell.position.y <= 64));
    }

    @Test
    public void maximumCubeFitsAndMovingItOneBlockOnlyAddsOneLayer() {
        BlockPos center = new BlockPos(0, 64, 0);
        Selection selection = new Selection();
        Brush.ReadCells world = (x, y, z) -> Cell.FULL;
        List<FaceBlock> initial = Brush.preview(center, 50, Footprint.CUBE, true, selection, world);
        assertEquals(125000, initial.size());

        AtomicInteger reads = new AtomicInteger();
        List<FaceBlock> next = Brush
            .preview(new BlockPos(1, 64, 0), center, 50, Footprint.CUBE, true, selection, (x, y, z) -> {
                reads.incrementAndGet();
                return Cell.FULL;
            });
        assertEquals(2500, next.size());
        assertEquals(25, next.get(0).position.x);
        assertEquals(2500 * 7, reads.get());
    }

    @Test
    public void fullyBuriedBlocksStayOutAndSizeBoundsReads() {
        AtomicInteger reads = new AtomicInteger();
        int size = Brush.MAX_SIZE;
        List<FaceBlock> blocks = Brush
            .preview(new BlockPos(0, 64, 0), size, Footprint.CUBE, false, new Selection(), (x, y, z) -> {
                reads.incrementAndGet();
                return Cell.FULL;
            });
        assertTrue(blocks.isEmpty());
        assertEquals(size * size * size * 7, reads.get());
    }
}
