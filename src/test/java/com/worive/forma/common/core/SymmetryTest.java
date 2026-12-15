package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.core.Brush.Cell;
import com.worive.forma.common.core.Brush.FaceBlock;
import com.worive.forma.common.core.Brush.Footprint;

public class SymmetryTest {

    @Test
    public void mirrorsAcrossEvenSelectionCenterAndClipsOnlyTheResult() {
        BlockPos a = new BlockPos(-2, 4, 17);
        BlockPos b = new BlockPos(-1, 4, 17);
        Symmetry symmetry = Symmetry.OFF.centered(new Cuboid(a, b));
        Selection selection = new Selection();
        selection.commit(new Cuboid(a, a), false);
        assertEquals(List.of(a), symmetry.blocks(List.of(b), selection, 256, 1));
        assertNull(symmetry.blocks(List.of(b), new Selection(), 256, 1));
        assertEquals(List.of(b, a), symmetry.blocks(List.of(b, a), new Selection(), 256, 2));
    }

    @Test
    public void enabledAxesProduceAllCombinationsAndDeduplicateTheCenter() {
        BlockPos center = new BlockPos(2, 4, 16);
        BlockPos point = new BlockPos(3, 5, 16);
        Symmetry symmetry = Symmetry.OFF.centered(new Cuboid(center, center))
            .toggle(Symmetry.Y);
        List<BlockPos> blocks = symmetry.blocks(List.of(point, center), new Selection(), 16, 5);
        assertEquals(
            Set.of(point, center, new BlockPos(1, 5, 16), new BlockPos(3, 3, 16), new BlockPos(1, 3, 16)),
            Set.copyOf(blocks));
        assertEquals(5, blocks.size());
    }

    @Test
    public void mirroredBrushReflectsTheEvenFootprintAndTestsDestinationExposure() {
        Symmetry symmetry = Symmetry.OFF.centered(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(0, 0, 0)));
        List<FaceBlock> blocks = Brush.preview(
            new BlockPos(3, 4, 3),
            null,
            2,
            Footprint.CUBE,
            false,
            new Selection(),
            (x, y, z) -> y > 4 ? Cell.AIR : x == 3 || x == -2 ? Cell.FULL : Cell.UNAVAILABLE,
            symmetry,
            16);
        assertEquals(
            Set.of(new BlockPos(3, 4, 2), new BlockPos(3, 4, 3), new BlockPos(-2, 4, 2), new BlockPos(-2, 4, 3)),
            blocks.stream()
                .map(block -> block.position)
                .collect(java.util.stream.Collectors.toSet()));
    }
}
