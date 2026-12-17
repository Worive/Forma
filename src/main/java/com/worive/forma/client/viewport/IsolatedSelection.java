package com.worive.forma.client.viewport;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.lwjgl.opengl.GL11;

import com.worive.forma.client.editor.Cutaway;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

/** A selected-cell mask per occupied chunk section. Only dirty sections need to read world blocks. */
final class IsolatedSelection extends PreviewAccess {

    private final Map<BlockPos, Section> sections = new LinkedHashMap<>();
    private final ArrayDeque<Section> pending = new ArrayDeque<>();
    private final List<Section> translucent = new ArrayList<>();
    private World world;
    private long revision;
    private int layers;
    private boolean single;
    private int side;
    private Section current;
    // Valid only while compiling one section. Unselected and clipped cells are air, even inside solid terrain.
    private final Block[] local = new Block[4096];

    static final class Section extends SelectionSection {

        // A face on a section edge depends on the block just outside it.
        final Cuboid neighborhood;
        Cuboid visible;
        Cuboid compiled;
        int solidList;
        int translucentList;
        double depth;

        Section(BlockPos origin) {
            super(origin);
            neighborhood = new Cuboid(origin.add(new BlockPos(-1, -1, -1)), origin.add(new BlockPos(16, 16, 16)));
        }

        boolean update(Cutaway cut) {
            visible = cut.clip(neighborhood);
            if (visible == null) return false;
            if (visible.min.x > origin.x + 15 || visible.max.x < origin.x
                || visible.min.y > origin.y + 15
                || visible.max.y < origin.y
                || visible.min.z > origin.z + 15
                || visible.max.z < origin.z) {
                visible = null;
                return false;
            }
            return needsRebuild();
        }

        void release() {
            if (solidList != 0) GL11.glDeleteLists(solidList, 1);
            if (translucentList != 0) GL11.glDeleteLists(translucentList, 1);
            solidList = translucentList = 0;
        }

        boolean needsRebuild() {
            return visible != null
                && (compiled == null || !visible.min.equals(compiled.min) || !visible.max.equals(compiled.max));
        }

        boolean contains(int x, int y, int z) {
            return visible != null && visible.contains(x, y, z) && mask.get(index(x, y, z));
        }
    }

    private boolean selected(int x, int y, int z) {
        BlockPos p = current == null ? null : current.origin;
        Section section = p != null && (x & ~15) == p.x && (y & ~15) == p.y && (z & ~15) == p.z ? current
            : sections.get(new BlockPos(x & ~15, y & ~15, z & ~15));
        return section != null && section.contains(x, y, z);
    }

