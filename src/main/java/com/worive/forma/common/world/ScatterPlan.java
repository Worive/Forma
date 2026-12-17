package com.worive.forma.common.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PlanSteps;
import com.worive.forma.common.core.Scatter;

/**
 * Lays scattered schematic copies on the exposed ground of a selection. The server edit and the client preview share
 * it, so the preview shows exactly the blocks the edit places.
 */
public final class ScatterPlan {

    /** How far a foundation reaches down before a copy counts as floating. */
    public static final int MAX_FOUNDATION = 32;

    /** A block a copy places, turned like Paste turns it, with its block entity data or null. */
    public record Placed(BlockPos pos, BlockVariant block, byte[] data) {}

    public record Copy(Scatter.Copy copy, List<Placed> blocks) {}

    private ScatterPlan() {}

    /**
     * Every copy that fits whole: inside the selection (its foundation may reach below it), loaded, in the world, on
     * air no other copy takes, and where {@code allowed} lets it write.
     */
    public static List<Copy> plan(World world, List<Cuboid> selection, List<BlockClipboard> sources,
        Scatter.Settings settings, boolean foundation, Predicate<BlockPos> allowed) {
        PlanSteps steps = new PlanSteps();
        List<Copy> copies = plan(steps, world, selection, sources, settings, foundation, allowed);
        steps.complete();
        return copies;
    }

    public static List<Copy> plan(PlanSteps steps, World world, List<Cuboid> selection, List<BlockClipboard> sources,
        Scatter.Settings settings, boolean foundation, Predicate<BlockPos> allowed) {
        Scatter.Ground ground = sampleGround(steps, world, selection);
        return plan(steps, world, selection, ground, sources, settings, foundation, allowed);
    }

    /** Samples and indexes the exposed ground as the caller advances the steps. */
    public static Scatter.Ground sampleGround(PlanSteps steps, World world, List<Cuboid> selection) {
        Map<Long, BlockPos> top = new HashMap<>();
        for (Cuboid box : selection) {
            steps.each(box.withHeight(0, 0), column -> scanColumn(world, box, column.x, column.z, top));
        }
        return Scatter.prepareGround(steps, top.values());
    }

    /** Populates the returned list as the plan advances. Fit and mask checks still read the live world. */
    public static List<Copy> plan(PlanSteps steps, World world, List<Cuboid> selection, Scatter.Ground ground,
        List<BlockClipboard> sources, Scatter.Settings settings, boolean foundation, Predicate<BlockPos> allowed) {
        Predicate<BlockPos> selected = pos -> selection.stream()
            .anyMatch(box -> box.contains(pos.x, pos.y, pos.z));
        List<BlockPos> extents = new ArrayList<>();
        for (BlockClipboard source : sources) extents.add(source.extent);
        Set<BlockPos> reserved = new HashSet<>();
        List<Copy> copies = new ArrayList<>();
        Scatter.pick(steps, ground, extents, settings, (candidate, copy, accept) -> {
            BlockClipboard source = sources.get(copy.source());
            List<Placed> blocks = new ArrayList<>();
            Cuboid span = source.span(copy.anchor());
            int bottom = copy.landed(source.extent).min.y;
            Iterator<BlockClipboard.Cell> cells = source.cells.iterator();
            candidate.until(() -> {
                if (cells.hasNext()
                    && !place(world, cells.next(), copy, span, bottom, foundation, selected, allowed, reserved, blocks))
                    return true;
                if (cells.hasNext()) return false;
                candidate.each(blocks, block -> reserved.add(block.pos()));
                candidate.then(() -> {
                    copies.add(new Copy(copy, blocks));
                    accept.run();
                });
                return true;
            });
        });
        return copies;
    }

    /** Scan at most one world's height per step. Keep the highest ground in overlapping columns. */
    private static void scanColumn(World world, Cuboid box, int x, int z, Map<Long, BlockPos> top) {
        if (!world.blockExists(x, 0, z)) return;
        for (int y = Math.min(box.max.y, world.getHeight() - 1); y >= Math.max(1, box.min.y); y--) {
            if (!air(world, x, y, z) || !ground(world.getBlock(x, y - 1, z))) continue;
            long column = (long) x << 32 | z & 0xFFFFFFFFL;
            BlockPos found = top.get(column);
            if (found == null || found.y < y) top.put(column, new BlockPos(x, y, z));
            break;
        }
    }

    private static boolean ground(Block block) {
        Material material = block.getMaterial();
        return material.isSolid() && !material.isLiquid() && material != Material.leaves;
    }

    private static boolean air(World world, int x, int y, int z) {
        return world.getBlock(x, y, z)
            .isAir(world, x, y, z);
    }

    /** Check one source cell and its bounded foundation before reserving any part of the copy. */
    private static boolean place(World world, BlockClipboard.Cell cell, Scatter.Copy copy, Cuboid span, int bottom,
        boolean foundation, Predicate<BlockPos> selected, Predicate<BlockPos> allowed, Set<BlockPos> reserved,
        List<Placed> blocks) {
        BlockPos pos = copy.transform()
            .apply(
                copy.anchor()
                    .add(cell.offset),
                span);
        Block block = Block.getBlockFromName(cell.block.registry());
        if (block == null || !free(world, pos, reserved) || !selected.test(pos) || !allowed.test(pos)) return false;
        int metadata = copy.transform()
            .identity() ? cell.block.metadata()
                : BlockOrientation.transform(block, cell.block.metadata(), copy.transform());
        BlockVariant turned = new BlockVariant(cell.block.registry(), metadata);
        blocks.add(new Placed(pos, turned, cell.data));
        if (!foundation || pos.y != bottom) return true;
        for (int y = pos.y - 1;; y--) {
            BlockPos below = new BlockPos(pos.x, y, pos.z);
            if (y < 0 || pos.y - y > MAX_FOUNDATION || !world.blockExists(below.x, 0, below.z)) return false;
            if (!air(world, below.x, below.y, below.z)) break;
            if (reserved.contains(below) || !allowed.test(below)) return false;
            blocks.add(new Placed(below, turned, null));
        }
        return true;
    }

    private static boolean free(World world, BlockPos pos, Set<BlockPos> reserved) {
        return pos.y >= 0 && pos.y < world.getHeight()
            && world.blockExists(pos.x, pos.y, pos.z)
            && !reserved.contains(pos)
            && air(world, pos.x, pos.y, pos.z);
    }
}
