package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.worive.forma.common.core.BlockClipboard.Cell;

/** A reusable section whose empty margins contribute to spacing but never clear blocks. */
public final class BuildSection {

    public static final int MAX_BLOCKS = 8192;
    private static final int EDGE = 30_000_000;
    private final BlockClipboard source;

    public BuildSection(BlockClipboard source) {
        if (source == null || source.extent == null)
            throw new IllegalArgumentException("Missing section clipboard or extent");
        if (source.blockEntities != 0) throw new IllegalArgumentException("Sections cannot contain block entity data");
        if (!source.entities.isEmpty()) throw new IllegalArgumentException("Sections cannot contain entities");
        if (!source.omitted.isEmpty()) throw new IllegalArgumentException("Sections cannot contain missing blocks");

        BlockPos extent = source.extent;
        Set<BlockPos> seen = new HashSet<>();
        List<Cell> occupied = new ArrayList<>();
        for (Cell cell : source.cells) {
            BlockPos p = cell.offset;
            if (p == null || p.x < 0 || p.y < 0 || p.z < 0 || p.x > extent.x || p.y > extent.y || p.z > extent.z)
                throw new IllegalArgumentException("Block outside section extent");
            if (!seen.add(p)) throw new IllegalArgumentException("Duplicate section offset " + p);
            BlockVariant block = cell.block;
            if (block == null || block.registry()
                .isBlank() || block.metadata() < 0 || block.metadata() > 15)
                throw new IllegalArgumentException("Invalid section block " + block);
            if ("minecraft:air".equals(block.registry())) continue;
            if (occupied.size() == MAX_BLOCKS)
                throw new IllegalArgumentException("Section exceeds " + MAX_BLOCKS + " blocks");
            occupied.add(cell);
        }
        if (occupied.isEmpty()) throw new IllegalArgumentException("Section contains no blocks");
        this.source = occupied.size() == source.cells.size() ? source
            : new BlockClipboard(extent, occupied, source.region);
    }

    public BlockClipboard source() {
        return source;
    }

    private BlockPos origin(BlockPos pin, ShapeRepeat repeat, int index) {
        BlockPos e = source.extent;
        long spacing = 1L + repeat.gap();
        long x = pin.x, y = pin.y, z = pin.z;
        switch (repeat.direction()) {
            case EAST -> x += index * (e.x + spacing);
            case WEST -> x -= index * (e.x + spacing);
            case UP -> y += index * (e.y + spacing);
            case DOWN -> y -= index * (e.y + spacing);
            case SOUTH -> z += index * (e.z + spacing);
            case NORTH -> z -= index * (e.z + spacing);
        }
        return new BlockPos(Math.toIntExact(x), Math.toIntExact(y), Math.toIntExact(z));
    }

    /** Inclusive occupied bays, or null if a corner cannot be represented. The pin starts bay one. */
    public Cuboid bounds(BlockPos pin, ShapeRepeat repeat) {
        try {
            BlockPos first = origin(pin, repeat, repeat.opening() == 1 ? 1 : 0);
            BlockPos last = origin(pin, repeat, repeat.count() - (repeat.opening() == repeat.count() ? 2 : 1));
            Cuboid origins = new Cuboid(first, last);
            BlockPos max = origins.max, e = source.extent;
            return new Cuboid(
                origins.min,
                new BlockPos(Math.addExact(max.x, e.x), Math.addExact(max.y, e.y), Math.addExact(max.z, e.z)));
        } catch (ArithmeticException overflow) {
            return null;
        }
    }

    /** Returns the complete row in bay and clipboard order, or null if it exceeds world or edit limits. */
    public Map<BlockPos, BlockVariant> cells(BlockPos pin, ShapeRepeat repeat, int height, int limit) {
        if (source.cells.size() > limit / repeat.occupied() || pin.x < -EDGE
            || pin.x >= EDGE
            || pin.z < -EDGE
            || pin.z >= EDGE
            || pin.y < 0
            || pin.y >= height) return null;
        Cuboid box = bounds(pin, repeat);
        if (box == null || box.min.x < -EDGE
            || box.max.x >= EDGE
            || box.min.z < -EDGE
            || box.max.z >= EDGE
            || box.min.y < 0
            || box.max.y >= height) return null;

        Map<BlockPos, BlockVariant> result = new LinkedHashMap<>();
        for (int i = 0; i < repeat.count(); i++) {
            if (i + 1 == repeat.opening()) continue;
            BlockPos base = origin(pin, repeat, i);
            for (Cell cell : source.cells) result.put(base.add(cell.offset), cell.block);
        }
        return Collections.unmodifiableMap(result);
    }
}
