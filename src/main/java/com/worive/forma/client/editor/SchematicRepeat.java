package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Tile a schematic at its bounding-box pitch plus an optional gap, retaining omissions in every copy. */
public final class SchematicRepeat {

    public enum Axis {
        X,
        Y,
        Z
    }

    public record Grid(int x, int y, int z, int gap) {

        public static final Grid SINGLE = new Grid(1, 1, 1, 0);

        public int copies() {
            return x * y * z;
        }

        public Grid increment(Axis axis, int delta) {
            return switch (axis) {
                case X -> new Grid(x + delta, y, z, gap);
                case Y -> new Grid(x, y + delta, z, gap);
                case Z -> new Grid(x, y, z + delta, gap);
            };
        }

        public Grid spacing(int change) {
            return new Grid(x, y, z, gap + change);
        }

        /** Entity positions also live in opaque NBT. Keep such imports intact and single. */
        public boolean fits(BlockClipboard source) {
            if (x < 1 || x > 16 || y < 1 || y > 16 || z < 1 || z > 16 || gap < 0 || gap > 32) return false;
            if (copies() == 1) return true;
            if (!source.entities.isEmpty()) return false;
            BlockPos size = source.extent;
            long width = (size.x + 1L + gap) * x - gap;
            long height = (size.y + 1L + gap) * y - gap;
            long depth = (size.z + 1L + gap) * z - gap;
            return width <= SchematicPayload.MAX_PREVIEW_CELLS / height / depth
                && SchematicPayload.bytes(source) <= SchematicPayload.REPEAT_LIMIT / copies();
        }
    }

    private SchematicRepeat() {}

    public static BlockClipboard repeat(BlockClipboard source, Grid grid) {
        if (!grid.fits(source)) throw new IllegalArgumentException("Invalid repeat dimensions");
        if (grid.copies() == 1) return source;
        BlockPos size = source.extent;
        int pitch = grid.gap + 1;
        BlockPos step = new BlockPos(size.x + pitch, size.y + pitch, size.z + pitch);
        BlockPos end = new BlockPos(grid.x - 1, grid.y - 1, grid.z - 1);
        BlockPos extent = size.add(new BlockPos(step.x * end.x, step.y * end.y, step.z * end.z));
        List<BlockClipboard.Cell> cells = new ArrayList<>(source.cells.size() * grid.copies());
        Set<BlockPos> omitted = new HashSet<>();
        Map<String, List<BlockPos>> missing = new HashMap<>();
        BlockPos origin = new BlockPos(0, 0, 0);
        int width = size.x + 1;
        int length = size.z + 1;
        var gaps = SchematicPayload.selectionGaps(source);
        for (BlockPos copy : new Cuboid(origin, end)) {
            BlockPos by = new BlockPos(step.x * copy.x, step.y * copy.y, step.z * copy.z);
            for (BlockClipboard.Cell cell : source.cells) {
                cells.add(new BlockClipboard.Cell(cell.offset.add(by), cell.block, cell.data));
            }
            for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) {
                omitted.add(new BlockPos(i % width, i / width / length, i / width % length).add(by));
            }
            for (BlockPos hole : source.omitted) omitted.add(hole.add(by));
            source.missing.forEach((name, offsets) -> {
                List<BlockPos> repeated = missing.computeIfAbsent(name, key -> new ArrayList<>());
                for (BlockPos offset : offsets) repeated.add(offset.add(by));
            });
        }
        // Paste air can clear cells inside each copy. Gaps between copies always stay untouched.
        int sourceOmissions = omitted.size();
        if (grid.gap > 0) {
            for (BlockPos pos : new Cuboid(origin, extent)) {
                if (pos.x % step.x > size.x || pos.y % step.y > size.y || pos.z % step.z > size.z) omitted.add(pos);
            }
        }
        return BlockClipboard.imported(extent, cells, omitted, List.of())
            .withMissing(missing)
            .withArchitectureOnly(source.architectureOnly)
            .withSpacing(omitted.size() - sourceOmissions + source.spacingCells * grid.copies());
    }
}
