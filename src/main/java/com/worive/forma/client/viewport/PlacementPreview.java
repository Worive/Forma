package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.block.Block;
import net.minecraft.block.BlockPane;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** Gives the block renderer the copied states and their neighbors without writing to the client world. */
final class PlacementPreview extends PreviewAccess {

    final BlockClipboard clipboard;
    final TargetPreview.SolidFill fill;
    private final PreviewBlock uniform;
    final List<BlockPos> outlines = new ArrayList<>();
    private final PreviewSections grid;
    private final PreviewBlock[] dense;
    private final Map<BlockPos, PreviewBlock> sparse = new HashMap<>();
    private final Mesh[] meshes;
    private final boolean cubes;
    private final boolean solid;
    private final List<PartPreview> parts;
    private final boolean coversTerrain;

    /** A brush sliding over uniform ground can move the same unlit mesh to a new anchor. */
    BlockClipboard matchingBrush(Map<BlockPos, BlockVariant> cells, BlockPos from) {
        if (light != null || clipboard == null || clipboard.cells.size() != cells.size()) return null;
        for (BlockClipboard.Cell cell : clipboard.cells) {
            if (!cell.block.equals(cells.get(from.add(cell.offset)))) return null;
        }
        return clipboard;
    }

    boolean coversTerrain() {
        return coversTerrain && outlines.isEmpty();
    }

    private static final class Mesh {

        final List<BlockPos> modeled = new ArrayList<>();
        int list;
    }

    private final World light;
    private final BlockPos lightOrigin;

    PlacementPreview(TargetPreview.SolidFill fill) {
        this.fill = fill;
        clipboard = null;
        light = null;
        lightOrigin = null;
        parts = null;
        dense = null;
        uniform = PreviewBlock.resolve(fill.block());
        cubes = solid = coversTerrain = true;
        int width = fill.max().x - fill.min().x + 1;
        int height = fill.max().y - fill.min().y + 1;
        int depth = fill.max().z - fill.min().z + 1;
        grid = new PreviewSections(width, height, depth);
        meshes = new Mesh[] { new Mesh() };
        shell(meshes[0].modeled, width, height, depth);
    }

