package com.worive.forma.common.world;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;

/** Tests a destination against the same world-backed mask rules in edits and previews. */
public final class WorldMask {

    private static final ForgeDirection[] FACES = ForgeDirection.VALID_DIRECTIONS;

    private WorldMask() {}

    /** Preview a loaded destination using the same rules as a pre-read server snapshot. */
    public static boolean allows(World world, BlockMask mask, BlockPos pos) {
        return allows(world, mask, pos, null);
    }

    /** Reports incomplete neighborhood samples so a preview can avoid claiming an exact count. */
    public static boolean allows(World world, BlockMask mask, BlockPos pos, Runnable missingColumn) {
        return preview(world, mask, pos, missingColumn, null);
    }

    /** Reuse only within one synchronous batch. A new frame must see chunk and block changes. */
    public static Predicate<BlockPos> batch(World world, BlockMask mask, Runnable missingColumn) {
        ProximitySamples samples = mask != null && mask.proximity() != null ? new ProximitySamples() : null;
        return pos -> preview(world, mask, pos, missingColumn, samples);
    }

    private static boolean preview(World world, BlockMask mask, BlockPos pos, Runnable missingColumn,
        ProximitySamples samples) {
        Chunk chunk = loadedChunk(world, pos.x, pos.y, pos.z);
        if (chunk == null) {
            if (missingColumn != null) missingColumn.run();
            return false;
        }
        return mask == null || allows(
            mask,
            world,
            pos,
            chunk.getBlock(pos.x & 15, pos.y, pos.z & 15),
            chunk.getBlockMetadata(pos.x & 15, pos.y, pos.z & 15),
            missingColumn,
            samples);
    }

    public static boolean allows(BlockMask mask, World world, BlockPos pos, Block block, int metadata) {
        return allows(mask, world, pos, block, metadata, null, null);
    }

    private static boolean allows(BlockMask mask, World world, BlockPos pos, Block block, int metadata,
        Runnable missingColumn, ProximitySamples samples) {
        if (mask == null) return true;
        return mask.allows(new BlockMask.Site() {

            // Reuse a loaded chunk across the many samples in one spherical search.
            private Chunk sampled;

            @Override
            public String registry() {
                return Block.blockRegistry.getNameForObject(block);
            }

            @Override
            public int metadata() {
                return metadata;
            }

            @Override
            public boolean air() {
                return block.isAir(world, pos.x, pos.y, pos.z);
            }

            @Override
            public boolean solid() {
                return block.getMaterial()
                    .isSolid();
            }

            @Override
            public boolean loaded(int dx, int dz) {
                int x = pos.x + dx, z = pos.z + dz;
                if (sampled != null && sampled.xPosition == x >> 4 && sampled.zPosition == z >> 4) return true;
                sampled = loadedChunk(world, x, pos.y, z);
                if (sampled != null) return true;
                if (missingColumn != null) missingColumn.run();
                return false;
            }

            @Override
            public boolean solid(int dx, int dy, int dz) {
                int y = pos.y + dy;
                return y >= 0 && y < world.getHeight()
                    && loaded(dx, dz)
                    && sampled.getBlock((pos.x + dx) & 15, y, (pos.z + dz) & 15)
                        .getMaterial()
                        .isSolid();
            }

            @Override
            public BlockPos position() {
                return pos;
            }

            @Override
            public boolean exposed() {
                for (ForgeDirection face : FACES) {
                    if (open(face.offsetX, face.offsetY, face.offsetZ)) return true;
                }
                return false;
            }

            private boolean open(int dx, int dy, int dz) {
                int x = pos.x + dx, y = pos.y + dy, z = pos.z + dz;
                if (y < 0 || y >= world.getHeight() || !loaded(dx, dz)) return false;
                Block neighbor = sampled.getBlock(x & 15, y, z & 15);
                return neighbor.isAir(world, x, y, z) || neighbor.getMaterial()
                    .isLiquid();
            }

            @Override
            public boolean openTop() {
                return open(0, 1, 0);
            }

            @Override
            public boolean openSide() {
                return open(1, 0, 0) || open(-1, 0, 0) || open(0, 0, 1) || open(0, 0, -1);
            }

            @Override
            public boolean device() {
                return block.hasTileEntity(metadata) || "gregtech:gt.blockmachines".equals(registry());
            }

            @Override
            public boolean sky() {
                return world.canBlockSeeTheSky(pos.x, pos.y + 1, pos.z);
            }

            @Override
            public boolean proximityColumn(int dx, int dz, int height, List<BlockMask.Entry> entries) {
                if (samples == null) return BlockMask.Site.super.proximityColumn(dx, dz, height, entries);
                return samples.matches(this, dx, dz, height, entries);
            }

            @Override
            public boolean neighbor(int dx, int dy, int dz, List<BlockMask.Entry> entries) {
                int x = pos.x + dx, y = pos.y + dy, z = pos.z + dz;
                if (y < 0 || y >= world.getHeight() || !loaded(dx, dz)) return false;
                return BlockMask.Entry.matchesAny(
                    entries,
                    Block.blockRegistry.getNameForObject(sampled.getBlock(x & 15, y, z & 15)),
                    sampled.getBlockMetadata(x & 15, y, z & 15));
            }
        });
    }

    private static Chunk loadedChunk(World world, int x, int y, int z) {
        if (!accessible(world, x, y, z)) return null;
        Chunk chunk = world.getChunkFromBlockCoords(x, z);
        return chunk == null || chunk.isEmpty() ? null : chunk;
    }

    private static boolean accessible(World world, int x, int y, int z) {
        return y >= 0 && y < world.getHeight()
            && x >= -30_000_000
            && x < 30_000_000
            && z >= -30_000_000
            && z < 30_000_000
            && world.blockExists(x, y, z);
    }
}
