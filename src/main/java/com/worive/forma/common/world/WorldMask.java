package com.worive.forma.common.world;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;

/** Tests a destination against the same world-backed mask rules in edits and previews. */
public final class WorldMask {

    private static final ForgeDirection[] FACES = ForgeDirection.VALID_DIRECTIONS;

    private WorldMask() {}

    /** Preview a loaded destination using the same rules as a pre-read server snapshot. */
    public static boolean allows(World world, BlockMask mask, BlockPos pos) {
        if (!accessible(world, pos.x, pos.y, pos.z)) return false;
        return mask == null || allows(
            mask,
            world,
            pos,
            world.getBlock(pos.x, pos.y, pos.z),
            world.getBlockMetadata(pos.x, pos.y, pos.z));
    }

    public static boolean allows(BlockMask mask, World world, BlockPos pos, Block block, int metadata) {
        if (mask == null) return true;
        return mask.allows(new BlockMask.Site() {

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
            public int y() {
                return pos.y;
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
                return accessible(world, x, y, z) && BlockMask.Entry.matchesAny(
                    entries,
                    Block.blockRegistry.getNameForObject(world.getBlock(x, y, z)),
                    world.getBlockMetadata(x, y, z));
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