    static void shell(List<BlockPos> positions, int width, int height, int depth) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                boolean edge = x == 0 || x == width - 1 || y == 0 || y == height - 1;
                int step = edge ? 1 : Math.max(1, depth - 1);
                for (int z = 0; z < depth; z += step) positions.add(new BlockPos(x, y, z));
            }
        }
    }

    PlacementPreview(BlockClipboard clipboard) {
        this(clipboard, null, null, null);
    }

    /** Lights the blocks from {@code light} as if they stood at {@code lightOrigin}, instead of full bright. */
    PlacementPreview(BlockClipboard clipboard, World light, BlockPos lightOrigin) {
        this(clipboard, light, lightOrigin, null);
    }

    /** Transfers reusable lists from the previous unlit preview. The caller closes the remainder. */
    PlacementPreview(BlockClipboard clipboard, World light, BlockPos lightOrigin, PlacementPreview previous) {
        this(clipboard, light, lightOrigin, previous, null);
    }

    PlacementPreview(BlockClipboard clipboard, World light, BlockPos lightOrigin, PlacementPreview previous,
        List<PartPreview> parts) {
        fill = null;
        uniform = null;
        this.parts = parts;
        this.clipboard = clipboard;
        this.light = light;
        this.lightOrigin = lightOrigin;
        grid = PreviewSections.dense(clipboard.extent, clipboard.cells.size());
        dense = grid == null ? null : new PreviewBlock[grid.volume];
        // Keep a single ordered mesh for translucent, world-lit, custom and very thin or sparse previews.
        boolean simple = light == null && grid != null;
        Map<BlockVariant, PreviewBlock> palette = new HashMap<>();
        for (BlockClipboard.Cell cell : clipboard.cells) {
            PreviewBlock state = palette.computeIfAbsent(cell.block, PreviewBlock::resolve);
            BlockPos p = cell.offset;
            int index = grid == null ? -1 : grid.index(p.x, p.y, p.z);
            if (index < 0) {
                simple = false;
                sparse.put(p, state);
            } else {
                if (dense[index] != null) simple = false;
                dense[index] = state;
            }
            if (!state.simple) simple = false;
        }
        boolean split = simple && grid.count > 1 && grid.count <= 128;
        cubes = simple && palette.values()
            .stream()
            .allMatch(state -> state.block.isOpaqueCube());
        solid = cubes && clipboard.cells.size() == grid.volume;
        // In Recolor, glass must blend over the finished opaque geometry, including the microblocks.
        coversTerrain = parts == null || palette.values()
            .stream()
            .allMatch(PreviewBlock::opaque);
        boolean glass = parts != null && palette.values()
            .stream()
            .anyMatch(PreviewBlock::translucent);
        meshes = new Mesh[split ? grid.count : glass ? 2 : 1];
        for (int i = 0; i < meshes.length; i++) meshes[i] = new Mesh();
        if (split && previous != null
            && previous.fill == null
            && previous.parts == null
            && previous.meshes.length == meshes.length
            && previous.outlines.isEmpty()
            && clipboard.extent.equals(previous.clipboard.extent)) reuse(previous);
        for (BlockClipboard.Cell cell : clipboard.cells) {
            BlockPos p = cell.offset;
            if (solid && grid.interior(p)) continue;
            PreviewBlock state = at(p.x, p.y, p.z);
            Mesh mesh = meshes[split ? grid.section(p.x, p.y, p.z) : glass && state.translucent() ? 1 : 0];
            if (mesh.list != 0) continue;
            if (!state.modeled && !(parts != null && state.atlasCube())) outlines.add(p);
            else if (solid || !hiddenCube(state.block, p.x, p.y, p.z)) mesh.modeled.add(p);
        }
    }

    @Override
    void renderBlock(RenderBlocks renderer, Block block, BlockPos p) {
        // Outside the clipboard every ambient-occlusion sample is full-bright air. Keep vanilla face, texture
        // and shading rules, but skip sampling those planes. Interior gaps and tinted blocks take the usual path.
        if (parts != null && !at(p.x, p.y, p.z).modeled) {
            renderer.setRenderBounds(0, 0, 0, 1, 1, 1);
            PartPreview.faces(renderer, this, p, block, getBlockMetadata(p.x, p.y, p.z));
        } else if (cubes && block != Blocks.grass
            && (solid || grid.onlyOuterFaces(dense, p))
            && block.colorMultiplier(this, p.x, p.y, p.z) == 0xFFFFFF) {
                renderer.setRenderBoundsFromBlock(block);
                renderer.renderStandardBlockWithColorMultiplier(block, p.x, p.y, p.z, 1, 1, 1);
            } else super.renderBlock(renderer, block, p);
    }

    private void reuse(PlacementPreview previous) {
        BitSet dirty = new BitSet(meshes.length);
        for (int i = 0; i < dense.length; i++) {
            if (!Objects.equals(dense[i], previous.dense[i])) grid.invalidate(dirty, i);
        }
        for (int i = 0; i < meshes.length; i++) {
            if (!dirty.get(i)) {
                meshes[i].list = previous.meshes[i].list;
                previous.meshes[i].list = 0;
            }
        }
    }

    private PreviewBlock at(int x, int y, int z) {
        int i = grid == null ? -1 : grid.index(x, y, z);
        if (i >= 0) return uniform != null ? uniform : dense[i];
        return sparse.isEmpty() ? null : sparse.get(new BlockPos(x, y, z));
    }

    void draw() {
        for (Mesh mesh : meshes) {
            if (mesh.list == 0) {
                boolean drawParts = mesh == meshes[0] && parts != null && !parts.isEmpty();
                if (mesh.modeled.isEmpty() && !drawParts) continue;
                mesh.list = GL11.glGenLists(1);
                GL11.glNewList(mesh.list, GL11.GL_COMPILE);
                try {
                    if (!mesh.modeled.isEmpty()) tessellate(mesh.modeled, outlines);
                    if (drawParts) {
                        RenderBlocks renderer = new RenderBlocks(this);
                        Tessellator.instance.startDrawingQuads();
                        try {
                            for (PartPreview part : parts) part.draw(renderer, this, lightOrigin);
                        } finally {
                            Tessellator.instance.draw();
                        }
                    }
                } finally {
                    GL11.glEndList();
                }
            }
            GL11.glCallList(mesh.list);
        }
    }

    /** The block's map color for a cell that is drawn as a plain cube, or -1 when the block is unknown. */
    int mapColor(BlockPos offset) {
        PreviewBlock state = at(offset.x, offset.y, offset.z);
        return state == null || state.block == null ? -1 : state.block.getMapColor(state.metadata).colorValue;
    }

    boolean coversTerrain(int x, int y, int z) {
        PreviewBlock state = at(x, y, z);
        return state != null && state.opaque();
    }

    boolean lit() {
        return light != null;
    }

    void close() {
        for (Mesh mesh : meshes) {
            if (mesh.list != 0) GL11.glDeleteLists(mesh.list, 1);
            mesh.list = 0;
        }
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        PreviewBlock state = at(x, y, z);
        return state == null || state.block == null ? Blocks.air : state.block;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        PreviewBlock state = at(x, y, z);
        return state == null || state.block == null ? 0 : state.metadata;
    }

    @Override
    public int getLightBrightnessForSkyBlocks(int x, int y, int z, int minimumLight) {
        if (light == null) return 0xF000F0;
        int wx = lightOrigin.x + x, wy = lightOrigin.y + y, wz = lightOrigin.z + z;
        // Faces that rested against solid blocks would read the zero light inside them, so look upward for open
        // air instead. This approximates light with a fixed reach through the moved shape.
        for (int up = 0; up < 8 && wy + up < light.getHeight(); up++) {
            if (!light.getBlock(wx, wy + up, wz)
                .isOpaqueCube()) return light.getLightBrightnessForSkyBlocks(wx, wy + up, wz, minimumLight);
        }
        return 0xF000F0;
    }

    private record PreviewBlock(Block block, int metadata, boolean modeled, boolean simple) {

        boolean opaque() {
            return block != null && block.isOpaqueCube() && !translucent();
        }

        boolean translucent() {
            return block != null && block.getRenderBlockPass() == 1;
        }

        boolean atlasCube() {
            return block != null
                && (block.isOpaqueCube() || block.getMaterial() == Material.glass && !(block instanceof BlockPane));
        }

        static PreviewBlock resolve(BlockVariant variant) {
            Block block = Block.getBlockFromName(variant.registry());
            int type = block == null ? -1 : block.getRenderType();
            return new PreviewBlock(block, variant.metadata(), type >= 0 && type <= 41, type == 0 && simpleCube(block));
        }
    }
}
