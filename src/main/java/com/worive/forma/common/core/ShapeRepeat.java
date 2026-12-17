package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A row of identical shapes. The pin belongs to the first shape and direction is in world space. */
public record ShapeRepeat(int count, Direction direction, int gap, int opening, int low, int high) {

    public ShapeRepeat(int count, Direction direction, int gap, int opening) {
        this(count, direction, gap, opening, 0, 0);
    }

    /** Fixed layers on the low and high sides of a hand-built section along the selected axis. */
    public boolean fixedEnds() {
        return low != 0 || high != 0;
    }

    public ShapeRepeat directed(Direction next) {
        boolean sameAxis = next == direction || next.unit.equals(direction.unit.times(-1));
        return new ShapeRepeat(count, next, gap, opening, sameAxis ? low : 0, sameAxis ? high : 0);
    }

    public int coordinate(BlockPos p) {
        return switch (direction) {
            case EAST, WEST -> p.x;
            case UP, DOWN -> p.y;
            case NORTH, SOUTH -> p.z;
        };
    }

    public ShapeRepeat ends(int low, int high) {
        return new ShapeRepeat(count, direction, gap, opening, low, high);
    }

    public static final ShapeRepeat SINGLE = new ShapeRepeat(1, Direction.EAST, 0);
    public static final int MAX_GAP = Shape.MAX_SIZE;
    private static final int EDGE = 30_000_000;

    public enum Direction {

        EAST(1, 0, 0),
        WEST(-1, 0, 0),
        SOUTH(0, 0, 1),
        NORTH(0, 0, -1),
        UP(0, 1, 0),
        DOWN(0, -1, 0);

        private final BlockPos unit;

        Direction(int x, int y, int z) {
            unit = new BlockPos(x, y, z);
        }
    }

    public ShapeRepeat(int count, Direction direction, int gap) {
        this(count, direction, gap, 0);
    }

    public ShapeRepeat {
        if (count < 1 || count > Shape.MAX_BLOCKS
            || direction == null
            || gap < 0
            || gap > MAX_GAP
            || low < 0
            || high < 0
            || (low != 0 || high != 0) && opening != 0
            || opening < 0
            || opening > count
            || count == 1 && opening != 0) throw new IllegalArgumentException("Invalid shape repetition");
    }

    /** Positions are numbered from the pin. Zero fills every bay. */
    public ShapeRepeat withOpening(int bay) {
        return new ShapeRepeat(count, direction, gap, bay);
    }

    public ShapeRepeat resized(int slots) {
        return new ShapeRepeat(slots, direction, gap, slots > 1 && opening <= slots ? opening : 0, low, high);
    }

    public int occupied() {
        return count - (opening == 0 ? 0 : 1);
    }

    public boolean active() {
        return count > 1;
    }

    private int step(Cuboid turned) {
        BlockPos unit = direction.unit;
        int span = unit.x != 0 ? turned.max.x - turned.min.x + 1
            : unit.y != 0 ? turned.max.y - turned.min.y + 1 : turned.max.z - turned.min.z + 1;
        // Even at the shape and gap limits the offset fits in an int, and adjacent boxes never overlap.
        return span + gap;
    }

    /** World bounds of a numbered bay, including the empty parts of the template. */
    public Cuboid bayBounds(Cuboid first, int bay) {
        if (bay < 1 || bay > count) throw new IllegalArgumentException("Invalid bay");
        return first.translated(direction.unit.times(Math.multiplyExact(bay - 1, step(first))));
    }

    /** Return the one-based bay containing the point, or zero in a gap or outside the row. */
    public int bayAt(Cuboid first, BlockPos point) {
        BlockPos unit = direction.unit;
        long distance = unit.x != 0 ? (unit.x > 0 ? (long) point.x - first.min.x : (long) first.max.x - point.x)
            : unit.y != 0 ? (unit.y > 0 ? (long) point.y - first.min.y : (long) first.max.y - point.y)
                : unit.z > 0 ? (long) point.z - first.min.z : (long) first.max.z - point.z;
        if (distance < 0 || distance / step(first) >= count) return 0;
        int bay = (int) (distance / step(first)) + 1;
        return bayBounds(first, bay).contains(point.x, point.y, point.z) ? bay : 0;
    }

    public int length(Shape shape, BlockTransform turn) {
        Cuboid source = shape.bounds(new BlockPos(0, 0, 0));
        return step(turn.apply(source, source)) * span() - gap;
    }

    private int span() {
        return opening == 1 || opening == count ? count - 1 : count;
    }

    public Cuboid bounds(Shape shape, BlockPos pin, BlockTransform turn) {
        Cuboid source = shape.bounds(pin);
        Cuboid turned = turn.apply(source, source);
        BlockPos stride = direction.unit.times(step(turned));
        if (opening == 1) turned = turned.translated(stride);
        return turned.expanded(stride.times(span() - 1));
    }

    public boolean fits(Shape shape, BlockPos pin, BlockTransform turn, int height) {
        // Check the pin before doing the doubled-coordinate arithmetic in BlockTransform.
        if (pin.x < -EDGE || pin.x >= EDGE || pin.z < -EDGE || pin.z >= EDGE || pin.y < 0 || pin.y >= height)
            return false;
        Cuboid box = bounds(shape, pin, turn);
        return box.min.x >= -EDGE && box.max.x < EDGE
            && box.min.z >= -EDGE
            && box.max.z < EDGE
            && box.min.y >= 0
            && box.max.y < height;
    }

    /** Reject a partial row before allocating any cells. Only occupied cells consume the edit budget. */
    public List<BlockPos> blocks(Shape shape, BlockPos pin, BlockTransform turn, int height, int limit) {
        if (!fits(shape, pin, turn, height)) return null;
        Cuboid source = shape.bounds(pin);
        if (source.volume() > limit / occupied() && shape.blockCount() > limit / occupied()) return null;
        return repeat(shape.blocks(pin), source, turn);
    }

    /** Trim for a prevalidated placement, before selection clipping or symmetry. */
    public Set<BlockPos> trimBlocks(Shape shape, BlockPos pin, BlockTransform turn) {
        Shape.Type type = shape.type();
        if (!type.arched() && !type.wall()) return Set.of();
        Cuboid source = shape.bounds(pin);
        List<BlockPos> cells = new ArrayList<>();
        for (int x = 0; x < shape.width(); x++) {
            for (int y = 0; y < shape.height(); y++) {
                if (!shape.trim(x, y, 0)) continue;
                for (int z = 0; z < shape.depth(); z++)
                    cells.add(new BlockPos(source.min.x + x, source.min.y + y, source.min.z + z));
            }
        }
        return new HashSet<>(repeat(cells, source, turn));
    }

    private List<BlockPos> repeat(List<BlockPos> cells, Cuboid source, BlockTransform turn) {
        BlockPos stride = direction.unit.times(step(turn.apply(source, source)));
        int size = cells.size();
        if (!turn.identity()) cells.replaceAll(cell -> turn.apply(cell, source));
        // The first occupied shape is the template, even if the pinned bay is empty.
        if (opening == 1) cells.replaceAll(cell -> cell.add(stride));
        for (int copy = 1; copy < span(); copy++) {
            if (opening != 1 && copy + 1 == opening) continue;
            BlockPos offset = stride.times(copy);
            for (int i = 0; i < size; i++) cells.add(
                cells.get(i)
                    .add(offset));
        }
        return cells;
    }
}
