package com.worive.forma.client.viewport;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.opengl.GL11;

import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.world.WorldMask;

/** Builds a complete erase shell in small batches on the render thread, without a per-block object graph. */
final class RegionErasePreview {

    private static final class Section extends SelectionSection {

        final BitSet removed = new BitSet(4096);
        int list;

        Section(BlockPos origin) {
            super(origin);
        }
    }

    private final Map<BlockPos, Section> sections = new HashMap<>();
    private final Set<Section> scans = new LinkedHashSet<>();
    private final Set<Section> meshes = new LinkedHashSet<>();
    private final Set<BlockPos> columns = new LinkedHashSet<>();
    private World world;
    private long revision;
    private BlockVariant filter;
    private BlockMask mask;
    private long count;
    private BlockPos missing;

    String update(World source, long selectionRevision, List<Cuboid> boxes, BlockVariant variant, BlockMask rules) {
        if (world != source || revision != selectionRevision
            || !Objects.equals(filter, variant)
            || !Objects.equals(mask, rules)
            || missing != null && loaded(missing)) {
            close();
            world = source;
            revision = selectionRevision;
            filter = variant;
            mask = rules;
            index(boxes);
        }
        if (missing == null) {
            for (BlockPos column : columns) {
                if (!loaded(column)) {
                    missing = column;
                    break;
                }
            }
        }
        if (missing != null) return filter == null && mask == null ? "Unloaded chunks · Erase whole selection"
            : "Unloaded chunks · Erase matching blocks";

        // Resolve all neighbors before compiling any faces. Never publish a prefix of the selection.
        long deadline = System.nanoTime() + 4_000_000L;
        while (!scans.isEmpty() || !meshes.isEmpty()) {
            if (!scans.isEmpty()) scan(take(scans));
            else compile(take(meshes));
            if (System.nanoTime() >= deadline) break;
        }
        if (!scans.isEmpty()) return "Scanning erase region · " + progress(scans) + "%";
        if (!meshes.isEmpty()) return "Building erase highlight · " + progress(meshes) + "%";
        return count == 1 ? "1 block in preview" : count + " blocks in preview";
    }

    private int progress(Set<Section> remaining) {
        return (int) (100L * (sections.size() - remaining.size()) / sections.size());
    }

    private static Section take(Set<Section> pending) {
        Iterator<Section> iterator = pending.iterator();
        Section section = iterator.next();
        iterator.remove();
        return section;
    }

    private boolean loaded(BlockPos column) {
        return world.blockExists(column.x, 0, column.z) && !world.getChunkFromBlockCoords(column.x, column.z)
            .isEmpty();
    }

    private void index(List<Cuboid> boxes) {
        for (Cuboid box : boxes) {
            for (int x = box.min.x & ~15; x <= box.max.x; x += 16) {
                for (int z = box.min.z & ~15; z <= box.max.z; z += 16) {
                    BlockPos column = new BlockPos(x, 0, z);
                    if (columns.add(column) && !loaded(column)) {
                        missing = column;
                        return;
                    }
                    int top = Math.min(world.getHeight() - 1, box.max.y);
                    for (int y = Math.max(0, box.min.y) & ~15; y <= top; y += 16)
                        sections.computeIfAbsent(new BlockPos(x, y, z), Section::new)
                            .include(box);
                }
            }
        }
        scans.addAll(sections.values());
    }

    void changed(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (world == null || missing != null) return;
        // Surface and neighbor masks read adjacent blocks. A roof can affect the entire column below it.
        int bottom = mask != null && mask.sky() ? 0 : y0 - 1;
        for (int x = (x0 - 1) & ~15; x <= x1 + 1; x += 16) for (int z = (z0 - 1) & ~15; z <= z1 + 1; z += 16)
            for (int y = Math.max(0, bottom) & ~15; y <= Math.min(y1 + 1, world.getHeight() - 1); y += 16) {
                Section section = sections.get(new BlockPos(x, y, z));
                if (section != null) scans.add(section);
            }
    }

    private void scan(Section section) {
        BlockPos p = section.origin;
        BitSet next = new BitSet(4096);
        for (int i = section.mask.nextSetBit(0); i >= 0; i = section.mask.nextSetBit(i + 1)) {
            int x = p.x + (i & 15), y = p.y + (i >> 8), z = p.z + (i >> 4 & 15);
            Block block = world.getBlock(x, y, z);
            if (block == Blocks.air) continue;
            if (filter != null && (!filter.registry()
                .equals(Block.blockRegistry.getNameForObject(block))
                || filter.metadata() != world.getBlockMetadata(x, y, z))) continue;
            if (mask == null || WorldMask.allows(world, mask, new BlockPos(x, y, z))) next.set(i);
        }
        if (next.equals(section.removed)) return;
        count += next.cardinality() - section.removed.cardinality();
        section.removed.clear();
        section.removed.or(next);
        meshes.add(section);
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Section adjacent = sections
                .get(new BlockPos(p.x + side.offsetX * 16, p.y + side.offsetY * 16, p.z + side.offsetZ * 16));
            if (adjacent != null) meshes.add(adjacent);
        }
    }

    private boolean removed(Section current, int x, int y, int z) {
        BlockPos p = current.origin;
        Section section = (x & ~15) == p.x && (y & ~15) == p.y && (z & ~15) == p.z ? current
            : sections.get(new BlockPos(x & ~15, y & ~15, z & ~15));
        return section != null && section.removed.get(SelectionSection.index(x, y, z));
    }

    private void compile(Section section) {
        if (section.removed.isEmpty()) {
            if (section.list != 0) GL11.glDeleteLists(section.list, 1);
            section.list = 0;
            return;
        }
        if (section.list == 0) section.list = GL11.glGenLists(1);
        GL11.glNewList(section.list, GL11.GL_COMPILE);
        try {
            BlockPos p = section.origin;
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            for (int i = section.removed.nextSetBit(0); i >= 0; i = section.removed.nextSetBit(i + 1)) {
                int x = i & 15, y = i >> 8, z = i >> 4 & 15;
                for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                    if (!removed(section, p.x + x + side.offsetX, p.y + y + side.offsetY, p.z + z + side.offsetZ))
                        WorldViewport.eraseFace(mesh, x, y, z, side.ordinal());
                }
            }
            mesh.draw();
        } finally {
            GL11.glEndList();
        }
    }

    boolean ready() {
        return world != null && missing == null && scans.isEmpty() && meshes.isEmpty();
    }

    void draw(double x, double y, double z) {
        for (Section section : sections.values()) {
            if (section.list == 0) continue;
            BlockPos p = section.origin;
            GL11.glPushMatrix();
            GL11.glTranslated(p.x - x, p.y - y, p.z - z);
            GL11.glCallList(section.list);
            GL11.glPopMatrix();
        }
    }

    void close() {
        if (world == null) return;
        for (Section section : sections.values()) if (section.list != 0) GL11.glDeleteLists(section.list, 1);
        sections.clear();
        scans.clear();
        meshes.clear();
        columns.clear();
        missing = null;
        world = null;
        count = 0;
    }
}
