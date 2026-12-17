package com.worive.forma.common.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class BlockMaskTest {

    private static final BlockMask.Entry GRASS = new BlockMask.Entry(new BlockVariant("minecraft:grass", 0), true);
    private static final BlockMask.Entry WATER = new BlockMask.Entry(new BlockVariant("minecraft:water", 0), true);

    /** A stone block at y 10 with grass below and water to the east. */
    private static BlockMask.Site site(boolean sky) {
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
                return true;
            }

            @Override
            public int y() {
                return 10;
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
                String registry = dy == -1 ? "minecraft:grass" : dx == 1 ? "minecraft:water" : "minecraft:air";
                return BlockMask.Entry.matchesAny(entries, registry, 0);
            }
        };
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
