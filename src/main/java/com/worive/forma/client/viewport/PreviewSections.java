package com.worive.forma.client.viewport;

import java.util.BitSet;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Local, zero-based preview coordinates. Only allocate flat block arrays for reasonably dense previews. */
final class PreviewSections {

    private final int width, height, depth;
    private final int columns, rows;
    final int volume;
    final int count;

    static PreviewSections dense(BlockPos extent, int cells) {
        return bounded(extent, Math.min(524288L, 4L * cells));
    }

    static PreviewSections bounded(BlockPos extent, long limit) {
        if (extent.x < 0 || extent.y < 0 || extent.z < 0 || extent.x + 1L > limit / (extent.y + 1L) / (extent.z + 1L))
            return null;
        return new PreviewSections(extent.x + 1, extent.y + 1, extent.z + 1);
    }

    PreviewSections(int width, int height, int depth) {
        this.width = width;
        this.height = height;
        this.depth = depth;
        volume = width * height * depth;
        columns = (width + 15) >> 4;
        rows = (depth + 15) >> 4;
        count = columns * rows * ((height + 15) >> 4);
    }

    int index(int x, int y, int z) {
        if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth) return -1;
        return (y * depth + z) * width + x;
    }

    BlockPos position(int index, BlockPos origin) {
        int row = index / width;
        return new BlockPos(origin.x + index % width, origin.y + row / depth, origin.z + row % depth);
    }

    /** Union the part of a box inside this grid. Full rows and layers are contiguous in X, Z, Y order. */
    void include(BitSet bits, Cuboid box, BlockPos origin) {
        int x0 = Math.max(0, box.min.x - origin.x), x1 = Math.min(width, box.max.x - origin.x + 1);
        int y0 = Math.max(0, box.min.y - origin.y), y1 = Math.min(height, box.max.y - origin.y + 1);
        int z0 = Math.max(0, box.min.z - origin.z), z1 = Math.min(depth, box.max.z - origin.z + 1);
        if (x0 >= x1 || y0 >= y1 || z0 >= z1) return;
        if (x1 - x0 == width && z1 - z0 == depth) {
            bits.set(y0 * depth * width, y1 * depth * width);
            return;
        }
        for (int y = y0; y < y1; y++) {
            int start = (y * depth + z0) * width;
            int end = (y * depth + z1) * width;
            if (x1 - x0 == width) bits.set(start, end);
            else for (int row = start; row < end; row += width) bits.set(row + x0, row + x1);
        }
    }

    void exclude(BitSet bits, BlockPos p) {
        int i = index(p.x, p.y, p.z);
        if (i >= 0) bits.clear(i);
    }

    boolean interior(BlockPos p) {
        return p.x > 0 && p.x + 1 < width && p.y > 0 && p.y + 1 < height && p.z > 0 && p.z + 1 < depth;
    }

    /** For opaque cubes, a missing neighbor inside the grid exposes a face that may need ambient occlusion. */
    boolean onlyOuterFaces(Object[] cells, BlockPos p) {
        int i = index(p.x, p.y, p.z);
        int layer = width * depth;
        return (p.x == 0 || cells[i - 1] != null) && (p.x + 1 == width || cells[i + 1] != null)
            && (p.z == 0 || cells[i - width] != null)
            && (p.z + 1 == depth || cells[i + width] != null)
            && (p.y == 0 || cells[i - layer] != null)
            && (p.y + 1 == height || cells[i + layer] != null);
    }

    int section(int x, int y, int z) {
        return ((y >> 4) * rows + (z >> 4)) * columns + (x >> 4);
    }

    /** Face visibility and ambient occlusion sample a one-block border, including diagonals. */
    void invalidate(BitSet dirty, int index) {
        int x = index % width, z = index / width % depth, y = index / width / depth;
        for (int sy = Math.max(0, y - 1) & ~15; sy <= y + 1 && sy < height; sy += 16)
            for (int sz = Math.max(0, z - 1) & ~15; sz <= z + 1 && sz < depth; sz += 16)
                for (int sx = Math.max(0, x - 1) & ~15; sx <= x + 1 && sx < width; sx += 16)
                    dirty.set(section(sx, sy, sz));
    }
}
