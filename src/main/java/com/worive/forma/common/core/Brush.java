package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Brush {

    public static final int MAX_SIZE = 50;
    private static final int[][] OFFSETS = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };

    public enum Footprint {

        CUBE("Cube", Shape.Type.BOX),
        SPHERE("Sphere", Shape.Type.ELLIPSOID),
        CYLINDER("Cylinder", Shape.Type.CYLINDER);

        public final String label;
        private final Shape.Type type;

        Footprint(String label, Shape.Type type) {
            this.label = label;
            this.type = type;
        }
    }

    public enum Cell {

        AIR(false, true),
        FULL(true, false),
        TRANSPARENT_FULL(true, true),
        NON_OCCLUDING(false, true),
        UNSUPPORTED(false, false),
        UNAVAILABLE(false, false);

        private final boolean target;
        private final boolean exposesNeighbor;

        Cell(boolean target, boolean exposesNeighbor) {
            this.target = target;
            this.exposesNeighbor = exposesNeighbor;
        }

        public boolean paintable() {
            return target;
        }
    }

    public interface ReadCells {

        Cell at(int x, int y, int z);
    }

    public static final class FaceBlock {

        public final BlockPos position;
        public final int faces;

        private FaceBlock(BlockPos position, int faces) {
            this.position = position;
            this.faces = faces;
        }

        public boolean exposes(int side) {
            return (faces & 1 << side) != 0;
        }
    }

    private Brush() {}

    public static List<FaceBlock> preview(BlockPos center, int size, Footprint footprint, boolean includeBuried,
        Selection selection, ReadCells world) {
        return preview(center, null, size, footprint, includeBuried, selection, world);
    }

    /** Returns the part of the footprint newly covered since the previous stamp. */
    public static List<FaceBlock> preview(BlockPos center, BlockPos previous, int size, Footprint footprint,
        boolean includeBuried, Selection selection, ReadCells world) {
        return preview(
            center,
            previous,
            size,
            footprint,
            includeBuried,
            selection,
            world,
            Symmetry.OFF,
            Integer.MAX_VALUE);
    }

    public static List<FaceBlock> preview(BlockPos center, BlockPos previous, int size, Footprint footprint,
        boolean includeBuried, Selection selection, ReadCells world, Symmetry symmetry, int limit) {
        return preview(center, previous, size, footprint, includeBuried, selection, world, symmetry, limit, null);
    }

    /** A new dab can move cells inside an earlier dab's zero-strength rim. Only skip active overlaps. */
    public static List<FaceBlock> preview(BlockPos center, BlockPos previous, int size, Footprint footprint,
        boolean includeBuried, Selection selection, ReadCells world, Symmetry symmetry, int limit,
        Terrain.Profile profile) {
        return preview(
            center,
            previous,
            size,
            footprint,
            includeBuried,
            selection,
            world,
            symmetry,
            limit,
            profile,
            false);
    }

    public static List<FaceBlock> preview(BlockPos center, BlockPos previous, int size, Footprint footprint,
        boolean includeBuried, Selection selection, ReadCells world, Symmetry symmetry, int limit,
        Terrain.Profile profile, boolean volume) {
        Shape shape = shape(size, footprint);
        BlockPos min = shape.bounds(center).min;
        BlockPos priorMin = previous == null ? null : shape.bounds(previous).min;
        boolean[] active = profile == null ? null : profile.affectedColumns(min, size);
        boolean[] prior = profile == null || priorMin == null ? null : profile.affectedColumns(priorMin, size);
        List<FaceBlock> result = new ArrayList<>();
        Set<BlockPos> seen = symmetry.active() ? new HashSet<>() : null;
        // Reflect the footprint's cells so even-sized brushes also mirror exactly.
        for (int planes = 0; planes < Symmetry.VARIANTS; planes++) {
            if (!symmetry.variant(planes)) continue;
            for (int dx = 0; dx < size; dx++) {
                for (int dy = 0; dy < size; dy++) {
                    for (int dz = 0; dz < size; dz++) {
                        if (active != null && !active[dx + dz * size] || !shape.contains(dx, dy, dz)) continue;
                        int sourceX = min.x + dx;
                        int sourceY = min.y + dy;
                        int sourceZ = min.z + dz;
                        if (priorMin != null
                            && shape.contains(sourceX - priorMin.x, sourceY - priorMin.y, sourceZ - priorMin.z)
                            && (prior == null || prior[sourceX - priorMin.x + (sourceZ - priorMin.z) * size])) continue;
                        int x = symmetry.x(sourceX, planes);
                        int y = symmetry.y(sourceY, planes);
                        int z = symmetry.z(sourceZ, planes);
                        if (!selection.allows(x, y, z) || !volume && !world.at(x, y, z)
                            .paintable()) continue;
                        int faces = volume ? 0 : neighborFaces(x, y, z, world);
                        if (!volume && !includeBuried && faces == 0) continue;
                        BlockPos pos = new BlockPos(x, y, z);
                        if (seen == null || seen.add(pos)) result.add(new FaceBlock(pos, faces));
                        if (result.size() == limit) return Collections.unmodifiableList(result);
                    }
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** The box a brush of this size covers around its center. */
    public static Cuboid bounds(BlockPos center, int size) {
        return shape(size, Footprint.CUBE).bounds(center);
    }

    static Shape shape(int size, Footprint footprint) {
        if (size < 1 || size > MAX_SIZE) throw new IllegalArgumentException("Brush size: " + size);
        return new Shape(footprint.type, Shape.Fill.SOLID, Shape.Anchor.CENTER, size, size, size);
    }

    public static int exposedFaces(int x, int y, int z, ReadCells world) {
        return world.at(x, y, z)
            .paintable() ? neighborFaces(x, y, z, world) : 0;
    }

    /** Count opaque blocks bordering the open space just outside a face, excluding the face's own axis. */
    public static int faceOcclusion(BlockPos pos, int side, ReadCells world) {
        int[] normal = OFFSETS[side];
        int count = 0;
        for (int i = 0; i < OFFSETS.length; i++) {
            if (i / 2 == side / 2) continue;
            int[] edge = OFFSETS[i];
            Cell cell = world.at(pos.x + normal[0] + edge[0], pos.y + normal[1] + edge[1], pos.z + normal[2] + edge[2]);
            if (cell == Cell.FULL || cell == Cell.UNSUPPORTED) count++;
        }
        return count;
    }

    private static int neighborFaces(int x, int y, int z, ReadCells world) {
        int faces = 0;
        for (int side = 0; side < OFFSETS.length; side++) {
            int[] offset = OFFSETS[side];
            if (world.at(x + offset[0], y + offset[1], z + offset[2]).exposesNeighbor) faces |= 1 << side;
        }
        return faces;
    }
}
