package com.worive.forma.client.viewport;

import java.util.Iterator;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.util.ForgeDirection;

import com.worive.forma.Forma;
import com.worive.forma.common.core.BlockPos;

/** Common block rendering and neutral surroundings for previews with no live tile entities. */
abstract class PreviewAccess implements IBlockAccess {

    /** Only skip known full cubes with vanilla face rules. Custom models still decide their own visibility. */
    static boolean simpleCube(Block block) {
        return block == Blocks.stone || block == Blocks.dirt
            || block == Blocks.grass
            || block == Blocks.sand
            || block == Blocks.gravel
            || block == Blocks.stonebrick
            || block == Blocks.planks
            || block == Blocks.cobblestone
            || block == Blocks.brick_block
            || block == Blocks.wool
            || block == Blocks.gold_block
            || block == Blocks.iron_block
            || block == Blocks.obsidian;
    }

    final boolean hiddenCube(Block block, int x, int y, int z) {
        if (!simpleCube(block) || block.getRenderType() != 0) return false;
        try {
            return getBlock(x - 1, y, z).isOpaqueCube() && getBlock(x + 1, y, z).isOpaqueCube()
                && getBlock(x, y - 1, z).isOpaqueCube()
                && getBlock(x, y + 1, z).isOpaqueCube()
                && getBlock(x, y, z - 1).isOpaqueCube()
                && getBlock(x, y, z + 1).isOpaqueCube();
        } catch (RuntimeException | LinkageError exception) {
            // A modded neighbor may require a live world. Use the normal renderer and its fallback below.
            return false;
        }
    }

    void renderBlock(RenderBlocks renderer, Block block, BlockPos pos) {
        renderer.renderBlockByRenderType(block, pos.x, pos.y, pos.z);
    }

    final void tessellate(List<BlockPos> modeled, List<BlockPos> outlines) {
        RenderBlocks renderer = new RenderBlocks(this);
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        try {
            Iterator<BlockPos> positions = modeled.iterator();
            while (positions.hasNext()) {
                BlockPos pos = positions.next();
                Block block = getBlock(pos.x, pos.y, pos.z);
                float minX = (float) block.getBlockBoundsMinX();
                float minY = (float) block.getBlockBoundsMinY();
                float minZ = (float) block.getBlockBoundsMinZ();
                float maxX = (float) block.getBlockBoundsMaxX();
                float maxY = (float) block.getBlockBoundsMaxY();
                float maxZ = (float) block.getBlockBoundsMaxZ();
                try {
                    renderBlock(renderer, block, pos);
                } catch (RuntimeException | LinkageError exception) {
                    Forma.LOG.debug("Could not render placement block {}", block, exception);
                    outlines.add(pos);
                    positions.remove();
                    mesh.draw();
                    mesh.startDrawingQuads();
                    renderer = new RenderBlocks(this);
                } finally {
                    block.setBlockBounds(minX, minY, minZ, maxX, maxY, maxZ);
                }
            }
        } finally {
            mesh.draw();
        }
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        return null;
    }

    @Override
    public int isBlockProvidingPowerTo(int x, int y, int z, int direction) {
        return 0;
    }

    @Override
    public boolean isAirBlock(int x, int y, int z) {
        return getBlock(x, y, z) == Blocks.air;
    }

    @Override
    public BiomeGenBase getBiomeGenForCoords(int x, int z) {
        return BiomeGenBase.plains;
    }

    @Override
    public int getHeight() {
        return 256;
    }

    @Override
    public boolean extendedLevelsInChunkCache() {
        return false;
    }

    @Override
    public boolean isSideSolid(int x, int y, int z, ForgeDirection side, boolean fallback) {
        return getBlock(x, y, z).isSideSolid(this, x, y, z, side);
    }

}
