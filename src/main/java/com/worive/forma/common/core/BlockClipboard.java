package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An immutable, in-memory snapshot of non-air blocks relative to the selection's minimum corner. The copied region
 * records where to apply air, aside from explicit omissions.
 */
public final class BlockClipboard {

    public final BlockPos extent;
    public final List<Cell> cells;
    /** The copied boxes relative to the minimum corner. */
    public final List<Cuboid> region;
    /** Cells missing from an imported schematic. Paste air preserves the destination at these offsets. */
    public final Set<BlockPos> omitted;
    /** Source names for the subset of holes that can be explicitly remapped on schematic review. */
    public final Map<String, List<BlockPos>> missing;
    /** Paste protects destination devices, independently of any holes in this copy. */
    public final boolean architectureOnly;
    /** Intentional spacing within omitted positions, for material reports only. */
    public final int spacingCells;

    public int omittedCells() {
        return omitted.size() - spacingCells;
    }

    /** How many cells carry block entity data. */
    public final int blockEntities;
    /** Copied entities, never players. */
    public final List<Entity> entities;

    public BlockClipboard(BlockPos extent, List<Cell> cells) {
        this(extent, cells, Collections.singletonList(new Cuboid(new BlockPos(0, 0, 0), extent)));
    }

    public BlockClipboard(BlockPos extent, List<Cell> cells, List<Cuboid> region) {
        this(
            Collections.unmodifiableList(new ArrayList<>(cells)),
            extent,
            region,
            Collections.emptySet(),
            Collections.emptyList());
    }

    public static BlockClipboard imported(BlockPos extent, List<Cell> cells, Set<BlockPos> omitted,
        List<Entity> entities) {
        return restored(
            extent,
            cells,
            Collections.singletonList(new Cuboid(new BlockPos(0, 0, 0), extent)),
            omitted,
            entities);
    }

    public static BlockClipboard restored(BlockPos extent, List<Cell> cells, List<Cuboid> region, Set<BlockPos> omitted,
        List<Entity> entities) {
        return new BlockClipboard(
            Collections.unmodifiableList(new ArrayList<>(cells)),
            extent,
            region,
            Collections.unmodifiableSet(new HashSet<>(omitted)),
            entities);
    }

    private BlockClipboard(List<Cell> cells, BlockPos extent, List<Cuboid> region, Set<BlockPos> omitted,
        List<Entity> entities) {
        this.extent = extent;
        this.cells = cells;
        this.region = Collections.unmodifiableList(new ArrayList<>(region));
        this.omitted = omitted;
        this.missing = Map.of();
        this.architectureOnly = false;
        this.spacingCells = 0;
        this.entities = List.copyOf(entities);
        int count = 0;
        for (Cell cell : cells) if (cell.data != null) count++;
        blockEntities = count;
    }

    public BlockClipboard withMissing(Map<String, List<BlockPos>> names) {
        if (names.isEmpty() && missing.isEmpty()) return this;
        Map<String, List<BlockPos>> snapshot = new HashMap<>();
        names.forEach((name, offsets) -> snapshot.put(name, List.copyOf(offsets)));
        return new BlockClipboard(this, Map.copyOf(snapshot), architectureOnly, spacingCells);
    }

    public BlockClipboard withArchitectureOnly(boolean enabled) {
        return enabled == architectureOnly ? this : new BlockClipboard(this, missing, enabled, spacingCells);
    }

    public BlockClipboard withSpacing(int count) {
        if (count < 0 || count > omitted.size()) throw new IllegalArgumentException("Invalid spacing count");
        return count == spacingCells ? this : new BlockClipboard(this, missing, architectureOnly, count);
    }

    private BlockClipboard(BlockClipboard source, Map<String, List<BlockPos>> names, boolean architectureOnly,
        int spacingCells) {
        this.spacingCells = spacingCells;
        extent = source.extent;
        cells = source.cells;
        region = source.region;
        omitted = source.omitted;
        entities = source.entities;
        blockEntities = source.blockEntities;
        missing = names;
        this.architectureOnly = architectureOnly;
    }

    /** The box the clipboard covers with its minimum corner at {@code anchor}, before any turn or mirror. */
    public Cuboid span(BlockPos anchor) {
        return new Cuboid(anchor, anchor.add(extent));
    }

    /** Takes an incremental snapshot without a final bulk copy. */
    public static final class Builder {

        private List<Cell> cells = new LinkedList<>();

        public void add(Cell cell) {
            cells.add(cell);
        }

        public BlockClipboard build(BlockPos extent, List<Cuboid> region, List<Entity> entities) {
            BlockClipboard clipboard = new BlockClipboard(
                Collections.unmodifiableList(cells),
                extent,
                region,
                Collections.emptySet(),
                entities);
            cells = new LinkedList<>();
            return clipboard;
        }
    }

    public static final class Cell {

        public final BlockPos offset;
        public final BlockVariant block;
        /** The block entity's saved data, opaque to the editor, or null when the block has none. */
        public final byte[] data;

        public Cell(BlockPos offset, BlockVariant block) {
            this(offset, block, null);
        }

        public Cell(BlockPos offset, BlockVariant block, byte[] data) {
            this.offset = offset;
            this.block = block;
            this.data = data;
        }
    }

    /**
     * An entity's position relative to the minimum corner, and its saved data, opaque to the editor, with the same
     * relative position and no UUID.
     */
    public record Entity(double x, double y, double z, byte[] data) {}
}
