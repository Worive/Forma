package com.worive.forma.common.world;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Terrain;

/** Read-only height brush planning shared by the hover ghost and the server's phased edit. */
public final class TerrainColumns {

    private TerrainColumns() {}

    /** Vanilla ticks can cover grass or spread it back onto ordinary dirt between edit phases. */
    public static boolean grassTransition(Block from, int before, Block to, int after) {
        return before == 0 && after == 0
            && (from == Blocks.grass && to == Blocks.dirt || from == Blocks.dirt && to == Blocks.grass);
    }

    public static boolean natural(Block block) {
        Material m = block.getMaterial();
        return m == Material.grass || m == Material.ground
            || m == Material.rock
            || m == Material.sand
            || m == Material.clay
            || m == Material.craftedSnow;
    }

    public static int surface(World world, Terrain.Area area, int column, boolean naturalOnly,
        Consumer<BlockPos> unloaded) {
        int x = area.x(column), z = area.z(column);
        int high = area.high(column);
        int bottom = Math.max(0, area.low(column));
        int top = Math.min(world.getHeight() - 1, high + 1);
        if (top < bottom) return Terrain.NONE;
        if (!world.blockExists(x, top, z)) {
            unloaded.accept(new BlockPos(x, top, z));
            return Terrain.NONE;
        }
        for (int y = top; y >= bottom; y--) {
            Block block = world.getBlock(x, y, z);
            if (block.getMaterial()
                .isLiquid()) continue;
            if (!block.isOpaqueCube() || naturalOnly && !natural(block)) continue;
            return y <= high && !block.hasTileEntity(world.getBlockMetadata(x, y, z)) ? y : Terrain.NONE;
        }
        return Terrain.NONE;
    }

    /** Emit each destination and its source. A null source clears the cell. */
    public static void reshape(World world, Terrain.Area area, int column, int height, int next, boolean naturalOnly,
        BiConsumer<BlockPos, BlockPos> change) {
        if (height == Terrain.NONE || next == height || next < 0 || next >= world.getHeight()) return;
        int x = area.x(column), z = area.z(column);
        Block top = world.getBlock(x, height, z);
        if (top == Blocks.air || top == Blocks.bedrock || top.hasTileEntity(world.getBlockMetadata(x, height, z)))
            return;
        // Never grow through a building or cut through a protected layer.
        for (int y = Math.min(height, next); y <= Math.max(height, next); y++) {
            if (y == height) continue;
            Block cell = world.getBlock(x, y, z);
            if (cell == Blocks.air) continue;
            if (cell.hasTileEntity(world.getBlockMetadata(x, y, z)) || cell == Blocks.bedrock
                || next < height && cell.getMaterial()
                    .isLiquid()
                || naturalOnly && cell.isOpaqueCube() && !natural(cell)) return;
        }
        BlockPos source = new BlockPos(x, height, z);
        for (int y = height + 1; y <= next; y++) change.accept(new BlockPos(x, y, z), source);
        for (int y = next + 1; y <= height; y++) change.accept(new BlockPos(x, y, z), null);
        if (next < height && world.getBlock(x, next, z)
            .isOpaqueCube()) change.accept(new BlockPos(x, next, z), source);
    }
}
