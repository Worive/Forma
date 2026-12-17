package com.worive.forma.common.world;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class ProximitySamplesTest {

    private static final List<BlockMask.Entry> RAIL = List
        .of(new BlockMask.Entry(new BlockVariant("minecraft:rail", 0), true));

    private static BlockMask mask(int radius, boolean avoid) {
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
            new BlockMask.Proximity(RAIL, radius, avoid));
    }

    private static class Site implements BlockMask.Site {

        BlockPos pos;
        BlockPos rail;
        int reads;
        ProximitySamples samples;

        public BlockPos position() {
            return pos;
        }

        public String registry() {
            return pos.equals(rail) ? "minecraft:rail" : "minecraft:air";
        }

        public int metadata() {
            return 0;
        }

        public boolean loaded(int x, int z) {
            return true;
        }

        public boolean air() {
            throw new AssertionError();
        }

        public boolean solid() {
            throw new AssertionError();
        }

        public boolean solid(int x, int y, int z) {
            throw new AssertionError();
        }

        public boolean exposed() {
            throw new AssertionError();
        }

        public boolean openTop() {
            throw new AssertionError();
        }

        public boolean openSide() {
            throw new AssertionError();
        }

        public boolean device() {
            throw new AssertionError();
        }

        public boolean sky() {
            throw new AssertionError();
        }

        @Override
        public boolean neighbor(int x, int y, int z, List<BlockMask.Entry> entries) {
            reads++;
            return rail != null && pos.x + x == rail.x && pos.y + y == rail.y && pos.z + z == rail.z;
        }

        @Override
        public boolean proximityColumn(int x, int z, int height, List<BlockMask.Entry> entries) {
            return samples == null ? BlockMask.Site.super.proximityColumn(x, z, height, entries)
                : samples.matches(this, x, z, height, entries);
        }
    }

    @Test
    public void cachedAndDirectSearchAgreeAtSectionEdgesAndAfterEviction() {
        Site direct = new Site(), cached = new Site();
        direct.rail = cached.rail = new BlockPos(-16, 64, -1);
        for (int radius = 1; radius <= 3; radius++) for (boolean avoid : new boolean[] { true, false }) {
            BlockMask mask = mask(radius, avoid);
            cached.samples = new ProximitySamples();
            for (int z : new int[] { -1, 4095, -1 }) {
                for (BlockPos pos : new Cuboid(new BlockPos(-20, 60, z - 4), new BlockPos(-12, 68, z + 4))) {
                    direct.pos = cached.pos = pos;
                    assertEquals(mask.allows(direct), mask.allows(cached));
                }
            }
        }
    }

    @Test
    public void avoidRailReadsAtMostTheExpandedBoxOnTheAuditVolume() {
        Site site = new Site();
        site.samples = new ProximitySamples();
        BlockMask mask = mask(3, true);
        for (BlockPos pos : new Cuboid(new BlockPos(0, 64, 0), new BlockPos(31, 127, 31))) {
            site.pos = pos;
            assertTrue(mask.allows(site));
        }
        assertTrue("Neighbor reads: " + site.reads, site.reads <= 38 * 70 * 38);
    }
}
