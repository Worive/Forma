package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import com.worive.forma.common.core.BlockClipboard.Cell;

/** A reusable section whose empty margins contribute to spacing but never clear blocks. */
public final class BuildSection {

    public static final int MAX_BLOCKS = 8192;
    public static final int MAX_ROLE_LENGTH = 24;
    private final Map<BlockVariant, String> roles;
    private static final int EDGE = 30_000_000;
    private final BlockClipboard source;
    private final Map<BlockVariant, Integer> counts;
    private final Map<BlockVariant, BlockVariant> substitutions;

    public BuildSection(BlockClipboard source) {
        if (source == null || source.extent == null)
            throw new IllegalArgumentException("Missing section clipboard or extent");
        if (source.blockEntities != 0) throw new IllegalArgumentException("Sections cannot contain block entity data");
        if (!source.entities.isEmpty()) throw new IllegalArgumentException("Sections cannot contain entities");
        if (!source.omitted.isEmpty()) throw new IllegalArgumentException("Sections cannot contain missing blocks");

        BlockPos extent = source.extent;
        Set<BlockPos> seen = new HashSet<>();
        List<Cell> occupied = new ArrayList<>();
        Map<BlockVariant, Integer> counts = new LinkedHashMap<>();
        for (Cell cell : source.cells) {
            BlockPos p = cell.offset;
            if (p == null || p.x < 0 || p.y < 0 || p.z < 0 || p.x > extent.x || p.y > extent.y || p.z > extent.z)
                throw new IllegalArgumentException("Block outside section extent");
            if (!seen.add(p)) throw new IllegalArgumentException("Duplicate section offset " + p);
            BlockVariant block = cell.block;
            validate(block);
            if ("minecraft:air".equals(block.registry())) continue;
            if (occupied.size() == MAX_BLOCKS)
                throw new IllegalArgumentException("Section exceeds " + MAX_BLOCKS + " blocks");
            occupied.add(cell);
            counts.merge(block, 1, Integer::sum);
        }
        if (occupied.isEmpty()) throw new IllegalArgumentException("Section contains no blocks");
        this.source = occupied.size() == source.cells.size() ? source
            : new BlockClipboard(extent, occupied, source.region);
        this.counts = Collections.unmodifiableMap(counts);
        this.substitutions = Map.of();
        roles = Map.of();
    }

    private BuildSection(BuildSection template, Map<BlockVariant, BlockVariant> substitutions,
        Map<BlockVariant, String> roles) {
        this.roles = Map.copyOf(roles);
        source = template.source;
        counts = template.counts;
        this.substitutions = Collections.unmodifiableMap(substitutions);
    }

    private static void validate(BlockVariant block) {
        if (block == null || block.registry()
            .isBlank() || block.metadata() < 0 || block.metadata() > 15)
            throw new IllegalArgumentException("Invalid section block " + block);
    }

    public BlockClipboard source() {
        return source;
    }

    /** Original variant counts in first-occurrence order for one bay. */
    public Map<BlockVariant, Integer> counts() {
        return counts;
    }

    public Map<BlockVariant, BlockVariant> substitutions() {
        return substitutions;
    }

    public Map<BlockVariant, String> roles() {
        return roles;
    }

    public static boolean validRole(String name) {
        return name.length() <= MAX_ROLE_LENGTH && name.codePoints()
            .noneMatch(c -> Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.SURROGATE);
    }

    public BuildSection withRole(BlockVariant original, String name) {
        if (!counts.containsKey(original)) throw new IllegalArgumentException("Unknown section material " + original);
        String trimmed = name.strip();
        if (roles.getOrDefault(original, "")
            .equals(trimmed)) return this;
        Map<BlockVariant, String> next = new LinkedHashMap<>(roles);
        if (trimmed.isEmpty()) next.remove(original);
        else next.put(original, trimmed);
        return withRoles(next);
    }

    public BuildSection withRoles(Map<BlockVariant, String> names) {
        names.forEach((original, name) -> {
            if (!counts.containsKey(original) || name.isBlank() || !name.equals(name.strip()) || !validRole(name))
                throw new IllegalArgumentException("Invalid section role");
        });
        return roles.equals(names) ? this : new BuildSection(this, substitutions, names);
    }

