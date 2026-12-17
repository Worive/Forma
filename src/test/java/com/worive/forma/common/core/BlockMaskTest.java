package com.worive.forma.common.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class BlockMaskTest {

    private static final BlockMask.Entry GRASS = new BlockMask.Entry(new BlockVariant("minecraft:grass", 0), true);
    private static final BlockMask.Entry WATER = new BlockMask.Entry(new BlockVariant("minecraft:water", 0), true);

    /** A stone block at y 10 with grass below and water to the east. */
    private static BlockMask.Site site(boolean sky) {
        return terrain(sky, 0, 0, true, new BlockPos(1, 0, 0));
    }

    private static BlockMask.Site terrain(boolean sky, int ground, int step, boolean loaded, BlockPos water) {
        return new BlockMask.Site() {

            @Override
            public String registry() {
                return "minecraft:stone";
            }

            @Override
            public int metadata() {
                return 0;
            }

            @Override
            public boolean air() {
                return false;
            }

            @Override
            public boolean solid() {
                return ground >= 0;
            }

            @Override
            public boolean loaded(int dx, int dz) {
                return loaded || dx != -1;
            }

            @Override
            public boolean solid(int dx, int dy, int dz) {
                return dy <= ground + (dz == -1 ? step : 0);
            }

            @Override
            public BlockPos position() {
                return new BlockPos(0, 10, 0);
            }

            @Override
            public boolean openTop() {
                return true;
            }

            @Override
            public boolean openSide() {
                return false;
            }

            @Override
            public boolean device() {
                return false;
            }

            @Override
            public boolean exposed() {
                return true;
            }

            @Override
            public boolean sky() {
                return sky;
            }

            @Override
            public boolean neighbor(int dx, int dy, int dz, List<BlockMask.Entry> entries) {
                String registry = water.equals(new BlockPos(dx, dy, dz)) ? "minecraft:water"
                    : dy == -1 ? "minecraft:grass" : "minecraft:air";
                return BlockMask.Entry.matchesAny(entries, registry, 0);
            }
        };
    }

    private static BlockMask filter(BlockMask.Slope slope, BlockMask.Proximity proximity) {
        return new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            BlockMask.Face.ANY,
            false,
            slope,
            proximity);
    }

    @Test
    public void reservedBoxesAreInclusiveAndLeaveTheGapEditable() {
        var left = new BlockMask.Reserved(new BlockPos(-2, 10, 0), new BlockPos(-1, 10, 0));
        var right = new BlockMask.Reserved(new BlockPos(1, 10, 0), new BlockPos(2, 10, 0));
        var edge = new BlockMask.Reserved(new BlockPos(-2, 9, -1), new BlockPos(0, 10, 0));
        assertTrue(reserved(List.of(left, right)).allows(site(false)));
        assertFalse(reserved(List.of(edge)).allows(site(false)));
        assertThrows(
            IllegalArgumentException.class,
            () -> reserved(java.util.Collections.nCopies(BlockMask.MAX_RESERVED + 1, edge)));
        assertThrows(
            IllegalArgumentException.class,
            () -> new BlockMask.Reserved(new BlockPos(0, 0, 0), new BlockPos(65536, 0, 0)));
    }

    private static BlockMask reserved(List<BlockMask.Reserved> boxes) {
        return new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            BlockMask.Face.ANY,
            false,
            BlockMask.Slope.ANY,
            null,
            boxes);
    }

    @Test
    public void slopeUsesLocalGroundAndLargestCardinalStepInBothDirections() {
        BlockMask flat = filter(BlockMask.Slope.FLAT, null);
        BlockMask step = filter(BlockMask.Slope.STEP, null);
        BlockMask steep = filter(BlockMask.Slope.STEEP, null);
        BlockPos water = new BlockPos(5, 0, 0);
        assertTrue(flat.active());
        for (int ground : new int[] { 0, -1 }) {
            assertTrue(flat.allows(terrain(false, ground, 0, true, water)));
            for (int sign : new int[] { -1, 1 }) {
                BlockMask.Site stair = terrain(false, ground, sign, true, water);
                assertFalse(flat.allows(stair));
                assertTrue(step.allows(stair));
                assertFalse(steep.allows(stair));
                BlockMask.Site cliff = terrain(false, ground, sign * 2, true, water);
                assertFalse(step.allows(cliff));
                assertTrue(steep.allows(cliff));
            }
        }
        assertFalse(flat.allows(terrain(false, 1, 0, true, water)));
        assertFalse(flat.allows(terrain(false, -2, 0, true, water)));
        assertFalse(flat.allows(terrain(false, 0, 0, false, water)));
    }

    @Test
    public void proximityIncludesCenterAndSphereBoundaryAndProtectsUnknownColumns() {
        BlockMask avoid = filter(BlockMask.Slope.ANY, new BlockMask.Proximity(List.of(WATER), 3, true));
        BlockMask near = filter(BlockMask.Slope.ANY, new BlockMask.Proximity(List.of(WATER), 3, false));
        assertTrue(avoid.active());
        for (BlockPos water : List.of(new BlockPos(2, 2, -1), new BlockPos(0, -3, 0))) {
            BlockMask.Site edge = terrain(false, 0, 0, true, water);
            assertFalse(avoid.allows(edge));
            assertTrue(near.allows(edge));
        }
        BlockPos outside = new BlockPos(2, 2, 2);
        assertTrue(avoid.allows(terrain(false, 0, 0, true, outside)));
        assertFalse(near.allows(terrain(false, 0, 0, true, outside)));
        assertFalse(avoid.allows(terrain(false, 0, 0, false, outside)));
        var stone = new BlockMask.Entry(new BlockVariant("minecraft:stone", 0), false);
        assertFalse(filter(BlockMask.Slope.ANY, new BlockMask.Proximity(List.of(stone), 1, true)).allows(site(true)));
        assertThrows(IllegalArgumentException.class, () -> new BlockMask.Proximity(List.of(WATER), 4, true));
    }

    @Test
    public void matchingAnyNeighborCannotOverrideAProtectedRadius() {
        var avoidWater = new BlockMask.Proximity(List.of(WATER), 2, true);
        BlockMask mask = new BlockMask(
            true,
            List.of(GRASS),
            false,
            false,
            false,
            null,
            null,
            List.of(WATER),
            List.of(GRASS),
            List.of(),
            false,
            true,
            BlockMask.Face.ANY,
            false,
            BlockMask.Slope.FLAT,
            avoidWater);
        assertFalse(mask.allows(site(true)));
        assertTrue(mask.allows(terrain(true, 0, 0, true, new BlockPos(3, 0, 0))));
    }

    private static BlockMask neighbors(List<BlockMask.Entry> above, List<BlockMask.Entry> below,
        List<BlockMask.Entry> touching, boolean sky) {
        return new BlockMask(false, List.of(), false, false, false, null, null, above, below, touching, sky);
    }

    @Test
    public void anyNeighborStillRequiresSkyAndDestinationFilters() {
        BlockMask either = new BlockMask(
            false,
            List.of(),
            false,
            true,
            false,
            10,
            11,
            List.of(GRASS),
            List.of(),
            List.of(WATER),
            true,
            true);
        assertTrue(either.allows(site(true)));
        assertFalse(either.allows(site(false)));
        assertFalse(
            new BlockMask(
                true,
                List.of(),
                false,
                true,
                false,
                10,
                11,
                List.of(GRASS),
                List.of(),
                List.of(WATER),
                true,
                true).allows(site(true)));
        assertFalse(
            new BlockMask(
                false,
                List.of(),
                false,
                true,
                false,
                10,
                11,
                List.of(GRASS),
                List.of(WATER),
                List.of(),
                true,
                true).allows(site(true)));
    }

    @Test
    public void neighborAndSkyRulesMustAllHold() {
        assertTrue(neighbors(List.of(), List.of(GRASS), List.of(), false).allows(site(false)));
        assertFalse(neighbors(List.of(GRASS), List.of(), List.of(), false).allows(site(false)));
        assertTrue(neighbors(List.of(), List.of(), List.of(WATER), false).allows(site(false)));
        assertFalse(neighbors(List.of(), List.of(GRASS), List.of(), true).allows(site(false)));
        assertTrue(neighbors(List.of(), List.of(GRASS), List.of(WATER), true).allows(site(true)));
    }

    @Test
    public void heightLimitsApplyBeforeTheBlockList() {
        assertTrue(new BlockMask(false, List.of(), false, true, false, null, null).allows(site(false)));
        assertFalse(new BlockMask(false, List.of(), false, true, false, null, 9).allows(site(false)));
    }
}
