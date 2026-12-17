package com.worive.forma.common.world;

import java.util.List;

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
        if (!accessible(world, pos.x, pos.y, pos.z)) return false;
        return mask == null || allows(
            mask,
            world,
            pos,
            world.getBlock(pos.x, pos.y, pos.z),
            world.getBlockMetadata(pos.x, pos.y, pos.z),
            missingColumn);
    }

    public static boolean allows(BlockMask mask, World world, BlockPos pos, Block block, int metadata) {
        return allows(mask, world, pos, block, metadata, null);
    }

    private static boolean allows(BlockMask mask, World world, BlockPos pos, Block block, int metadata,
        Runnable missingColumn) {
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
                if (accessible(world, x, pos.y, z)) {
                    Chunk chunk = world.getChunkFromBlockCoords(x, z);
                    if (chunk != null && !chunk.isEmpty()) {
                        sampled = chunk;
                        return true;
                    }
                }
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
                    int x = pos.x + face.offsetX, y = pos.y + face.offsetY, z = pos.z + face.offsetZ;
                    if (!accessible(world, x, y, z)) continue;
                    Block neighbor = world.getBlock(x, y, z);
                    if (neighbor.isAir(world, x, y, z) || neighbor.getMaterial()
                        .isLiquid()) return true;
                }
                return false;
            }

            private boolean open(int dx, int dy, int dz) {
                int x = pos.x + dx, y = pos.y + dy, z = pos.z + dz;
                if (!accessible(world, x, y, z)) return false;
                Block neighbor = world.getBlock(x, y, z);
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

    private static boolean accessible(World world, int x, int y, int z) {
        return y >= 0 && y < world.getHeight()
            && x >= -30_000_000
            && x < 30_000_000
            && z >= -30_000_000
            && z < 30_000_000
            && world.blockExists(x, y, z);
    }
}
