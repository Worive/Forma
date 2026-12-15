package com.worive.forma.common.world;

import net.minecraft.block.Block;
import net.minecraft.block.BlockGlass;
import net.minecraft.block.BlockIce;
import net.minecraft.block.BlockStainedGlass;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import com.worive.forma.common.core.Brush.Cell;
import com.worive.forma.common.core.Brush.ReadCells;

/** Classifies brush targets using only chunks already present on either side. */
public final class PaintSurface implements ReadCells {

    private final World world;

    public PaintSurface(World world) {
        this.world = world;
    }

    @Override
    public Cell at(int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()) return Cell.AIR;
        if (!world.blockExists(x, y, z)) return Cell.UNAVAILABLE;
        Chunk chunk = world.getChunkFromBlockCoords(x, z);
        if (chunk.isEmpty()) return Cell.UNAVAILABLE;
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (block == Blocks.air) return Cell.AIR;
        if (block.hasTileEntity(chunk.getBlockMetadata(x & 15, y, z & 15))) {
            return block.isOpaqueCube() ? Cell.UNSUPPORTED : Cell.NON_OCCLUDING;
        }
        if (block.isOpaqueCube()) return Cell.FULL;
        if (block instanceof BlockGlass || block instanceof BlockStainedGlass || block instanceof BlockIce) {
            return Cell.TRANSPARENT_FULL;
        }
        return Cell.NON_OCCLUDING;
    }
}
