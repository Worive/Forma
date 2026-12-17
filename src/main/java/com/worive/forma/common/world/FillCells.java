package com.worive.forma.common.world;

import net.minecraft.block.Block;
import net.minecraft.world.World;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.SelectionBoundary;

/** Shared by fill previews and edits on loaded columns. */
public final class FillCells {

    private FillCells() {}

    public static boolean open(World world, BlockPos pos, Block block) {
        return open(world, pos.x, pos.y, pos.z, block);
    }

    private static boolean open(World world, int x, int y, int z, Block block) {
        return block.isAir(world, x, y, z) || block.getMaterial()
            .isLiquid();
    }

    public static int overlayY(World world, Cuboid box, BlockPos column) {
        int x = column.x, z = column.z;
        int y = SelectionBoundary.overlayY(box, cy -> !open(world, x, cy, z, world.getBlock(x, cy, z)));
        if (y < 0 || world.getBlock(x, y, z)
            .hasTileEntity(world.getBlockMetadata(x, y, z))) return -1;
        return y;
    }
}
