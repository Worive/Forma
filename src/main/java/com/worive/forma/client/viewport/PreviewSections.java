package com.worive.forma.client.viewport;

import java.util.BitSet;

import com.worive.forma.common.core.BlockPos;

/** Local, zero-based clipboard coordinates. Flat storage is reserved for reasonably dense previews. */
final class PreviewSections {

    private final int width, height, depth;
    private final int columns, rows;
    final int volume;
    final int count;

    static PreviewSections dense(BlockPos extent, int cells) {
        long limit = Math.min(524288L, 4L * cells);
        if (extent.x < 0 || extent.y < 0 || extent.z < 0 || extent.x + 1L > limit / (extent.y + 1L) / (extent.z + 1L))
            return null;
        return new PreviewSections(extent.x + 1, extent.y + 1, extent.z + 1);
    }

    private PreviewSections(int width, int height, int depth) {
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
