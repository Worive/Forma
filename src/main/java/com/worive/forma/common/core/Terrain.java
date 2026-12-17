package com.worive.forma.common.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Column edits for the terrain brushes. A column's height is the Y of its top terrain block. */
public final class Terrain {

    /** The height of a column without a terrain surface inside its window. */
    public static final int NONE = Integer.MIN_VALUE;
    /** Gaussian weights with a standard deviation of 1 for 0, 1, 2 and 3 axes of offset in a 3 × 3 × 3 block. */
    private static final double[] KERNEL = { 1, Math.exp(-0.5), Math.exp(-1), Math.exp(-1.5) };
    private static final double KERNEL_TOTAL = KERNEL[0] + 6 * KERNEL[1] + 12 * KERNEL[2] + 8 * KERNEL[3];
    /** How far Erode and Build up move the cut-off from half toward the blur just off flat ground. */
    private static final double INTENT_SHIFT = 0.6;
    /** Where a new solid cell copies its block from: sides first, so surface layers extend, then below, then above. */
    private static final int SURFACE_REACH = 16;
    private static final int[][] SURFACE_COLUMNS = { { 0, 0 }, { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
    private static final int[][] MATERIAL_ORDER = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 0, 1 }, { 0, 0, -1 }, { 0, -1, 0 },
        { 0, 1, 0 } };

    public enum Mode {

        SMOOTH("Smooth"),
        RAISE("Raise"),
        LOWER("Lower"),
        FLATTEN("Flatten"),
        GRAVITY("Gravity"),
        NATURALIZE("Naturalize"),
        TERRACE("Terrace"),
        TALUS("Talus"),
        ROUGHEN("Roughen"),
        BLEND("Blend"),
        RIVERBED("Riverbed");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public boolean usesFalloff() {
            return this == RAISE || this == LOWER || this == ROUGHEN || this == BLEND || this == RIVERBED;
        }
    }

    /** Percentage of the radius over which strength fades. Older brushes taper across the full radius. */
    public static final int FULL_TAPER = 100;

    public enum Falloff {

        ROUND("Round"),
        LINEAR("Linear"),
        FLAT("Flat"),
        SOFT("Soft");

        public final String label;

        Falloff(String label) {
            this.label = label;
        }

        private double scale(double weight, int taper) {
            // Keep the original squared distance for Round, including exact half-block ties.
            if (this == ROUND && taper == FULL_TAPER) return weight;
            // Distance inward from the rim, normalized to the width of the taper.
            double t = 1 - Math.sqrt(1 - weight);
            if (taper < FULL_TAPER) t = Math.min(1, t * FULL_TAPER / taper);
            return switch (this) {
                case ROUND -> t * (2 - t);
                case LINEAR -> t;
                case SOFT -> t * t * (3 - 2 * t);
                case FLAT -> 1;
            };
        }
    }

    /** Signed height changes shared by the brush overlay and the accumulated server stroke. */
    public record Profile(Mode mode, int strength, Falloff falloff, int taper) {

        public Profile(Mode mode, int strength, Falloff falloff) {
            this(mode, strength, falloff, FULL_TAPER);
        }

        public Profile {
            if (!mode.usesFalloff()) throw new IllegalArgumentException(mode.label);
            Objects.requireNonNull(falloff);
            if (taper < 1 || taper > FULL_TAPER) throw new IllegalArgumentException("Invalid brush taper");
        }

        private int displacement(int x, int z, double weight) {
            double height = strength * falloff.scale(weight, taper);
            if (mode == Mode.ROUGHEN) {
                double noise = 0.7 * Distort.noise(41, x / 5.0, 0, z / 5.0)
                    + 0.3 * Distort.noise(42, x / 2.0, 0, z / 2.0);
                return (int) Math.round(noise * height);
            }
            int offset = (int) Math.round(height);
            return mode == Mode.LOWER || mode == Mode.RIVERBED ? -offset : offset;
        }

        /** Shape containment is checked separately. Flat includes square brush corners. */
        boolean[] affectedColumns(BlockPos min, int size) {
            boolean[] active = new boolean[size * size];
            for (int dz = 0; dz < size; dz++) for (int dx = 0; dx < size; dx++) {
                active[dx + dz * size] = displacement(min.x + dx, min.z + dz, weight(dx, dz, size)) != 0;
            }
            return active;
        }
    }

