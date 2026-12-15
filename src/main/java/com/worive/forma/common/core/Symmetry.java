package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reflects whole cells through the center of a region, including planes between cells. */
public record Symmetry(BlockPos sums, int axes) {

    public static final Symmetry OFF = new Symmetry(null, 0);
    public static final int X = 1;
    public static final int Y = 2;
    public static final int Z = 4;
    static final int VARIANTS = 8;
    private static final int WORLD_EDGE = 30_000_000;

    public Symmetry {
        if (axes < 0 || axes >= VARIANTS || axes != 0 && sums == null) {
            throw new IllegalArgumentException("Invalid mirror planes");
        }
    }

    public boolean active() {
        return axes != 0;
    }

    public Symmetry centered(Cuboid region) {
        return new Symmetry(region.min.add(region.max), axes == 0 ? X : axes);
    }

    public Symmetry toggle(int axis) {
        return new Symmetry(sums, axes ^ axis);
    }

    public boolean mirrors(int axis) {
        return (axes & axis) != 0;
    }

    public boolean variant(int planes) {
        return (planes & ~axes) == 0;
    }

    public BlockPos reflect(BlockPos pos, int planes) {
        return new BlockPos(x(pos.x, planes), y(pos.y, planes), z(pos.z, planes));
    }

    int x(int x, int planes) {
        return (planes & X) == 0 ? x : sums.x - x;
    }

    int y(int y, int planes) {
        return (planes & Y) == 0 ? y : sums.y - y;
    }

    int z(int z, int planes) {
        return (planes & Z) == 0 ? z : sums.z - z;
    }

    /** Returns the deduplicated and clipped cells, or null when their count exceeds the edit limit. */
    public List<BlockPos> blocks(List<BlockPos> source, Selection selection, int worldHeight, int limit) {
        Map<BlockPos, BlockPos> cells = new LinkedHashMap<>();
        for (BlockPos cell : source) cells.put(cell, cell);
        Map<BlockPos, BlockPos> result = cells(cells, selection, worldHeight, limit);
        return result == null ? null : new ArrayList<>(result.keySet());
    }

    /** Reflects each cell with its value, keeping the first value that lands on a cell, or null past the limit. */
    public <T> Map<BlockPos, T> cells(Map<BlockPos, T> source, Selection selection, int worldHeight, int limit) {
        Map<BlockPos, T> result = new LinkedHashMap<>();
        for (int planes = 0; planes < VARIANTS; planes++) {
            if (!variant(planes)) continue;
            for (Map.Entry<BlockPos, T> entry : source.entrySet()) {
                BlockPos cell = entry.getKey();
                int x = x(cell.x, planes);
                int y = y(cell.y, planes);
                int z = z(cell.z, planes);
                if (y < 0 || y >= worldHeight
                    || x < -WORLD_EDGE
                    || x >= WORLD_EDGE
                    || z < -WORLD_EDGE
                    || z >= WORLD_EDGE
                    || !selection.allows(x, y, z)) continue;
                result.putIfAbsent(planes == 0 ? cell : new BlockPos(x, y, z), entry.getValue());
                if (result.size() > limit) return null;
            }
        }
        return result;
    }
}
