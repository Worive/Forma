package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.worive.forma.common.core.BlockPath.Point;

/** Repeat a plain block selection along a curve, or sweep an upright cross-section across its width. */
public final class PathCopies {

    public static final int MAX_SPACING = 64;
    public static final int MAX_CELLS = 131_072;

    private PathCopies() {}

    public static String problem(BlockClipboard source, boolean profile) {
        if (source == null || source.cells.isEmpty())
            return profile ? "Copy a vertical slice one block thick" : "Copy blocks to repeat along the path";
        if (source.blockEntities != 0 || !source.entities.isEmpty()) return "Copy plain blocks without entities";
        BlockPos size = source.extent;
        if (size.x < 0 || size.y < 0 || size.z < 0) return "Copy a valid selection";
        if (profile && (size.x != 0 && size.z != 0 || Math.max(size.x, size.z) > 14))
            return "Copy an upright slice up to 15 blocks wide";
        if (source.cells.size() > 4096 || size.x > 31 || size.y > 31 || size.z > 31)
            return "Copy up to 4,096 blocks within 32 × 32 × 32";
        return "";
    }

    /** Keep the distance accumulator across bends. The pin itself need not coincide with a copy. */
    static List<BlockPos> anchors(List<Point> line, int spacing) {
        if (spacing < 1 || spacing > MAX_SPACING) throw new IllegalArgumentException("Invalid spacing");
        List<BlockPos> anchors = new ArrayList<>();
        double remaining = 0;
        for (int i = 1; i < line.size(); i++) {
            Point a = line.get(i - 1), b = line.get(i);
            double dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length == 0) continue;
            while (remaining <= length + 1e-8) {
                double t = remaining / length;
                anchors.add(
                    new BlockPos(
                        BlockPath.round(a.x() + t * dx),
                        BlockPath.round(a.y() + t * dy),
                        BlockPath.round(a.z() + t * dz)));
                remaining += spacing;
            }
            remaining -= length;
        }
        return anchors;
    }

    /** Preserve each copy's world orientation. On overlap the first copy wins. */
    public static Map<BlockPos, BlockVariant> array(List<Point> line, BlockClipboard source, int spacing) {
        Map<BlockPos, BlockVariant> blocks = new LinkedHashMap<>();
        if (!problem(source, false).isEmpty()) return blocks;
        List<BlockPos> anchors = anchors(line, spacing);
        if ((long) anchors.size() * source.cells.size() > MAX_CELLS) return null;
        for (BlockPos anchor : anchors) {
            BlockPos base = new BlockPos(anchor.x - source.extent.x / 2, anchor.y, anchor.z - source.extent.z / 2);
            for (BlockClipboard.Cell cell : source.cells) blocks.putIfAbsent(base.add(cell.offset), cell.block);
        }
        return blocks;
    }

    /** The source's positive horizontal axis follows the path's left normal in the XZ plane. */
    public static Map<BlockPos, BlockVariant> profile(List<Point> line, BlockClipboard source) {
        Map<BlockPos, BlockVariant> blocks = new LinkedHashMap<>();
        if (!problem(source, true).isEmpty()) return blocks;
        int width = Math.max(source.extent.x, source.extent.z) + 1;
        List<List<BlockClipboard.Cell>> lanes = new ArrayList<>();
        for (int i = 0; i < width; i++) lanes.add(new ArrayList<>());
        for (BlockClipboard.Cell cell : source.cells) {
            int lane = cell.offset.x + cell.offset.z;
            if (lane < 0 || lane >= width) return blocks;
            lanes.get(lane)
                .add(cell);
        }
        for (var entry : PathDeck.surface(line, width / 2, true)
            .entrySet()) {
            var surface = entry.getValue();
            int lane = surface.lane() + (width - 1) / 2;
            if (surface.pastEnd() || lane < 0 || lane >= width) continue;
            BlockPos column = entry.getKey();
            for (BlockClipboard.Cell cell : lanes.get(lane)) {
                blocks.put(new BlockPos(column.x, surface.y() + cell.offset.y, column.z), cell.block);
                if (blocks.size() > MAX_CELLS) return null;
            }
        }
        return blocks;
    }
}