    /**
     * Where smoothing settles cells the blur leaves partly solid. Keep volume cuts at half. Erode needs more solid
     * neighbors, so edges and spikes wear away, and Build up needs fewer, so seams and hollows fill.
     */
    public enum Intent {

        KEEP("Keep volume"),
        ERODE("Erode"),
        BUILD_UP("Build up");

        public final String label;

        Intent(String label) {
            this.label = label;
        }
    }

    /** The XZ columns a brush stroke covers, with each column's falloff and the Y window it reads. */
    public static final class Area {

        public final int minX;
        public final int minZ;
        public final int width;
        public final int depth;
        private final boolean[] inside;
        private final double[] weight;
        private final int[] low;
        private final int[] high;

        private Area(int minX, int minZ, int width, int depth) {
            this.minX = minX;
            this.minZ = minZ;
            this.width = width;
            this.depth = depth;
            inside = new boolean[width * depth];
            weight = new double[width * depth];
            low = new int[width * depth];
            high = new int[width * depth];
            Arrays.fill(low, Integer.MAX_VALUE);
            Arrays.fill(high, Integer.MIN_VALUE);
        }

        public int columns() {
            return width * depth;
        }

        public int x(int column) {
            return minX + column % width;
        }

        public int z(int column) {
            return minZ + column / width;
        }

        /** Whether the brush footprint covers the column. Other columns are only read as smoothing neighbors. */
        public boolean edits(int column) {
            return inside[column];
        }

        /** The lowest Y the column reads. Columns that are not read have a window from MAX_VALUE to MIN_VALUE. */
        public int low(int column) {
            return low[column];
        }

        public int high(int column) {
            return high[column];
        }
    }

    private Terrain() {}