    /** Walk the displayed mask, tracing each visible block from outside so the cut face is pickable. */
    MovingObjectPosition trace(double x, double y, double z, Vec3 direction, double reach) {
        if (world == null) return null;
        double dx = direction.xCoord, dy = direction.yCoord, dz = direction.zCoord;
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z);
        double tx = crossing(i, x, dx), ty = crossing(j, y, dy), tz = crossing(k, z, dz);
        Vec3 start = Vec3.createVectorHelper(x, y, z);
        Vec3 end = start.addVector(dx * reach, dy * reach, dz * reach);
        while (true) {
            Block block = getBlock(i, j, k);
            if (block != Blocks.air && block.canCollideCheck(getBlockMetadata(i, j, k), true)) {
                MovingObjectPosition hit = block.collisionRayTrace(world, i, j, k, start, end);
                if (hit != null) return hit;
            }
            double next = Math.min(tx, Math.min(ty, tz));
            if (!Double.isFinite(next) || next > reach) return null;
            if (tx == next) {
                i += dx > 0 ? 1 : -1;
                tx += Math.abs(1 / dx);
            }
            if (ty == next) {
                j += dy > 0 ? 1 : -1;
                ty += Math.abs(1 / dy);
            }
            if (tz == next) {
                k += dz > 0 ? 1 : -1;
                tz += Math.abs(1 / dz);
            }
        }
    }

    private static double crossing(int cell, double origin, double direction) {
        return direction == 0 ? Double.POSITIVE_INFINITY : (cell + (direction > 0 ? 1 : 0) - origin) / direction;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        if (current != null) {
            BlockPos p = current.origin;
            if ((x & ~15) == p.x && (y & ~15) == p.y && (z & ~15) == p.z) return local[SelectionSection.index(x, y, z)];
        }
        return selected(x, y, z) ? world.getBlock(x, y, z) : Blocks.air;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return selected(x, y, z) ? world.getBlockMetadata(x, y, z) : 0;
    }

    @Override
    public int getLightBrightnessForSkyBlocks(int x, int y, int z, int minimumLight) {
        return 0xF000F0;
    }

    void changed(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (sections.isEmpty()) return;
        // A face can change one block beyond the update. Bound the work for both small edits and world reloads.
        int left = (x0 - 1) >> 4, right = (x1 + 1) >> 4;
        int bottom = Math.max(0, y0 - 1) >> 4, top = Math.min(255, y1 + 1) >> 4;
        int near = (z0 - 1) >> 4, far = (z1 + 1) >> 4;
        if ((long) (right - left + 1) * (far - near + 1) * (top - bottom + 1) <= sections.size()) {
            for (int x = left; x <= right; x++) for (int z = near; z <= far; z++)
                for (int y = bottom; y <= top; y++) invalidate(sections.get(new BlockPos(x << 4, y << 4, z << 4)));
        } else {
            for (Section section : sections.values()) {
                Cuboid box = section.neighborhood;
                if (x1 >= box.min.x && x0 <= box.max.x
                    && y1 >= box.min.y
                    && y0 <= box.max.y
                    && z1 >= box.min.z
                    && z0 <= box.max.z) invalidate(section);
            }
        }
    }

    private void invalidate(Section section) {
        if (section == null || section.compiled == null) return;
        if (section.visible != null && !section.needsRebuild()) pending.add(section);
        section.compiled = null;
    }

    boolean loading() {
        return !pending.isEmpty();
    }

    boolean draw(World source, Selection selection, Cutaway cut, WorldViewport.Frame frame) {
        boolean reset = world != source || revision != selection.revision();
        if (reset) {
            close();
            world = source;
            revision = selection.revision();
            for (Cuboid box : selection.disjointSnapshot()) {
                if (box.min.y < 0 || box.max.y >= world.getHeight()) return false;
                for (int sx = box.min.x & ~15; sx <= box.max.x; sx += 16)
                    for (int sz = box.min.z & ~15; sz <= box.max.z; sz += 16) {
                        for (int sy = box.max.y & ~15; sy >= (box.min.y & ~15); sy -= 16)
                            sections.computeIfAbsent(new BlockPos(sx, sy, sz), Section::new)
                                .include(box);
                    }
            }
        }
        if (reset || single != cut.single() || layers != cut.layers() || (single || layers > 0) && side != cut.side()) {
            single = cut.single();
            layers = cut.layers();
            side = cut.side();
            // Reconcile against the last compiled cut, even if the previous update was interrupted.
            pending.clear();
            for (Section section : sections.values()) if (section.update(cut)) pending.add(section);
        }
        // Always make progress, then yield between sections to keep camera input responsive.
        long deadline = System.nanoTime() + 4_000_000L;
        while (!pending.isEmpty()) {
            Section section = pending.remove();
            BlockPos p = section.origin;
            if (!loaded(p.x, p.z)) return false;
            compile(section);
            if (System.nanoTime() >= deadline) break;
        }
        translucent.clear();
        BlockPos previous = null;
        for (Section section : sections.values()) {
            if (section.visible == null) continue;
            BlockPos p = section.origin;
            if (previous == null || previous.x != p.x || previous.z != p.z) {
                if (!loaded(p.x, p.z)) return false;
                previous = p;
            }
            if (section.solidList != 0) drawList(section.solidList, p, frame);
            if (section.translucentList != 0) {
                // Eye-space Z increases toward the camera in both projections.
                section.depth = p.x * (double) frame.view.get(2) + p.y * (double) frame.view.get(6)
                    + p.z * (double) frame.view.get(10);
                translucent.add(section);
            }
        }
        if (!translucent.isEmpty()) {
            translucent.sort(Comparator.comparingDouble(section -> section.depth));
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0);
            GL11.glDepthMask(false);
            for (Section section : translucent) drawList(section.translucentList, section.origin, frame);
        }
        return true;
    }

    private static void drawList(int list, BlockPos p, WorldViewport.Frame frame) {
        GL11.glPushMatrix();
        GL11.glTranslated(p.x - frame.originX, p.y - frame.originY, p.z - frame.originZ);
        GL11.glCallList(list);
        GL11.glPopMatrix();
    }

    private boolean loaded(int x, int z) {
        return world.blockExists(x, 0, z) && !world.getChunkFromBlockCoords(x, z)
            .isEmpty();
    }

    private void compile(Section section) {
        BlockPos p = section.origin;
        Chunk chunk = world.getChunkFromBlockCoords(p.x, p.z);
        if (chunk.getAreLevelsEmpty(p.y, p.y + 15)) {
            section.release();
            section.compiled = section.visible;
            return;
        }
        Arrays.fill(local, Blocks.air);
        for (int i = section.mask.nextSetBit(0); i >= 0; i = section.mask.nextSetBit(i + 1)) {
            int x = i & 15, y = p.y + (i >> 8), z = i >> 4 & 15;
            if (section.visible.contains(p.x + x, y, p.z + z)) local[i] = chunk.getBlock(x, y, z);
        }
        current = section;
        try {
            compileModels(section);
        } finally {
            current = null;
        }
        section.compiled = section.visible;
    }

    private void compileModels(Section section) {
        BlockPos p = section.origin;
        List<BlockPos> solid = new ArrayList<>();
        List<BlockPos> blended = new ArrayList<>();
        List<BlockPos> fallback = new ArrayList<>();
        for (int i = section.mask.nextSetBit(0); i >= 0; i = section.mask.nextSetBit(i + 1)) {
            int x = p.x + (i & 15), y = p.y + (i >> 8), z = p.z + (i >> 4 & 15);
            Block block = local[i];
            if (block == Blocks.air || block.isAir(world, x, y, z) || hiddenCube(block, x, y, z)) continue;
            int type = block.getRenderType();
            BlockPos pos = new BlockPos(x, y, z);
            if (type < 0 || type > 41) fallback.add(pos);
            // Blend clear glass too. Thresholding mipmapped panes turns thin edges into opaque speckles.
            else if (block.getRenderBlockPass() == 1 || block.getMaterial() == Material.glass && !block.isOpaqueCube())
                blended.add(pos);
            else solid.add(pos);
        }
        section.solidList = compileList(section.solidList, p, solid, fallback);
        section.translucentList = compileList(section.translucentList, p, blended, new ArrayList<>());
    }

    private int compileList(int list, BlockPos p, List<BlockPos> models, List<BlockPos> fallback) {
        if (models.isEmpty() && fallback.isEmpty()) {
            if (list != 0) GL11.glDeleteLists(list, 1);
            return 0;
        }
        if (list == 0) list = GL11.glGenLists(1);
        GL11.glNewList(list, GL11.GL_COMPILE);
        Tessellator mesh = Tessellator.instance;
        mesh.setTranslation(-p.x, -p.y, -p.z);
        try {
            if (!models.isEmpty()) tessellate(models, fallback);
            if (!fallback.isEmpty()) {
                Map<Integer, Set<BlockPos>> cubes = new HashMap<>();
                for (BlockPos pos : fallback) {
                    int color = getBlock(pos.x, pos.y, pos.z)
                        .getMapColor(getBlockMetadata(pos.x, pos.y, pos.z)).colorValue;
                    cubes.computeIfAbsent(color, key -> new HashSet<>())
                        .add(pos);
                }
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                mesh.startDrawingQuads();
                cubes.forEach((color, cells) -> WorldViewport.shadeCells(mesh, cells, color, 1));
                mesh.draw();
                GL11.glEnable(GL11.GL_TEXTURE_2D);
            }
            return list;
        } finally {
            mesh.setTranslation(0, 0, 0);
            GL11.glEndList();
        }
    }

    void close() {
        if (world == null) return;
        for (Section section : sections.values()) {
            section.release();
        }
        translucent.clear();
        pending.clear();
        sections.clear();
        current = null;
        world = null;
    }
}
