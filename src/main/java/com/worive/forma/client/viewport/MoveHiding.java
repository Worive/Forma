package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.world.IBlockAccess;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/**
 * Hides the Move tool's source blocks, and the blocks a placement preview overwrites, from client rendering only;
 * the world and server keep them.
 */
public final class MoveHiding {

    // Read by chunk-meshing worker threads, so it is replaced as a whole, never mutated.
    private static volatile List<Cuboid> region = Collections.emptyList();
    private static long revision = -1;

    private record Replacements(Set<BlockPos> cells, Cuboid span) {}

    private static volatile Replacements replaced = new Replacements(Collections.emptySet(), null);

    private MoveHiding() {}

    public static boolean hides(IBlockAccess access, int x, int y, int z) {
        if (access instanceof PreviewAccess) return false;
        Replacements snapshot = replaced;
        if (snapshot.span != null && snapshot.span.contains(x, y, z) && snapshot.cells.contains(new BlockPos(x, y, z)))
            return true;
        List<Cuboid> boxes = region;
        for (Cuboid box : boxes) {
            if (box.contains(x, y, z)) return true;
        }
        return false;
    }

    /** Hides these boxes, rebuilding the affected chunks when the hidden region changes. */
    static void set(List<Cuboid> boxes, long selectionRevision) {
        if (boxes.isEmpty() && region.isEmpty() || selectionRevision == revision && !boxes.isEmpty()) return;
        List<Cuboid> old = region;
        region = boxes.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(boxes));
        revision = boxes.isEmpty() ? -1 : selectionRevision;
        rerender(old);
        rerender(region);
    }

    /** Publish the finished set and bounds together. Callers must never mutate the set after handing it off. */
    static void setReplaced(Set<BlockPos> cells) {
        Replacements old = replaced;
        if (cells == old.cells || cells.equals(old.cells)) return;
        Cuboid next = cells.isEmpty() ? null : span(cells);
        replaced = new Replacements(cells, next);
        if (old.span != null) rerender(Collections.singletonList(old.span));
        if (next != null) rerender(Collections.singletonList(next));
    }

    private static Cuboid span(Set<BlockPos> cells) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : cells) {
            minX = Math.min(minX, pos.x);
            minY = Math.min(minY, pos.y);
            minZ = Math.min(minZ, pos.z);
            maxX = Math.max(maxX, pos.x);
            maxY = Math.max(maxY, pos.y);
            maxZ = Math.max(maxZ, pos.z);
        }
        return new Cuboid(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
    }

    static void clear() {
        set(Collections.emptyList(), -1);
        setReplaced(Collections.emptySet());
    }

    private static void rerender(List<Cuboid> boxes) {
        Minecraft mc = Minecraft.getMinecraft();
        if (boxes.isEmpty() || mc.renderGlobal == null) return;
        Cuboid span = Cuboid.span(boxes);
        // One block of margin so neighbors re-cull the faces next to the hidden blocks.
        mc.renderGlobal.markBlockRangeForRenderUpdate(
            span.min.x - 1,
            span.min.y - 1,
            span.min.z - 1,
            span.max.x + 1,
            span.max.y + 1,
            span.max.z + 1);
    }
}
