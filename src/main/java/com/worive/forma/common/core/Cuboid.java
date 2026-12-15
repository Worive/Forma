package com.worive.forma.common.core;

import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

/** Inclusive block bounds. Coordinates and volumes fit within Minecraft's world limits. */
public final class Cuboid implements Iterable<BlockPos> {

    public final BlockPos cornerA;
    public final BlockPos cornerB;
    public final BlockPos min;
    public final BlockPos max;

    public Cuboid(BlockPos a, BlockPos b) {
        cornerA = a;
        cornerB = b;
        min = new BlockPos(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z));
        max = new BlockPos(Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z));
    }

    Cuboid(int x0, int y0, int z0, int x1, int y1, int z1) {
        min = cornerA = new BlockPos(x0, y0, z0);
        max = cornerB = new BlockPos(x1, y1, z1);
    }

    /** The smallest box containing every given box. */
    public static Cuboid span(List<Cuboid> selection) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Cuboid box : selection) {
            minX = Math.min(minX, box.min.x);
            minY = Math.min(minY, box.min.y);
            minZ = Math.min(minZ, box.min.z);
            maxX = Math.max(maxX, box.max.x);
            maxY = Math.max(maxY, box.max.y);
            maxZ = Math.max(maxZ, box.max.z);
        }
        return new Cuboid(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
    }

    public boolean contains(int x, int y, int z) {
        return x >= min.x && x <= max.x && y >= min.y && y <= max.y && z >= min.z && z <= max.z;
    }

    public Cuboid translated(BlockPos offset) {
        return new Cuboid(cornerA.add(offset), cornerB.add(offset));
    }

    /** Moves the faces that each component points at outward by its size: +x raises max.x, -x lowers min.x. */
    public Cuboid expanded(BlockPos by) {
        return new Cuboid(
            new BlockPos(min.x + Math.min(0, by.x), min.y + Math.min(0, by.y), min.z + Math.min(0, by.z)),
            new BlockPos(max.x + Math.max(0, by.x), max.y + Math.max(0, by.y), max.z + Math.max(0, by.z)));
    }

    /**
     * Like WorldEdit's contract: +x moves the min.x face toward +x and -x moves the max.x face toward -x, never past
     * the opposite face, so at least one layer remains.
     */
    public Cuboid contracted(BlockPos by) {
        int x0 = Math.min(max.x, min.x + Math.max(0, by.x));
        int y0 = Math.min(max.y, min.y + Math.max(0, by.y));
        int z0 = Math.min(max.z, min.z + Math.max(0, by.z));
        return new Cuboid(
            new BlockPos(x0, y0, z0),
            new BlockPos(
                Math.max(x0, max.x + Math.min(0, by.x)),
                Math.max(y0, max.y + Math.min(0, by.y)),
                Math.max(z0, max.z + Math.min(0, by.z))));
    }

    /** Contracts both ends of each axis, keeping one layer or the two central layers at minimum. */
    public Cuboid contracted(int amount) {
        int x = Math.min(amount, (max.x - min.x) / 2);
        int y = Math.min(amount, (max.y - min.y) / 2);
        int z = Math.min(amount, (max.z - min.z) / 2);
        return new Cuboid(new BlockPos(min.x + x, min.y + y, min.z + z), new BlockPos(max.x - x, max.y - y, max.z - z));
    }

    /** Grows the box outward to whole 16 × 16 chunk columns, keeping its height. */
    public Cuboid alignedToChunks() {
        return new Cuboid(new BlockPos(min.x & ~15, min.y, min.z & ~15), new BlockPos(max.x | 15, max.y, max.z | 15));
    }

    public Cuboid withHeight(int low, int high) {
        return new Cuboid(new BlockPos(min.x, low, min.z), new BlockPos(max.x, high, max.z));
    }

    public long volume() {
        return ((long) max.x - min.x + 1) * (max.y - min.y + 1) * (max.z - min.z + 1);
    }

    public String dimensions() {
        return (max.x - min.x + 1) + " × " + (max.y - min.y + 1) + " × " + (max.z - min.z + 1);
    }

    /** Visits every cell one chunk column at a time, so edits and previews walk boxes in the same order. */
    public Iterator<BlockPos> chunkOrder() {
        return chunkOrder(false);
    }

    /** The stable result of sorting chunkOrder by chunk X, chunk Z and descending height. */
    public Iterator<BlockPos> placementOrder() {
        return chunkOrder(true);
    }

    private Iterator<BlockPos> chunkOrder(boolean topDown) {
        Cuboid box = this;
        return new Iterator<>() {

            private int chunkX = box.min.x >> 4;
            private int chunkZ = box.min.z >> 4;
            private Iterator<BlockPos> cells = chunkCells();

            @Override
            public boolean hasNext() {
                return cells.hasNext() || chunkX < (box.max.x >> 4) || chunkZ < (box.max.z >> 4);
            }

            @Override
            public BlockPos next() {
                if (!cells.hasNext() && hasNext()) {
                    if (chunkZ < (box.max.z >> 4)) {
                        chunkZ++;
                    } else {
                        chunkZ = box.min.z >> 4;
                        chunkX++;
                    }
                    cells = chunkCells();
                }
                return cells.next();
            }

            private Iterator<BlockPos> chunkCells() {
                int x = chunkX << 4;
                int z = chunkZ << 4;
                Cuboid column = new Cuboid(
                    new BlockPos(Math.max(x, box.min.x), box.min.y, Math.max(z, box.min.z)),
                    new BlockPos(Math.min(x + 15, box.max.x), box.max.y, Math.min(z + 15, box.max.z)));
                return topDown ? column.layers() : column.iterator();
            }
        };
    }

    private Iterator<BlockPos> layers() {
        return new Iterator<>() {

            private int x = min.x, y = max.y, z = min.z;

            @Override
            public boolean hasNext() {
                return y >= min.y;
            }

            @Override
            public BlockPos next() {
                if (!hasNext()) throw new NoSuchElementException();
                BlockPos pos = new BlockPos(x, y, z);
                if (++z > max.z) {
                    z = min.z;
                    if (++x > max.x) {
                        x = min.x;
                        y--;
                    }
                }
                return pos;
            }
        };
    }

    /** Visits each block in X, Y, Z order, with Z changing fastest. */
    @Override
    public Iterator<BlockPos> iterator() {
        return new Iterator<>() {

            private int x = min.x;
            private int y = min.y;
            private int z = min.z;
            private boolean exhausted;

            @Override
            public boolean hasNext() {
                return !exhausted;
            }

            @Override
            public BlockPos next() {
                if (exhausted) throw new NoSuchElementException();
                BlockPos position = new BlockPos(x, y, z);
                if (z < max.z) {
                    z++;
                } else if (y < max.y) {
                    y++;
                    z = min.z;
                } else if (x < max.x) {
                    x++;
                    y = min.y;
                    z = min.z;
                } else {
                    exhausted = true;
                }
                return position;
            }
        };
    }

    /** The blocks in both boxes: this box when the other holds all of it, null when they do not overlap. */
    Cuboid intersection(Cuboid other) {
        int x0 = Math.max(min.x, other.min.x);
        int y0 = Math.max(min.y, other.min.y);
        int z0 = Math.max(min.z, other.min.z);
        int x1 = Math.min(max.x, other.max.x);
        int y1 = Math.min(max.y, other.max.y);
        int z1 = Math.min(max.z, other.max.z);
        if (x0 > x1 || y0 > y1 || z0 > z1) return null;
        if (x0 == min.x && y0 == min.y && z0 == min.z && x1 == max.x && y1 == max.y && z1 == max.z) return this;
        return new Cuboid(x0, y0, z0, x1, y1, z1);
    }

    /** Append up to six disjoint slabs covering this box minus the intersection. */
    void subtract(Cuboid other, List<Cuboid> remainder) {
        int x0 = Math.max(min.x, other.min.x);
        int y0 = Math.max(min.y, other.min.y);
        int z0 = Math.max(min.z, other.min.z);
        int x1 = Math.min(max.x, other.max.x);
        int y1 = Math.min(max.y, other.max.y);
        int z1 = Math.min(max.z, other.max.z);
        if (x0 > x1 || y0 > y1 || z0 > z1) {
            remainder.add(this);
            return;
        }

        if (min.x < x0) remainder.add(new Cuboid(min.x, min.y, min.z, x0 - 1, max.y, max.z));
        if (x1 < max.x) remainder.add(new Cuboid(x1 + 1, min.y, min.z, max.x, max.y, max.z));
        if (min.y < y0) remainder.add(new Cuboid(x0, min.y, min.z, x1, y0 - 1, max.z));
        if (y1 < max.y) remainder.add(new Cuboid(x0, y1 + 1, min.z, x1, max.y, max.z));
        if (min.z < z0) remainder.add(new Cuboid(x0, y0, min.z, x1, y1, z0 - 1));
        if (z1 < max.z) remainder.add(new Cuboid(x0, y0, z1 + 1, x1, y1, max.z));
    }
}
