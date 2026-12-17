package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which destination blocks an edit may change, like WorldEdit's global mask. The listed blocks, air, and solid blocks
 * form a set that the mask keeps editable (Only) or protects (Except). The height, surface, sky, and neighbor rules
 * always apply: a neighbor list requires the block above, below, or beside the destination to match one entry.
 */
public record BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
    Integer maxY, List<Entry> above, List<Entry> below, List<Entry> touching, boolean sky, boolean anyNeighbor,
    Face face, boolean skipDevices, Slope slope, Proximity proximity, List<Reserved> reserved) {

    public static final int MAX_RESERVED = 16;

    /** Inclusive world coordinates. Reservations only filter destinations and never enumerate their contents. */
    public record Reserved(BlockPos min, BlockPos max) {

        public Reserved {
            if (min == null || max == null
                || min.x > max.x
                || min.y > max.y
                || min.z > max.z
                || min.x < -30_000_000
                || max.x >= 30_000_000
                || min.z < -30_000_000
                || max.z >= 30_000_000
                || min.y < 0
                || max.y > 4095
                || new Cuboid(min, max).volume() > 65_536) throw new IllegalArgumentException("Invalid reserved box");
        }

        public boolean contains(BlockPos pos) {
            return pos.x >= min.x && pos.x <= max.x
                && pos.y >= min.y
                && pos.y <= max.y
                && pos.z >= min.z
                && pos.z <= max.z;
        }
    }

    public BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
        Integer maxY, List<Entry> above, List<Entry> below, List<Entry> touching, boolean sky, boolean anyNeighbor,
        Face face, boolean skipDevices, Slope slope, Proximity proximity) {
        this(
            except,
            blocks,
            air,
            solid,
            surface,
            minY,
            maxY,
            above,
            below,
            touching,
            sky,
            anyNeighbor,
            face,
            skipDevices,
            slope,
            proximity,
            List.of());
    }

    /** Largest step from the local ground to one of its four horizontal neighbors. */
    public enum Slope {

        ANY("Any slope"),
        FLAT("Flat"),
        STEP("One step"),
        STEEP("Steep");

        public final String label;

        Slope(String label) {
            this.label = label;
        }

        private boolean allows(Site site) {
            // Paint the ground or place a block immediately above it, including under overhangs.
            int ground = site.solid() ? 0 : -1;
            if (ground == 0 && site.solid(0, 1, 0)) return false;
            if (ground == -1 && !site.solid(0, -1, 0)) return false;
            Slope actual = FLAT;
            for (int[] side : SIDES) {
                if (side[1] != 0) continue;
                int x = side[0], z = side[2];
                if (!site.loaded(x, z)) return false;
                if (site.solid(x, ground + 1, z)) {
                    if (site.solid(x, ground + 2, z)) actual = STEEP;
                    else if (actual == FLAT) actual = STEP;
                } else if (!site.solid(x, ground, z)) {
                    if (!site.solid(x, ground - 1, z)) actual = STEEP;
                    else if (actual == FLAT) actual = STEP;
                }
            }
            return actual == this;
        }
    }

    /** Inclusive spherical search, independent of Only/Except and the neighbor combination mode. */
    public record Proximity(List<Entry> entries, int radius, boolean avoid) {

        public static final int MAX_RADIUS = 3;

        public Proximity {
            if (radius < 1 || radius > MAX_RADIUS || entries.isEmpty())
                throw new IllegalArgumentException("Invalid proximity mask");
            entries = List.copyOf(entries);
        }

        private boolean allows(Site site) {
            if (Entry.matchesAny(entries, site.registry(), site.metadata())) return !avoid;
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    int remaining = radius * radius - x * x - z * z;
                    if (remaining < 0) continue;
                    // Never treat unknown blocks as clear space around a protected build.
                    if (!site.loaded(x, z)) {
                        if (avoid) return false;
                        continue;
                    }
                    int height = (int) Math.sqrt(remaining);
                    if (site.proximityColumn(x, z, height, entries)) return !avoid;
                }
            }
            return avoid;
        }
    }

    public enum Face {

        ANY("Any face"),
        TOP("Top"),
        SIDE("Sides"),
        RIM("Rim");

        public final String label;

        Face(String label) {
            this.label = label;
        }
    }

    public BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
        Integer maxY, List<Entry> above, List<Entry> below, List<Entry> touching, boolean sky, boolean anyNeighbor,
        Face face, boolean skipDevices) {
        this(
            except,
            blocks,
            air,
            solid,
            surface,
            minY,
            maxY,
            above,
            below,
            touching,
            sky,
            anyNeighbor,
            face,
            skipDevices,
            Slope.ANY,
            null);
    }

    public BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
        Integer maxY, List<Entry> above, List<Entry> below, List<Entry> touching, boolean sky, boolean anyNeighbor) {
        this(
            except,
            blocks,
            air,
            solid,
            surface,
            minY,
            maxY,
            above,
            below,
            touching,
            sky,
            anyNeighbor,
            Face.ANY,
            false);
    }

    public BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
        Integer maxY, List<Entry> above, List<Entry> below, List<Entry> touching, boolean sky) {
        this(except, blocks, air, solid, surface, minY, maxY, above, below, touching, sky, false);
    }

    /** A block variant, or every metadata of its block. */
    public record Entry(BlockVariant block, boolean anyMetadata) {

        public boolean matches(String registry, int metadata) {
            return block.registry()
                .equals(registry) && (anyMetadata || block.metadata() == metadata);
        }

        public static boolean matchesAny(List<Entry> entries, String registry, int metadata) {
            for (Entry entry : entries) {
                if (entry.matches(registry, metadata)) return true;
            }
            return false;
        }
    }

    /** The destination block, read from the world only for the rules a mask uses. */
    public interface Site {

        String registry();

        int metadata();

        boolean air();

        boolean solid();

        /** Whether the offset column can be sampled without loading a chunk. */
        boolean loaded(int dx, int dz);

        /** Solid material at an offset within a loaded column. Outside world height is empty. */
        boolean solid(int dx, int dy, int dz);

        BlockPos position();

        /** Next to air or liquid. */
        boolean exposed();

        boolean openTop();

        boolean openSide();

        boolean device();

        /** Nothing opaque above. */
        boolean sky();

        /** Whether the block at this offset matches an entry. Unloaded or out-of-world neighbors match nothing. */
        boolean neighbor(int dx, int dy, int dz, List<Entry> entries);

        /** The destination has already been tested. A preview may reuse samples from overlapping spheres. */
        default boolean proximityColumn(int dx, int dz, int height, List<Entry> entries) {
            for (int dy = -height; dy <= height; dy++) {
                if ((dx != 0 || dy != 0 || dz != 0) && neighbor(dx, dy, dz, entries)) return true;
            }
            return false;
        }
    }

    private static final int[][] SIDES = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 },
        { 0, 0, -1 } };

    public BlockMask {
        if (reserved.size() > MAX_RESERVED) throw new IllegalArgumentException("Too many reserved boxes");
        reserved = List.copyOf(reserved);
        blocks = copy(blocks);
        above = copy(above);
        below = copy(below);
        touching = copy(touching);
    }

    /** A mask without neighbor or sky rules. */
    public BlockMask(boolean except, List<Entry> blocks, boolean air, boolean solid, boolean surface, Integer minY,
        Integer maxY) {
        this(except, blocks, air, solid, surface, minY, maxY, List.of(), List.of(), List.of(), false);
    }

    private static List<Entry> copy(List<Entry> entries) {
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    /** Whether the mask leaves out any block at all. */
    public boolean active() {
        return !reserved.isEmpty() || !blocks.isEmpty()
            || air
            || solid
            || face != Face.ANY
            || slope != Slope.ANY
            || proximity != null
            || skipDevices
            || surface
            || minY != null
            || maxY != null
            || !above.isEmpty()
            || !below.isEmpty()
            || !touching.isEmpty()
            || sky;
    }

    /** Whether an edit may change this destination. */
    public boolean allows(Site site) {
        BlockPos pos = site.position();
        for (Reserved box : reserved) if (box.contains(pos)) return false;
        int y = pos.y;
        if (minY != null && y < minY || maxY != null && y > maxY) return false;
        if (skipDevices && site.device()) return false;
        if (face != Face.ANY) {
            if (site.air() || !site.solid()) return false;
            if (face != Face.SIDE && !site.openTop()) return false;
            if (face != Face.TOP && !site.openSide()) return false;
        } else if (surface && !site.exposed()) return false;
        if (sky && !site.sky()) return false;
        if (!neighborsMatch(site)) return false;
        if (!blocks.isEmpty() || air || solid) {
            boolean listed = air && site.air() || solid && site.solid()
                || Entry.matchesAny(blocks, site.registry(), site.metadata());
            if (listed == except) return false;
        }
        if (slope != Slope.ANY && !slope.allows(site)) return false;
        return proximity == null || proximity.allows(site);
    }

    private boolean neighborsMatch(Site site) {
        if (above.isEmpty() && below.isEmpty() && touching.isEmpty()) return true;
        if (anyNeighbor) {
            return !above.isEmpty() && site.neighbor(0, 1, 0, above)
                || !below.isEmpty() && site.neighbor(0, -1, 0, below)
                || !touching.isEmpty() && touches(site);
        }
        return (above.isEmpty() || site.neighbor(0, 1, 0, above)) && (below.isEmpty() || site.neighbor(0, -1, 0, below))
            && (touching.isEmpty() || touches(site));
    }

    private boolean touches(Site site) {
        for (int[] side : SIDES) {
            if (site.neighbor(side[0], side[1], side[2], touching)) return true;
        }
        return false;
    }
}
