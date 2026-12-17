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
        return samples(line, spacing).stream()
            .map(Sample::anchor)
            .toList();
    }

    private record Sample(BlockPos anchor, int turns) {}

    private static List<Sample> samples(List<Point> line, int spacing) {
        if (spacing < 1 || spacing > MAX_SPACING) throw new IllegalArgumentException("Invalid spacing");
        List<Sample> samples = new ArrayList<>();
        int turns = 0;
        double remaining = 0;
        for (int i = 1; i < line.size(); i++) {
            Point a = line.get(i - 1), b = line.get(i);
            double dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length == 0) continue;
            // Exact bends use the incoming tangent. Vertical runs retain the last horizontal heading.
            if (Math.abs(dx) > Math.abs(dz)) turns = dx > 0 ? 3 : 1;
            else if (dz != 0) turns = dz > 0 ? 0 : 2;
            while (remaining <= length + 1e-8) {
                double t = remaining / length;
                samples.add(
                    new Sample(
                        new BlockPos(
                            BlockPath.round(a.x() + t * dx),
                            BlockPath.round(a.y() + t * dy),
                            BlockPath.round(a.z() + t * dz)),
                        turns));
                remaining += spacing;
            }
            remaining -= length;
        }
        if (samples.size() > 1 && BlockPath.closedLine(line)
            && samples.get(0).anchor.equals(samples.get(samples.size() - 1).anchor)) samples.remove(samples.size() - 1);
        return samples;
    }

    /** Preserve each copy's world orientation. On overlap the first copy wins. */
    public static Map<BlockPos, BlockVariant> array(List<Point> line, BlockClipboard source, int spacing) {
        return array(line, source, spacing, false);
    }

    public static String followProblem(BlockClipboard source) {
        String issue = problem(source, false);
        if (!issue.isEmpty()) return issue;
        for (BlockClipboard.Cell cell : source.cells) {
            if (turned(cell.block, Revolve.transform(1)) == null) return "Cannot safely rotate " + cell.block.registry()
                + ". Disable Follow path or copy supported blocks";
        }
        return "";
    }

    /** Face local +Z along the nearest cardinal heading, pivoting at the original bottom-center block. */
    public static Map<BlockPos, BlockVariant> array(List<Point> line, BlockClipboard source, int spacing,
        boolean follow) {
        Map<BlockPos, BlockVariant> blocks = new LinkedHashMap<>();
        String issue = follow ? followProblem(source) : problem(source, false);
        if (!issue.isEmpty()) return blocks;
        List<Sample> samples = samples(line, spacing);
        if ((long) samples.size() * source.cells.size() > MAX_CELLS) return null;
        int x = source.extent.x / 2, z = source.extent.z / 2;
        for (Sample sample : samples) {
            BlockPos anchor = sample.anchor();
            if (!follow || sample.turns() == 0) {
                BlockPos base = new BlockPos(anchor.x - x, anchor.y, anchor.z - z);
                for (BlockClipboard.Cell cell : source.cells) blocks.putIfAbsent(base.add(cell.offset), cell.block);
                continue;
            }
            BlockTransform turn = Revolve.transform(sample.turns());
            for (BlockClipboard.Cell cell : source.cells) {
                BlockPos pos = cell.offset;
                int[] delta = turn.apply(new int[] { pos.x - x, pos.y, pos.z - z });
                blocks.putIfAbsent(
                    new BlockPos(anchor.x + delta[0], anchor.y + delta[1], anchor.z + delta[2]),
                    turned(cell.block, turn));
            }
        }
        return blocks;
    }

    /** Only accept known vanilla encodings. A registry name alone cannot establish modded facing rules. */
    private static BlockVariant turned(BlockVariant block, BlockTransform turn) {
        int meta = block.metadata();
        if (meta < 0 || meta > 15) return null;
        int after = switch (block.registry()) {
            case "minecraft:stone", "minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:stonebrick", "minecraft:brick_block", "minecraft:nether_brick", "minecraft:sandstone", "minecraft:planks", "minecraft:wooden_slab", "minecraft:stone_slab", "minecraft:double_stone_slab", "minecraft:double_wooden_slab", "minecraft:glass", "minecraft:stained_glass", "minecraft:glass_pane", "minecraft:stained_glass_pane", "minecraft:wool", "minecraft:carpet", "minecraft:hardened_clay", "minecraft:stained_hardened_clay", "minecraft:fence", "minecraft:nether_brick_fence", "minecraft:cobblestone_wall", "minecraft:iron_bars", "minecraft:iron_block", "minecraft:gold_block", "minecraft:glowstone", "minecraft:obsidian", "minecraft:dirt", "minecraft:grass", "minecraft:gravel", "minecraft:sand", "minecraft:leaves", "minecraft:leaves2" -> meta;
            case "minecraft:stone_stairs", "minecraft:oak_stairs", "minecraft:spruce_stairs", "minecraft:birch_stairs", "minecraft:jungle_stairs", "minecraft:acacia_stairs", "minecraft:dark_oak_stairs", "minecraft:brick_stairs", "minecraft:stone_brick_stairs", "minecraft:nether_brick_stairs", "minecraft:sandstone_stairs", "minecraft:quartz_stairs" -> meta
                < 8 ? (meta & 4) | (5 - turn.side(5 - (meta & 3))) : -1;
            case "minecraft:log", "minecraft:log2", "minecraft:hay_block" -> Math.abs(turn.x()) == 3 && (meta & 12) != 0
                && (meta & 12) != 12 ? meta ^ 12 : meta;
            case "minecraft:quartz_block" -> meta > 4 ? -1 : meta >= 3 && Math.abs(turn.x()) == 3 ? 7 - meta : meta;
            default -> -1;
        };
        if (after < 0) return null;
        return after == meta ? block : new BlockVariant(block.registry(), after);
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
