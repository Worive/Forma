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
    Face face, boolean skipDevices) {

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

        int y();

        /** Next to air or liquid. */
        boolean exposed();

        boolean openTop();

        boolean openSide();

        boolean device();

        /** Nothing opaque above. */
        boolean sky();

        /** Whether the block at this offset matches an entry. Unloaded or out-of-world neighbors match nothing. */
        boolean neighbor(int dx, int dy, int dz, List<Entry> entries);
    }

    private static final int[][] SIDES = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 },
        { 0, 0, -1 } };

    public BlockMask {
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
        return !blocks.isEmpty() || air
            || solid
            || face != Face.ANY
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
        int y = site.y();
        if (minY != null && y < minY || maxY != null && y > maxY) return false;
        if (skipDevices && site.device()) return false;
        if (face != Face.ANY) {
            if (site.air() || !site.solid()) return false;
            if (face != Face.SIDE && !site.openTop()) return false;
            if (face != Face.TOP && !site.openSide()) return false;
        } else if (surface && !site.exposed()) return false;
        if (sky && !site.sky()) return false;
        if (!neighborsMatch(site)) return false;
        if (blocks.isEmpty() && !air && !solid) return true;
        boolean listed = air && site.air() || solid && site.solid()
            || Entry.matchesAny(blocks, site.registry(), site.metadata());
        return listed != except;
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
