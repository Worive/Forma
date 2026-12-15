package com.worive.forma.common.core;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

/** Finds exposed cells across the entire selection, including across adjoining boxes. */
public final class SelectionBoundary implements Iterable<BlockPos> {

    private final Set<BlockPos> selected = new HashSet<>();
    private final boolean includeVertical;

    public SelectionBoundary(List<Cuboid> boxes, boolean includeVertical) {
        this(includeVertical);
        for (Cuboid box : boxes) {
            for (BlockPos pos : box) add(pos);
        }
    }

    public SelectionBoundary(boolean includeVertical) {
        this.includeVertical = includeVertical;
    }

    public void add(BlockPos pos) {
        selected.add(pos);
    }

    public boolean contains(BlockPos pos) {
        return selected.contains(pos);
    }

    public boolean isEmpty() {
        return selected.isEmpty();
    }

    public static Cuboid inset(Cuboid box, int thickness) {
        BlockPos min = new BlockPos(box.min.x + thickness, box.min.y + thickness, box.min.z + thickness);
        BlockPos max = new BlockPos(box.max.x - thickness, box.max.y - thickness, box.max.z - thickness);
        return min.x > max.x || min.y > max.y || min.z > max.z ? null : new Cuboid(min, max);
    }

    /** Check only outside the current box, where an adjoining selection box can cover a face. */
    public static boolean exposed(List<Cuboid> selection, Cuboid box, BlockPos pos, boolean includeVertical) {
        int x = pos.x;
        int y = pos.y;
        int z = pos.z;
        return x == box.min.x && !contains(selection, x - 1, y, z)
            || x == box.max.x && !contains(selection, x + 1, y, z)
            || z == box.min.z && !contains(selection, x, y, z - 1)
            || z == box.max.z && !contains(selection, x, y, z + 1)
            || includeVertical && (y == box.min.y && !contains(selection, x, y - 1, z)
                || y == box.max.y && !contains(selection, x, y + 1, z));
    }

    /**
     * Whether a cell of {@code box} lies on the selection's top ({@code dy} = 1) or bottom ({@code dy} = −1) layer,
     * where no adjoining box covers it.
     */
    public static boolean exposedVertically(List<Cuboid> selection, Cuboid box, BlockPos pos, int dy) {
        return pos.y == (dy > 0 ? box.max.y : box.min.y) && !contains(selection, pos.x, pos.y + dy, pos.z);
    }

    /** The middle cell of each axis of a box, or the middle two when its span is even, like {@code //center}. */
    public static Cuboid center(Cuboid box) {
        return new Cuboid(
            new BlockPos(box.min.x + box.max.x >> 1, box.min.y + box.max.y >> 1, box.min.z + box.max.z >> 1),
            new BlockPos(
                box.min.x + box.max.x + 1 >> 1,
                box.min.y + box.max.y + 1 >> 1,
                box.min.z + box.max.z + 1 >> 1));
    }

    /**
     * The Y that Overlay fills in one box column: just above the highest solid cell, or -1 when the column has none
     * or the cell above would leave the box.
     */
    public static int overlayY(Cuboid box, IntPredicate solid) {
        for (int y = box.max.y; y >= box.min.y; y--) {
            if (solid.test(y)) return y < box.max.y ? y + 1 : -1;
        }
        return -1;
    }

    /** The square of half-width {@code radius} around a target, over the {@code height} layers above or below it. */
    public static Cuboid column(BlockPos target, int radius, int height, boolean above) {
        return new Cuboid(
            new BlockPos(target.x - radius, above ? target.y + 1 : target.y - height, target.z - radius),
            new BlockPos(target.x + radius, above ? target.y + height : target.y - 1, target.z + radius));
    }

    private static boolean contains(List<Cuboid> boxes, int x, int y, int z) {
        for (Cuboid box : boxes) {
            if (box.contains(x, y, z)) return true;
        }
        return false;
    }

    @Override
    public Iterator<BlockPos> iterator() {
        return selected.iterator();
    }

    public boolean exposed(BlockPos pos) {
        return exposed(selected, pos, includeVertical);
    }

    /** Keeps cells at least the requested number of layers from all exposed faces. */
    public Set<BlockPos> interior(int shellThickness) {
        Set<BlockPos> remaining = new HashSet<>(selected);
        for (int layer = 0; layer < shellThickness && !remaining.isEmpty(); layer++) {
            Set<BlockPos> next = new HashSet<>();
            for (BlockPos pos : remaining) {
                if (!exposed(remaining, pos, true)) next.add(pos);
            }
            remaining = next;
        }
        return remaining;
    }

    private static boolean exposed(Set<BlockPos> selected, BlockPos pos, boolean includeVertical) {
        int x = pos.x;
        int y = pos.y;
        int z = pos.z;
        return !selected.contains(new BlockPos(x - 1, y, z)) || !selected.contains(new BlockPos(x + 1, y, z))
            || !selected.contains(new BlockPos(x, y, z - 1))
            || !selected.contains(new BlockPos(x, y, z + 1))
            || includeVertical
                && (!selected.contains(new BlockPos(x, y - 1, z)) || !selected.contains(new BlockPos(x, y + 1, z)));
    }
}
