package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.IChunkProvider;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.world.WorldMask;

public class MaskDependencyTest {

    private static BlockMask rules(BlockMask.Face face, boolean surface, boolean touching) {
        BlockMask.Entry stone = new BlockMask.Entry(new BlockVariant("minecraft:stone", 0), true);
        return new BlockMask(
            false,
            List.of(),
            false,
            false,
            surface,
            null,
            null,
            List.of(),
            List.of(),
            touching ? List.of(stone) : List.of(),
            false,
            false,
            face,
            false);
    }

    private static int reach(BlockMask.Face face, boolean surface, boolean touching) {
        return RegionErasePreview.horizontalReach(rules(face, surface, touching));
    }

    private static class Seam extends World {

        int missing;
        final Block rock = new Block(Material.rock) {};

        Seam() {
            super(
                null,
                "Seam",
                null,
                new WorldSettings(0, WorldSettings.GameType.CREATIVE, false, false, WorldType.DEFAULT),
                null);
        }

        public boolean blockExists(int x, int y, int z) {
            return true;
        }

        public int getHeight() {
            return 256;
        }

        protected IChunkProvider createChunkProvider() {
            return null;
        }

        protected int func_152379_p() {
            return 0;
        }

        public Entity getEntityByID(int id) {
            return null;
        }

        @Override
        public Chunk getChunkFromBlockCoords(int x, int z) {
            if ((x >> 4) == missing) return new EmptyChunk(this, x >> 4, z >> 4);
            return new Chunk(this, x >> 4, z >> 4) {

                public Block getBlock(int x, int y, int z) {
                    return rock;
                }

                public int getBlockMetadata(int x, int y, int z) {
                    return 0;
                }
            };
        }
    }

    @Test
    public void missingDestinationOrFaceIsNeverAir() {
        Seam world = new Seam();
        for (int x : new int[] { 15, 16 }) {
            BlockPos pos = new BlockPos(x, 62, 7);
            world.missing = x >> 4;
            List<Cuboid> boxes = List.of(new Cuboid(pos, pos));
            BlockMask air = new BlockMask(false, List.of(), true, false, false, null, null);
            boolean[] unavailable = { false };
            assertFalse(
                WorldMask.batch(world, air, () -> unavailable[0] = true)
                    .test(pos));
            assertTrue(unavailable[0]);
            TargetPreview preview = new TargetPreview(world, air, true);
            BuildRequest.Material dirt = new BuildRequest.Material(new BlockVariant("minecraft:dirt", 0), "Dirt");
            assertEquals(
                0,
                preview.read(new BuildRequest.Fill(boxes, dirt))
                    .size());
            assertTrue(preview.unloaded);
            assertFalse(preview.exact());
            world.missing = 1 - world.missing;
            for (BlockMask rule : List.of(
                rules(BlockMask.Face.SIDE, false, false),
                rules(BlockMask.Face.ANY, true, false),
                rules(BlockMask.Face.ANY, false, true))) {
                boolean[] missing = { false };
                assertFalse(WorldMask.allows(world, rule, pos, () -> missing[0] = true));
                assertTrue(missing[0]);
                RegionErasePreview erase = new RegionErasePreview();
                assertTrue(
                    erase.update(world, 1, boxes, null, rule)
                        .startsWith("Unloaded chunks"));
                assertFalse(erase.ready());
            }
        }
    }

    @Test
    public void eraseTracksAllHorizontalRulesButTopAloneNeedsNoAdjacentChunk() {
        assertEquals(0, reach(BlockMask.Face.TOP, false, false));
        assertEquals(1, reach(BlockMask.Face.SIDE, false, false));
        assertEquals(1, reach(BlockMask.Face.RIM, false, false));
        assertEquals(1, reach(BlockMask.Face.ANY, true, false));
        assertEquals(1, reach(BlockMask.Face.ANY, false, true));
    }
}