    public BlockVariant output(BlockVariant original) {
        if (!counts.containsKey(original)) throw new IllegalArgumentException("Unknown section material " + original);
        return substitutions.getOrDefault(original, original);
    }

    public BuildSection withMaterial(BlockVariant original, BlockVariant output) {
        if (output(original).equals(output)) return this;
        Map<BlockVariant, BlockVariant> next = new LinkedHashMap<>(substitutions);
        next.put(original, output);
        return withMaterials(next);
    }

    /** Replace all overrides. Each mapping applies directly to the original clipboard variant. */
    public BuildSection withMaterials(Map<BlockVariant, BlockVariant> substitutions) {
        if (substitutions == null) throw new IllegalArgumentException("Missing section substitutions");
        Map<BlockVariant, BlockVariant> next = new LinkedHashMap<>();
        substitutions.forEach((original, output) -> {
            if (!counts.containsKey(original))
                throw new IllegalArgumentException("Unknown section material " + original);
            validate(output);
            if ("minecraft:air".equals(output.registry())) throw new IllegalArgumentException("Cannot substitute air");
            if (!original.equals(output)) next.put(original, output);
        });
        return this.substitutions.equals(next) ? this : new BuildSection(this, next, roles);
    }

    private boolean middle(Cell cell, ShapeRepeat repeat) {
        int n = repeat.coordinate(cell.offset);
        return n >= repeat.low() && n <= repeat.coordinate(source.extent) - repeat.high();
    }

    public boolean validEnds(ShapeRepeat repeat) {
        return !repeat.fixedEnds()
            || (long) repeat.low() + repeat.high() <= repeat.coordinate(source.extent) && source.cells.stream()
                .anyMatch(cell -> middle(cell, repeat));
    }

    /** Null counts all materials. Each end contributes once, even when both use the same material. */
    public long total(ShapeRepeat repeat, BlockVariant variant) {
        int base = variant == null ? source.cells.size() : counts.getOrDefault(variant, 0);
        if (!repeat.fixedEnds()) return (long) base * repeat.occupied();
        int copies = 0;
        for (Cell cell : source.cells)
            if ((variant == null || variant.equals(cell.block)) && middle(cell, repeat)) copies++;
        return base + (long) copies * (repeat.count() - 1);
    }

    private BlockPos origin(BlockPos pin, ShapeRepeat repeat, int index) {
        BlockPos e = source.extent;
        long spacing = 1L + repeat.gap() - repeat.low() - repeat.high();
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

    /** Visit a validated preview in source order. Keep the two outside faces on the ends of the run. */
    public void visit(BlockPos pin, ShapeRepeat repeat, BiConsumer<BlockPos, BlockVariant> action) {
        List<Cell> body = source.cells;
        if (repeat.fixedEnds()) {
            boolean forward = switch (repeat.direction()) {
                case EAST, UP, SOUTH -> true;
                default -> false;
            };
            BlockPos far = origin(pin, repeat, repeat.count() - 1);
            body = new ArrayList<>();
            for (Cell cell : source.cells) {
                if (middle(cell, repeat)) body.add(cell);
                else {
                    boolean low = repeat.coordinate(cell.offset) < repeat.low();
                    action.accept((low == forward ? pin : far).add(cell.offset), cell.block);
                }
            }
        }
        for (int i = 0; i < repeat.count(); i++) {
            if (i + 1 == repeat.opening()) continue;
            BlockPos base = origin(pin, repeat, i);
            for (Cell cell : body) action.accept(base.add(cell.offset), cell.block);
        }
    }

    /** Returns the complete group with fixed ends first, or null if it exceeds world or edit limits. */
    public Map<BlockPos, BlockVariant> cells(BlockPos pin, ShapeRepeat repeat, int height, int limit) {
        if (!validEnds(repeat) || total(repeat, null) > limit
            || pin.x < -EDGE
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
        visit(pin, repeat, (pos, block) -> result.put(pos, output(block)));
        return Collections.unmodifiableMap(result);
    }
}