    /** Stamps the footprint of each dab. */
    public static Area area(List<BlockPos> dabs, int size, Brush.Footprint footprint) {
        Shape shape = Brush.shape(size, footprint);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos dab : dabs) {
            Cuboid bounds = shape.bounds(dab);
            minX = Math.min(minX, bounds.min.x);
            minZ = Math.min(minZ, bounds.min.z);
            maxX = Math.max(maxX, bounds.max.x);
            maxZ = Math.max(maxZ, bounds.max.z);
        }
        Area area = new Area(minX, minZ, maxX - minX + 1, maxZ - minZ + 1);
        for (BlockPos dab : dabs) {
            Cuboid bounds = shape.bounds(dab);
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    int column = bounds.min.x + dx - minX + (bounds.min.z + dz - minZ) * area.width;
                    area.low[column] = Math.min(area.low[column], bounds.min.y);
                    area.high[column] = Math.max(area.high[column], bounds.max.y);
                    if (!shape.contains(dx, size / 2, dz)) continue;
                    area.inside[column] = true;
                    area.weight[column] = Math.max(area.weight[column], weight(dx, dz, size));
                }
            }
        }
        return area;
    }

    private static double weight(int dx, int dz, int size) {
        double nx = (2.0 * dx + 1 - size) / size;
        double nz = (2.0 * dz + 1 - size) / size;
        return Math.max(0, 1 - nx * nx - nz * nz);
    }

    public static int[] reshape(Area area, int[] heights, Mode mode, int strength, int target) {
        return reshape(area, heights, mode, strength, target, Falloff.ROUND);
    }

    /**
     * Returns the new height of each column. Raising and lowering move the brush center by {@code strength} blocks
     * with a falloff toward the edge. Roughen scales the same falloff by world-anchored noise. Flatten levels to
     * {@code target}, and Terrace snaps to the nearest step from that height (minimum two blocks). Talus moves
     * up to {@code strength} layers per column downhill. Blend grades toward the first level. Riverbed only
     * cuts toward a floor at the chosen depth below that level. Missing surfaces stay put.
     */
    public static int[] reshape(Area area, int[] heights, Mode mode, int strength, int target, Falloff falloff) {
        return reshape(area, heights, mode, strength, target, falloff, FULL_TAPER);
    }

    public static int[] reshape(Area area, int[] heights, Mode mode, int strength, int target, Falloff falloff,
        int taper) {
        Profile profile = mode.usesFalloff() ? new Profile(mode, strength, falloff, taper) : null;
        int[] result = heights.clone();
        for (int column = 0; column < result.length; column++) {
            if (!area.inside[column] || heights[column] == NONE) continue;
            if (profile != null) {
                int height = heights[column];
                double weight = area.weight[column];
                if (mode == Mode.BLEND || mode == Mode.RIVERBED) {
                    int delta = mode == Mode.BLEND ? target - height : Math.min(0, target - strength - height);
                    // Bound cuts even if the stroke crosses a cliff. Repeated river strokes stop at the same floor.
                    int distance = Math.min(strength, Math.abs(delta));
                    result[column] += Integer.signum(delta) * (int) Math.round(distance * falloff.scale(weight, taper));
                } else result[column] += profile.displacement(area.x(column), area.z(column), weight);
                continue;
            }
            if (mode == Mode.TALUS) {
                settleSlope(area, heights, result, column, strength);
                continue;
            }
            result[column] = switch (mode) {
                case FLATTEN -> target;
                case TERRACE -> {
                    int step = Math.max(2, strength);
                    yield target + Math.floorDiv(heights[column] - target + step / 2, step) * step;
                }
                default -> throw new IllegalArgumentException(mode.label + " edits blocks, not heights");
            };
        }
        return result;
    }

    /** Deposit on the steepest neighboring slope. Do not send newly deposited material on in the same pass. */
    private static void settleSlope(Area area, int[] heights, int[] result, int from, int strength) {
        int to = from;
        int x = from % area.width;
        for (int i = 1; i < SURFACE_COLUMNS.length; i++) {
            int[] side = SURFACE_COLUMNS[i];
            if (x + side[0] < 0 || x + side[0] >= area.width) continue;
            int neighbor = from + side[0] + side[1] * area.width;
            if (neighbor < 0 || neighbor >= result.length || !area.edits(neighbor) || heights[neighbor] == NONE)
                continue;
            if (heights[neighbor] + 1 < heights[from] && result[neighbor] < result[to]) to = neighbor;
        }
        int drop = heights[from] - result[to];
        if (drop < 2) return;
        int amount = Math.min(drop / 2, Math.min(strength, heights[to] + strength - result[to]));
        result[from] -= amount;
        result[to] += amount;
    }

    /** Adds the cells of a brush dab to a stroke's volume. */
    public static void addVolume(Set<BlockPos> cells, int size, Brush.Footprint footprint, BlockPos dab) {
        PlanSteps steps = new PlanSteps();
        visitVolume(steps, size, footprint, dab, cells::add);
        steps.complete();
    }

    /** Yield between cells even for a single large brush dab. */
    public static void visitVolume(PlanSteps steps, int size, Brush.Footprint footprint, BlockPos dab,
        Consumer<BlockPos> visit) {
        Shape shape = Brush.shape(size, footprint);
        Cuboid bounds = shape.bounds(dab);
        BlockPos min = bounds.min;
        steps.each(
            bounds,
            pos -> { if (shape.contains(pos.x - min.x, pos.y - min.y, pos.z - min.z)) visit.accept(pos); });
    }

    /**
     * Adds a dab's cells to a stroke's volume, mapping each cell to the dab nearest it, so an expression brush reads
     * coordinates relative to the closest brush center. The earlier dab keeps a tie.
     */
    public static void addNearest(Map<BlockPos, BlockPos> cells, int size, Brush.Footprint footprint, BlockPos dab) {
        Shape shape = Brush.shape(size, footprint);
        BlockPos min = shape.bounds(dab).min;
        for (int x = 0; x < size; x++) for (int y = 0; y < size; y++) for (int z = 0; z < size; z++) {
            if (!shape.contains(x, y, z)) continue;
            BlockPos cell = new BlockPos(min.x + x, min.y + y, min.z + z);
            cells.merge(cell, dab, (old, next) -> distance(cell, next) < distance(cell, old) ? next : old);
        }
    }

    private static long distance(BlockPos a, BlockPos b) {
        long dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Smooths terrain in 3D. Each pass blurs how solid every cell of {@code inside} is with a Gaussian 3 × 3 × 3
     * kernel, and cells end up solid where that is over the intent's {@link #threshold}, so spikes, cliffs,
     * overhangs and gaps such as river beds round off by more with each pass while flat ground stays. {@code solid}
     * gives a cell's block when it is
     * terrain, or null when it is empty. Cells outside {@code inside} never change. Returns each changed cell with its
     * new block, or null where it clears. A new solid cell copies a solid neighbor, sides first, and a top uncovered
     * by the smoothing takes the surface block that covered it.
     */
    public static <T> Map<BlockPos, T> smooth(Set<BlockPos> inside, Function<BlockPos, T> solid, int passes,
        Intent intent) {
        PlanSteps steps = new PlanSteps();
        Map<BlockPos, T> changes = new HashMap<>();
        smooth(steps, inside, solid, passes, intent, changes::put);
        steps.complete();
        return changes;
    }

    /** Each step handles one cell. Both buffers keep the original halo across all passes. */
    public static <T> void smooth(PlanSteps steps, Set<BlockPos> inside, Function<BlockPos, T> solid, int passes,
        Intent intent, BiConsumer<BlockPos, T> changed) {
        Map<BlockPos, T> original = new HashMap<>();
        Map<BlockPos, T> result = new HashMap<>();
        Map<BlockPos, double[]> field = new HashMap<>();
        steps.each(inside, pos -> {
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos cell = new BlockPos(pos.x + dx, pos.y + dy, pos.z + dz);
                if (field.containsKey(cell)) continue;
                T block = solid.apply(cell);
                if (block != null) {
                    original.put(cell, block);
                    result.put(cell, block);
                }
                field.put(cell, block == null ? new double[2] : new double[] { 1, 1 });
            }
        });
        for (int pass = 0; pass < passes; pass++) {
            int read = pass & 1;
            steps.each(inside, pos -> {
                double sum = 0;
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) sum += KERNEL[Math.abs(dx) + Math.abs(dy) + Math.abs(dz)]
                        * field.get(new BlockPos(pos.x + dx, pos.y + dy, pos.z + dz))[read];
                field.get(pos)[1 - read] = sum / KERNEL_TOTAL;
            });
        }
        double threshold = threshold(intent, passes);
        Growth<T> growth = new Growth<>(result);
        steps.each(inside, pos -> {
            double value = field.get(pos)[passes & 1];
            boolean was = original.containsKey(pos);
            boolean becomes = value > threshold + 1e-9 || was && value >= threshold - 1e-9;
            if (becomes && !was) growth.pending.add(pos);
            else if (!becomes && was) result.remove(pos);
        });
        steps.until(growth::step);
        steps.each(inside, pos -> {
            BlockPos above = new BlockPos(pos.x, pos.y + 1, pos.z);
            if (!result.containsKey(pos) || result.containsKey(above)
                || original.containsKey(pos) && !original.containsKey(above)) return;
            T surface = surfaceNear(original, pos);
            if (surface != null) result.put(pos, surface);
        });
        steps.each(inside, pos -> {
            T after = result.get(pos);
            if (!Objects.equals(original.get(pos), after)) changed.accept(pos, after);
        });
    }

    /** Propagate materials one layer at a time. Never read a neighbor from the same layer. */
    private static final class Growth<T> {

        final Map<BlockPos, T> result;
        final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        final ArrayDeque<Map.Entry<BlockPos, T>> ready = new ArrayDeque<>();
        int remaining;
        boolean applying;

        Growth(Map<BlockPos, T> result) {
            this.result = result;
        }

        boolean step() {
            if (applying) {
                Map.Entry<BlockPos, T> entry = ready.remove();
                result.put(entry.getKey(), entry.getValue());
                applying = !ready.isEmpty();
                return pending.isEmpty() && !applying;
            }
            if (pending.isEmpty()) return true;
            if (remaining == 0) remaining = pending.size();
            BlockPos pos = pending.remove();
            T block = material(result, pos);
            if (block == null) pending.add(pos);
            else {
                ready.add(Map.entry(pos, block));
            }
            if (--remaining != 0) return false;
            applying = !ready.isEmpty();
            return !applying;
        }
    }

    /**
     * The solid fraction a cell needs to end up solid. Erode and Build up shift it from half by a part of the gap
     * between half and the blurred air just above flat ground after the same passes, so flat ground never moves.
     */
    static double threshold(Intent intent, int passes) {
        if (intent == Intent.KEEP) return 0.5;
        // A column through flat ground: solid up to the middle, with ends the passes cannot reach from the middle.
        double side = (KERNEL[1] + 4 * KERNEL[2] + 4 * KERNEL[3]) / KERNEL_TOTAL;
        double[] column = new double[2 * passes + 4];
        int air = passes + 2;
        Arrays.fill(column, 0, air, 1);
        for (int pass = 0; pass < passes; pass++) {
            double[] next = column.clone();
            for (int y = 1; y < column.length - 1; y++)
                next[y] = side * (column[y - 1] + column[y + 1]) + (1 - 2 * side) * column[y];
            column = next;
        }
        double shift = INTENT_SHIFT * (0.5 - column[air]);
        return intent == Intent.ERODE ? 0.5 + shift : 0.5 - shift;
    }

    /** The block of the closest original surface cell in the column or beside it, up or down to SURFACE_REACH. */
    private static <T> T surfaceNear(Map<BlockPos, T> original, BlockPos pos) {
        for (int step = 0; step <= 2 * SURFACE_REACH; step++) {
            int dy = (step + 1) / 2 * (step % 2 == 0 ? -1 : 1);
            for (int[] side : SURFACE_COLUMNS) {
                BlockPos cell = new BlockPos(pos.x + side[0], pos.y + dy, pos.z + side[1]);
                if (original.containsKey(cell) && !original.containsKey(new BlockPos(cell.x, cell.y + 1, cell.z)))
                    return original.get(cell);
            }
        }
        return null;
    }

    private static <T> T material(Map<BlockPos, T> solid, BlockPos pos) {
        for (int[] o : MATERIAL_ORDER) {
            T block = solid.get(new BlockPos(pos.x + o[0], pos.y + o[1], pos.z + o[2]));
            if (block != null) return block;
        }
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            T block = solid.get(new BlockPos(pos.x + dx, pos.y + dy, pos.z + dz));
            if (block != null) return block;
        }
        return null;
    }

    /**
     * The cells of every cluster of touching {@code tree} cells, diagonals included, in which no cell is
     * {@code anchored}. Such clusters float.
     */
    public static Set<BlockPos> floating(Set<BlockPos> tree, Predicate<BlockPos> anchored) {
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> result = new HashSet<>();
        for (BlockPos start : tree) {
            if (!seen.add(start)) continue;
            List<BlockPos> cluster = new ArrayList<>();
            cluster.add(start);
            boolean held = false;
            for (int i = 0; i < cluster.size(); i++) {
                BlockPos pos = cluster.get(i);
                held |= anchored.test(pos);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    BlockPos next = new BlockPos(pos.x + dx, pos.y + dy, pos.z + dz);
                    if (tree.contains(next) && seen.add(next)) cluster.add(next);
                }
            }
            if (!held) result.addAll(cluster);
        }
        return result;
    }

    /**
     * Layers a column's ground, listed from the bottom up. Returns each cell's depth below the top of its run of
     * ground, so 0 is the exposed top (grass), 1 to 3 is dirt and deeper is stone, or -1 where the cell is not ground.
     */
    public static int[] naturalLevels(boolean[] ground) {
        int[] levels = new int[ground.length];
        int level = -1;
        for (int y = ground.length - 1; y >= 0; y--) levels[y] = ground[y] ? ++level : (level = -1);
        return levels;
    }

    /**
     * Drops the filled cells of a column, listed from the bottom up, onto the cells below them. Returns the index of
     * the cell that ends up at each position, or -1 for air. Fixed cells stay in place and hold up the cells above.
     */
    public static int[] fall(boolean[] filled, boolean[] fixed) {
        int[] result = new int[filled.length];
        Arrays.fill(result, -1);
        int floor = 0;
        for (int y = 0; y < filled.length; y++) {
            if (fixed[y]) {
                result[y] = y;
                floor = y + 1;
            } else if (filled[y]) {
                result[floor++] = y;
            }
        }
        return result;
    }

    /**
     * Drops the loose cells of a column, listed from the bottom up, through passable cells such as air and liquids
     * onto the first other cell below them, like sand settling. Returns the index of the cell that ends up at each
     * position, or -1 for air where a loose cell left. A landing cell replaces the passable cell it lands in, and
     * every other cell stays in place.
     */
    public static int[] settle(boolean[] loose, boolean[] passable) {
        int[] result = new int[loose.length];
        int floor = 0;
        for (int y = 0; y < loose.length; y++) {
            result[y] = loose[y] ? -1 : y;
            if (loose[y]) result[floor++] = y;
            else if (!passable[y]) floor = y + 1;
        }
        return result;
    }
}
