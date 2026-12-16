package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Dimensions are measured along the world axes. Flat types ignore the configured height and occupy one XZ layer. */
public record Shape(Type type, Fill fill, Anchor anchor, int width, int height, int depth, int bays) {

    public static final int MAX_SIZE = 100;
    public static final int MAX_BAYS = 12;
    public static final int MAX_BLOCKS = MAX_SIZE * MAX_SIZE * MAX_SIZE;
    static final int[][] NEIGHBORS = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };

    public enum Type {

        BOX,
        ELLIPSOID,
        CYLINDER,
        PYRAMID,
        ARCH,
        ARCADE,
        WINDOW_WALL,
        DOOR_WALL,
        SPIRAL,
        SWITCHBACK,
        GABLE,
        HIP,
        BARREL,
        SHED,
        RECTANGLE,
        ELLIPSE;

        public boolean isFlat() {
            return this == RECTANGLE || this == ELLIPSE;
        }

        public boolean roof() {
            return this == GABLE || this == HIP || this == BARREL || this == SHED;
        }

        public boolean wall() {
            return this == WINDOW_WALL || this == DOOR_WALL;
        }

        public boolean staircase() {
            return this == SPIRAL || this == SWITCHBACK;
        }

        public boolean architectural() {
            return arched() || wall() || roof() || staircase();
        }

        public boolean repeated() {
            return this == ARCADE || wall();
        }

        public boolean arched() {
            return this == ARCH || this == ARCADE;
        }
    }

    public enum Fill {
        SOLID,
        SIDE_WALLS,
        HOLLOW
    }

    public enum Anchor {
        BASE_CENTER,
        CENTER,
        MIN_CORNER
    }

    public record Surface(BlockPos position, int faces) {

        public boolean exposes(int side) {
            return (faces & 1 << side) != 0;
        }
    }

    public record Preview(int count, List<Surface> surface) {}

    public Shape(Type type, Fill fill, Anchor anchor, int width, int height, int depth) {
        this(type, fill, anchor, width, height, depth, type == Type.ARCADE ? 3 : 1);
    }

    public Shape {
        if (!sizeValid(width) || !sizeValid(height) || !sizeValid(depth)) {
            throw new IllegalArgumentException("Shape dimensions must be 1–" + MAX_SIZE);
        }
        if (fill == Fill.SIDE_WALLS && type != Type.BOX) {
            throw new IllegalArgumentException("Side walls require a box");
        }
        if (bays < (type == Type.ARCADE ? 2 : 1) || bays > (type.repeated() ? MAX_BAYS : 1))
            throw new IllegalArgumentException("Invalid bay count");
        if (type.staircase() && (width < 3 || depth < 3 || height < 2))
            throw new IllegalArgumentException("Stairs need at least a 3 × 3 footprint and two levels");
        if (type.wall() && (height < 3 || width < wallWidth(bays)))
            throw new IllegalArgumentException("Each opening needs a lintel and a pier on each side");
        if (type.arched() && (height < 3 || width < minimumWidth(bays)))
            throw new IllegalArgumentException("Each arch needs two piers and a three-block opening");
        if (type.roof() && (width < roofMinimum(type, 0) || depth < roofMinimum(type, 2)))
            throw new IllegalArgumentException("Roof needs room for its eaves and ridge");
    }

    /** Local X, Y and Z limits shared by dimension fields and rotated resize handles. */
    public int minimumSize(int axis) {
        if (type.arched() || type.wall()) return axis == 0 ? spanWidth(bays) : axis == 1 ? 3 : 1;
        if (type.staircase()) return axis == 1 ? 2 : 3;
        if (type.roof()) return roofMinimum(type, axis);
        return 1;
    }

    private static int roofMinimum(Type type, int axis) {
        if (axis == 0) return type == Type.SHED ? 2 : 3;
        return axis == 2 && type == Type.HIP ? 3 : 1;
    }

    public static int minimumWidth(int bays) {
        return bays * 4 + 1;
    }

    private static int wallWidth(int count) {
        return count * 2 + 1;
    }

    private int spanWidth(int count) {
        return type.wall() ? wallWidth(count) : minimumWidth(count);
    }

    public Shape withBays(int count) {
        return new Shape(type, fill, anchor, Math.max(width, spanWidth(count)), height, depth, count);
    }

    public static boolean sizeValid(int size) {
        return size >= 1 && size <= MAX_SIZE;
    }

    private BlockPos minimum(BlockPos point) {
        return new BlockPos(
            anchor == Anchor.MIN_CORNER ? point.x : point.x - width / 2,
            anchor == Anchor.CENTER ? point.y - layers() / 2 : point.y,
            anchor == Anchor.MIN_CORNER ? point.z : point.z - depth / 2);
    }

    public Cuboid bounds(BlockPos point) {
        BlockPos min = minimum(point);
        return new Cuboid(min, new BlockPos(min.x + width - 1, min.y + layers() - 1, min.z + depth - 1));
    }

    public Preview preview(BlockPos point, Selection selection, int worldHeight) {
        int layers = layers();
        BlockPos min = minimum(point);
        boolean[] occupied = new boolean[width * layers * depth];
        int count = forEachOccupied(min, selection, worldHeight, (x, y, z) -> occupied[index(x, y, z)] = true);

        List<Surface> surface = new ArrayList<>();
        for (int y = 0; y < layers; y++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    if (!occupied[index(x, y, z)]) continue;
                    int faces = 0;
                    for (int side = 0; side < NEIGHBORS.length; side++) {
                        int[] offset = NEIGHBORS[side];
                        int nx = x + offset[0];
                        int ny = y + offset[1];
                        int nz = z + offset[2];
                        if (!inBounds(nx, ny, nz) || !occupied[index(nx, ny, nz)]) faces |= 1 << side;
                    }
                    if (faces != 0) surface.add(new Surface(new BlockPos(min.x + x, min.y + y, min.z + z), faces));
                }
            }
        }
        return new Preview(count, Collections.unmodifiableList(surface));
    }

    /** Count a full section without allocating its blocks or surface. */
    public int blockCount() {
        return forEachOccupied(new BlockPos(0, 0, 0), null, 0, (x, y, z) -> {});
    }

    /** Returns all occupied world cells, including interior cells, after selection and height clipping. */
    public List<BlockPos> blocks(BlockPos point, Selection selection, int worldHeight) {
        BlockPos min = minimum(point);
        List<BlockPos> blocks = new ArrayList<>();
        forEachOccupied(
            min,
            selection,
            worldHeight,
            (x, y, z) -> blocks.add(new BlockPos(min.x + x, min.y + y, min.z + z)));
        return blocks;
    }

    /** Gathers all cells before clipping for a reflected placement. */
    public List<BlockPos> blocks(BlockPos point) {
        return blocks(point, null, 0);
    }

    /** Preview for sparse placements, such as a path or a shape copied across a mirror plane. */
    public static Preview previewCells(List<BlockPos> blocks) {
        Set<BlockPos> occupied = new HashSet<>(blocks);
        List<Surface> surface = new ArrayList<>();
        for (BlockPos cell : blocks) {
            int faces = faces(cell, occupied);
            if (faces != 0) surface.add(new Surface(cell, faces));
        }
        return new Preview(blocks.size(), List.copyOf(surface));
    }

    static int faces(BlockPos cell, Set<BlockPos> occupied) {
        int faces = 0;
        for (int side = 0; side < NEIGHBORS.length; side++) {
            int[] offset = NEIGHBORS[side];
            if (!occupied.contains(new BlockPos(cell.x + offset[0], cell.y + offset[1], cell.z + offset[2]))) {
                faces |= 1 << side;
            }
        }
        return faces;
    }

    private int forEachOccupied(BlockPos min, Selection selection, int worldHeight, OccupiedCell cell) {
        int count = 0;
        int layers = layers();
        for (int y = 0; y < layers; y++) {
            int worldY = min.y + y;
            if (selection != null && (worldY < 0 || worldY >= worldHeight)) continue;
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    if (!filled(x, y, z) || selection != null && !selection.allows(min.x + x, worldY, min.z + z))
                        continue;
                    cell.accept(x, y, z);
                    count++;
                }
            }
        }
        return count;
    }

    private interface OccupiedCell {

        void accept(int x, int y, int z);
    }

    private int index(int x, int y, int z) {
        return (y * depth + z) * width + x;
    }

    private int layers() {
        return type.isFlat() ? 1 : height;
    }

    private boolean inBounds(int x, int y, int z) {
        return x >= 0 && x < width && y >= 0 && y < layers() && z >= 0 && z < depth;
    }

    private boolean filled(int x, int y, int z) {
        if (!contains(x, y, z)) return false;
        if (fill == Fill.SOLID || type.architectural()) return true;
        if (fill == Fill.SIDE_WALLS) return x == 0 || x == width - 1 || z == 0 || z == depth - 1;
        // Flat outlines and cylinder walls only check XZ neighbors. Pyramids also check the top.
        int firstSide = type.isFlat() || type == Type.CYLINDER ? 2 : type == Type.PYRAMID ? 1 : 0;
        for (int side = firstSide; side < NEIGHBORS.length; side++) {
            int[] neighbor = NEIGHBORS[side];
            if (!contains(x + neighbor[0], y + neighbor[1], z + neighbor[2])) return true;
        }
        return false;
    }

    boolean contains(int x, int y, int z) {
        if (!inBounds(x, y, z)) return false;
        double dx = (2.0 * x + 1 - width) / width;
        double dy = (2.0 * y + 1 - height) / height;
        double dz = (2.0 * z + 1 - depth) / depth;
        return switch (type) {
            case BOX, RECTANGLE -> true;
            case ELLIPSOID -> dx * dx + dy * dy + dz * dz <= 1;
            case CYLINDER, ELLIPSE -> dx * dx + dz * dz <= 1;
            case ARCH, ARCADE, WINDOW_WALL, DOOR_WALL -> facade(x, y) != FacadeCell.EMPTY;
            case SPIRAL -> spiral(x, y, z);
            case SWITCHBACK -> switchback(x, y, z);
            case GABLE, HIP, BARREL, SHED -> roof(x, y, z);
            case PYRAMID -> {
                double taper = height == 1 ? 1 : (double) (height - 1 - y) / (height - 1);
                yield Math.abs(dx) <= Math.max(taper, 1.0 / width) && Math.abs(dz) <= Math.max(taper, 1.0 / depth);
            }
        };
    }

    /** One step along the rectangular shaft per level, winding clockwise from the north-west corner. */
    private boolean spiral(int x, int y, int z) {
        int east = width - 1, south = depth - 1;
        int offset = y % (2 * (east + south));
        if (offset < east) return z == 0 && x == offset;
        offset -= east;
        if (offset < south) return x == east && z == offset;
        offset -= south;
        if (offset < east) return z == south && x == east - offset;
        return x == 0 && z == south - (offset - east);
    }

    /** Flights alternate sides of an open well. Full-width landings join them at each end. */
    private boolean switchback(int x, int y, int z) {
        int run = depth - 1;
        int step = y % run;
        boolean returning = (y / run) % 2 == 1;
        if (z != (returning ? run - step : step)) return false;
        return step == 0 || (returning ? x >= (width + 1) / 2 : x < width / 2);
    }

    /** A hip climbs from the nearest eave, leaving a level ridge along the longer axis. */
    private boolean roof(int x, int y, int z) {
        int step = type == Type.SHED ? x : Math.min(x, width - 1 - x);
        int run = type == Type.SHED ? width - 1 : (width - 1) / 2;
        if (type == Type.HIP) {
            step = Math.min(step, Math.min(z, depth - 1 - z));
            run = Math.min(run, (depth - 1) / 2);
        }
        int top = roofLevel(step, run);
        if (y > top) return false;
        // Steep pitches need extra blocks where consecutive columns rise by more than one.
        return fill == Fill.SOLID || y == top || step > 0 && y > roofLevel(step - 1, run);
    }

    private int roofLevel(int step, int run) {
        double t = (double) step / run;
        if (type == Type.BARREL) t = Math.sqrt(t * (2 - t));
        return (int) Math.round((height - 1) * t);
    }

    /** Local facade accents across the full depth, independent of solid infill. */
    public boolean trim(int x, int y, int z) {
        return (type.arched() || type.wall()) && inBounds(x, y, z) && facade(x, y) == FacadeCell.TRIM;
    }

    private enum FacadeCell {
        EMPTY,
        BODY,
        TRIM
    }

    /** Round shared pier positions, distributing leftover width across the bays. */
    private FacadeCell facade(int x, int y) {
        int span = width - 1;
        int bay = Math.min(bays - 1, (x * bays + (bays - 1) / 2) / span);
        int left = (bay * span + bays / 2) / bays;
        int right = ((bay + 1) * span + bays / 2) / bays;
        int distance = Math.min(x - left, right - x);
        if (type.wall()) {
            if (y == height - 1 || type == Type.WINDOW_WALL && y == 0) return FacadeCell.TRIM;
            return distance == 0 ? FacadeCell.BODY : FacadeCell.EMPTY;
        }
        int pitch = right - left;
        // Join each column to its neighbor toward the pier, even on steep parts of the curve.
        if (distance > 0 && y < crown(distance - 1, pitch)) return FacadeCell.EMPTY;
        int top = crown(distance, pitch);
        if (y > top) return fill == Fill.SOLID ? FacadeCell.BODY : FacadeCell.EMPTY;
        return distance == 0 && y < top ? FacadeCell.BODY : FacadeCell.TRIM;
    }

    private int crown(int distance, int pitch) {
        double radius = pitch / 2.0;
        // All bays meet their piers at the same height, even when their pitches differ by a block.
        double rise = Math.min((width - 1) / (2.0 * bays), height - 2);
        double offset = 1 - distance / radius;
        return height - 1 - (int) Math.round(rise * (1 - Math.sqrt(1 - offset * offset)));
    }
}
