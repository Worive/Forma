package com.worive.forma.common.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

/** Snapshots an operation in world coordinates before it leaves the editor thread. Every request is nested here. */
public sealed interface BuildRequest {

    /** A role may span several materials and two roles may have the same destination. */
    record Recolor(List<Row> rows) implements BuildRequest {

        public record Row(BlockVariant source, BlockVariant target, List<BlockPos> positions, boolean parts) {

            public Row(BlockVariant source, BlockVariant target, List<BlockPos> positions) {
                this(source, target, positions, false);
            }

            public Row {
                if (source == null || target == null || positions.isEmpty())
                    throw new IllegalArgumentException("Invalid recolor row");
                positions = List.copyOf(positions);
            }
        }

        public Recolor {
            rows = List.copyOf(rows);
            if (rows.isEmpty()) throw new IllegalArgumentException("No recolor changes");
            Set<BlockPos> seen = new java.util.HashSet<>();
            Map<BlockPos, Set<BlockVariant>> parts = new LinkedHashMap<>();
            int count = 0;
            for (Row row : rows) for (BlockPos pos : row.positions()) {
                boolean unique = row.parts()
                    ? !seen.contains(pos) && parts.computeIfAbsent(pos, p -> new LinkedHashSet<>())
                        .add(row.source())
                    : !parts.containsKey(pos) && seen.add(pos);
                if (!unique || ++count > EditCodec.MAX_ITEMS)
                    throw new IllegalArgumentException("Duplicate or excess recolor positions");
            }
        }
    }

    record Material(BlockVariant block, String name) {}

    /** What Paste, Move, and Stack do with copied blocks that hold block entity data, like chests and machines. */
    enum BlockEntities {

        WITH_DATA("With data"),
        BLOCK_ONLY("Block only"),
        SKIP("Skip");

        public final String title;

        BlockEntities(String title) {
            this.title = title;
        }
    }

    /** Whether Paste, Move, and Stack carry the entities inside the copied boxes, like item frames and mobs. */
    enum Entities {

        INCLUDE("Include"),
        SKIP("Skip");

        public final String title;

        Entities(String title) {
            this.title = title;
        }
    }

    /** Fills a disjoint selection. NEAREST uses surrounding blocks as its pattern and accepts a null pattern. */
    record Fill(List<Cuboid> selection, OutputPattern pattern, Mode mode) implements BuildRequest {

        public enum Mode {

            VOLUME("Fill"),
            WALLS("Walls"),
            FACES("Faces"),
            TOP("Top"),
            BOTTOM("Bottom"),
            CENTER("Center"),
            OVERLAY("Overlay"),
            NEAREST("Nearest");

            public final String title;

            Mode(String title) {
                this.title = title;
            }
        }

        public Fill(List<Cuboid> selection, Material material) {
            this(selection, material, Mode.VOLUME);
        }

        public Fill(List<Cuboid> selection, Material material, Mode mode) {
            this(selection, new OutputPattern(material), mode);
        }

        public Fill {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(mode);
            if (mode != Mode.NEAREST) Objects.requireNonNull(pattern);
        }
    }

    /** Replaces matching blocks, optionally keeping orientation when the two block families are compatible. */
    record Replace(List<Cuboid> selection, List<BlockMask.Entry> sources, OutputPattern pattern,
        boolean keepOrientation, boolean paired) implements BuildRequest {

        public Replace(List<Cuboid> selection, List<BlockMask.Entry> sources, OutputPattern pattern,
            boolean keepOrientation) {
            this(selection, sources, pattern, keepOrientation, false);
        }

        public Replace(List<Cuboid> selection, List<BlockMask.Entry> sources, Material material) {
            this(selection, sources, new OutputPattern(material));
        }

        public Replace(List<Cuboid> selection, List<BlockMask.Entry> sources, OutputPattern pattern) {
            this(selection, sources, pattern, false);
        }

        public Replace {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            sources = Collections.unmodifiableList(new ArrayList<>(sources));
            if (paired && (sources.isEmpty() || sources.size() != pattern.entries()
                .size()
                || sources.stream()
                    .anyMatch(BlockMask.Entry::anyMetadata)
                || new LinkedHashSet<>(sources).size() != sources.size()))
                throw new IllegalArgumentException("Pair each exact source with one output");
        }

        /** Each original source is matched once, even when one output is another row's source. */
        public int sourceRow(String registry, int metadata) {
            for (int i = 0; i < sources.size(); i++) if (sources.get(i)
                .matches(registry, metadata)) return i;
            return -1;
        }
    }

    /**
     * Erases a selection or a bounded area around a pinned block. Above and Below clear a square of the radius over
     * {@code height} layers beyond the target. REPLACE_NEAR is only an editor mode: it is sent as a Replace.
     */
    record Erase(List<Cuboid> selection, BlockPos target, int radius, Mode mode, BlockVariant filter, int height)
        implements BuildRequest {

        public static final int MAX_RADIUS = 24;
        public static final int MAX_HEIGHT = 64;

        public enum Mode {
            REGION,
            SINGLE,
            RADIUS,
            CONNECTED,
            ABOVE,
            BELOW,
            REPLACE_NEAR
        }

        public Erase(List<Cuboid> selection, BlockPos target, int radius, Mode mode, BlockVariant filter) {
            this(selection, target, radius, mode, filter, 0);
        }

        public Erase {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(mode);
        }
    }

    /** Fills air below a pinned seed, or replaces connected blocks of the seed's exact variant. */
    record Flood(BlockPos seed, int radius, int depth, Mode mode, Material material) implements BuildRequest {

        public static final int MAX_RANGE = 64;

        public enum Mode {
            DOWNWARD,
            RECURSIVE,
            MATCHING
        }
    }

    /** Drains connected liquid from a pinned seed, or makes flowing liquid still in a selection or around a seed. */
    record Liquids(List<Cuboid> selection, BlockPos seed, int radius, int depth, Mode mode, boolean removeFlowing)
        implements BuildRequest {

        public enum Mode {
            DRAIN,
            STILL
        }

        public Liquids {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(mode);
        }
    }

    /** Places a still source and falling-level liquid below an air pin until the requested length or first support. */
    record Waterfall(BlockPos top, int length, boolean lava) implements BuildRequest {}

    /** Changes surface blocks in a selection, or in a cylinder around the pinned seed when no boxes are supplied. */
    record Surface(List<Cuboid> selection, BlockPos seed, int radius, int depth, Mode mode) implements BuildRequest {

        public enum Mode {

            SNOW("Add snow"),
            THAW("Thaw"),
            GREEN("Green dirt"),
            EXTINGUISH("Extinguish"),
            NATURALIZE("Naturalize");

            public final String title;

            Mode(String title) {
                this.title = title;
            }
        }

        public Surface {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(mode);
        }
    }

    /** Plants in eligible columns of a selection. Density is a percentage of eligible sites. */
    record Vegetation(List<Cuboid> selection, Plant plant, int density, long seed) implements BuildRequest {

        public enum Plant {

            OAK("Oak"),
            BIG_OAK("Big oak"),
            BIRCH("Birch"),
            SPRUCE("Spruce"),
            JUNGLE("Jungle"),
            DARK_OAK("Dark oak"),
            ACACIA("Acacia"),
            SWAMP("Swamp"),
            RED_MUSHROOM("Red mushroom"),
            BROWN_MUSHROOM("Brown mushroom"),
            GRASS("Grass"),
            FLOWERS("Flowers"),
            PUMPKINS("Pumpkins"),
            WOODS("Mixed woods"),
            MEADOW("Meadow");

            public final String title;

            Plant(String title) {
                this.title = title;
            }

            public boolean tree() {
                return ordinal() < GRASS.ordinal() || this == WOODS;
            }
        }

        public Vegetation {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(plant);
        }

        /**
         * The blocks of the plant rooted at {@code base}, or an empty map when the density roll skips its column. The
         * editor preview and the server share it, so the preview shows exactly what the same seed plants.
         */
        public Map<BlockPos, BlockVariant> plantAt(BlockPos base) {
            Random random = new Random(seed ^ base.x * 341873128712L ^ base.z * 132897987541L);
            Plant species = plant;
            int chance = density;
            if (plant == Plant.WOODS || plant == Plant.MEADOW) {
                // Sample two independent fields so a change of species need not create a clearing.
                double cover = Distort.noise(seed, base.x / 9.0, 0, base.z / 9.0);
                chance += (int) Math.round(cover * Math.min(density, 100 - density));
                double region = Distort.noise(seed + 1, base.x / 12.0, 0, base.z / 12.0);
                if (plant == Plant.WOODS)
                    species = region < -0.25 ? Plant.SPRUCE : region > 0.25 ? Plant.BIRCH : Plant.OAK;
                else species = region > 0.12 ? Plant.FLOWERS : Plant.GRASS;
            }
            if (random.nextInt(100) >= chance) return Collections.emptyMap();
            if (!species.tree()) {
                BlockVariant block = switch (species) {
                    case GRASS -> new BlockVariant("minecraft:tallgrass", 1);
                    case FLOWERS -> new BlockVariant(
                        random.nextBoolean() ? "minecraft:yellow_flower" : "minecraft:red_flower",
                        0);
                    case PUMPKINS -> new BlockVariant("minecraft:pumpkin", random.nextInt(4));
                    default -> throw new IllegalArgumentException(plant.name());
                };
                return Collections.singletonMap(base, block);
            }
            Map<BlockPos, BlockVariant> blocks = new LinkedHashMap<>();
            // Player-placed leaves do not decay. Leaves go in first so logs replace them where they overlap.
            switch (species) {
                case OAK, BIRCH -> {
                    boolean birch = species == Plant.BIRCH;
                    int height = (birch ? 5 : 4) + random.nextInt(3);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves", (birch ? 2 : 0) | 4);
                    BlockVariant log = new BlockVariant("minecraft:log", birch ? 2 : 0);
                    for (int dy = height - 3; dy <= height; dy++) {
                        int width = dy >= height - 1 ? 1 : 2;
                        for (int dx = -width; dx <= width; dx++) {
                            for (int dz = -width; dz <= width; dz++) {
                                if (Math.abs(dx) == width && Math.abs(dz) == width) continue;
                                blocks.put(base.add(new BlockPos(dx, dy, dz)), leaves);
                            }
                        }
                    }
                    trunk(blocks, base, 0, 0, height, log);
                }
                case BIG_OAK -> {
                    int height = 9 + random.nextInt(4);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves", 4);
                    BlockVariant log = new BlockVariant("minecraft:log", 0);
                    int[] radii = { 4, 4, 3, 2, 1 };
                    for (int i = 0; i < radii.length; i++)
                        disc(blocks, base, 0, 0, height - 3 + i - 1, radii[i], leaves);
                    disc(blocks, base, 0, 0, height - 5, 2, leaves);
                    for (int corner = 0; corner < 4; corner++) {
                        if (random.nextBoolean()) continue;
                        int sx = (corner & 1) * 2 - 1, sz = (corner >> 1) * 2 - 1;
                        blocks.put(base.add(new BlockPos(sx, height - 5, sz)), log);
                        blocks.put(base.add(new BlockPos(2 * sx, height - 4, 2 * sz)), log);
                    }
                    trunk(blocks, base, 0, 0, height, log);
                }
                case SPRUCE -> {
                    int height = 6 + random.nextInt(5);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves", 1 | 4);
                    for (int k = 0; k <= height - 1; k++) {
                        int radius = k <= 5 ? (k + 1) / 2 : 2 + k % 2;
                        disc(blocks, base, 0, 0, height + 1 - k, radius, leaves);
                    }
                    trunk(blocks, base, 0, 0, height, new BlockVariant("minecraft:log", 1));
                }
                case JUNGLE -> {
                    int height = 7 + random.nextInt(5);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves", 3 | 4);
                    int[] radii = { 1, 2, 3, 3, 2 };
                    for (int i = 0; i < radii.length; i++) disc(blocks, base, 0, 0, height + 1 - i, radii[i], leaves);
                    trunk(blocks, base, 0, 0, height, new BlockVariant("minecraft:log", 3));
                }
                case DARK_OAK -> {
                    int height = 6 + random.nextInt(3);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves2", 1 | 4);
                    BlockVariant log = new BlockVariant("minecraft:log2", 1);
                    // The 2 × 2 trunk is centered half a block toward +x and +z.
                    int[] radii = { 2, 3, 3, 2 };
                    for (int i = 0; i < radii.length; i++) {
                        for (int dx = -3; dx <= 4; dx++) {
                            for (int dz = -3; dz <= 4; dz++) {
                                double rx = dx - 0.5, rz = dz - 0.5;
                                if (rx * rx + rz * rz <= radii[i] * radii[i])
                                    blocks.put(base.add(new BlockPos(dx, height + 1 - i, dz)), leaves);
                            }
                        }
                    }
                    for (int dx = 0; dx <= 1; dx++)
                        for (int dz = 0; dz <= 1; dz++) trunk(blocks, base, dx, dz, height, log);
                }
                case ACACIA -> {
                    int straight = 3 + random.nextInt(2);
                    int leaning = 2 + random.nextInt(2);
                    int dir = random.nextInt(4);
                    int sx = dir == 0 ? 1 : dir == 1 ? -1 : 0, sz = dir == 2 ? 1 : dir == 3 ? -1 : 0;
                    BlockVariant leaves = new BlockVariant("minecraft:leaves2", 4);
                    BlockVariant log = new BlockVariant("minecraft:log2", 0);
                    int topX = sx * leaning, topY = straight + leaning - 1, topZ = sz * leaning;
                    disc(blocks, base, topX, topZ, topY, 3, leaves);
                    disc(blocks, base, topX, topZ, topY + 1, 2, leaves);
                    trunk(blocks, base, 0, 0, straight, log);
                    for (int i = 1; i <= leaning; i++)
                        blocks.put(base.add(new BlockPos(sx * i, straight + i - 1, sz * i)), log);
                }
                case SWAMP -> {
                    int height = 5 + random.nextInt(4);
                    BlockVariant leaves = new BlockVariant("minecraft:leaves", 4);
                    int[] radii = { 1, 2, 3, 3 };
                    for (int i = 0; i < radii.length; i++) disc(blocks, base, 0, 0, height + 1 - i, radii[i], leaves);
                    trunk(blocks, base, 0, 0, height, new BlockVariant("minecraft:log", 0));
                }
                case RED_MUSHROOM, BROWN_MUSHROOM -> {
                    boolean red = species == Plant.RED_MUSHROOM;
                    String name = red ? "minecraft:red_mushroom_block" : "minecraft:brown_mushroom_block";
                    int height = 4 + random.nextInt(3);
                    // Meta 14 is all cap, 10 is stem.
                    BlockVariant cap = new BlockVariant(name, 14);
                    disc(blocks, base, 0, 0, height, red ? 2 : 3, cap);
                    if (red) {
                        for (int dy = height - 2; dy < height; dy++)
                            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                                if (Math.max(Math.abs(dx), Math.abs(dz)) == 3 && Math.abs(dx) + Math.abs(dz) < 6)
                                    blocks.put(base.add(new BlockPos(dx, dy, dz)), cap);
                    }
                    trunk(blocks, base, 0, 0, height, new BlockVariant(name, 10));
                }
                default -> throw new IllegalArgumentException(plant.name());
            }
            return blocks;
        }

        private static void trunk(Map<BlockPos, BlockVariant> blocks, BlockPos base, int dx, int dz, int height,
            BlockVariant log) {
            for (int dy = 0; dy < height; dy++) blocks.put(base.add(new BlockPos(dx, dy, dz)), log);
        }

        /** A rounded layer of leaves around a column offset from the base. */
        private static void disc(Map<BlockPos, BlockVariant> blocks, BlockPos base, int cx, int cz, int dy, int radius,
            BlockVariant leaves) {
            for (int dx = -radius; dx <= radius; dx++)
                for (int dz = -radius; dz <= radius; dz++) if (dx * dx + dz * dz <= radius * radius + 1)
                    blocks.put(base.add(new BlockPos(cx + dx, dy, cz + dz)), leaves);
        }
    }

    /**
     * Places copies of the sources over the exposed ground of a selection as one history entry, with their block
     * entities, and their entities when {@code entities} is Include. A foundation extends each copy's bottom layer down
     * to the ground.
     */
    record ScatterSchematics(List<Cuboid> selection, List<BlockClipboard> sources, Scatter.Settings settings,
        boolean foundation, Entities entities) implements BuildRequest {

        public static final int MAX_SOURCES = 8;

        public ScatterSchematics {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            sources = List.copyOf(sources);
            Objects.requireNonNull(settings);
            Objects.requireNonNull(entities);
        }
    }

    /**
     * Recalculates derived light from the current blocks when the level is {@link #RECALCULATE}, or sets the channel
     * to a level from 0 to 15. Propagation may reach beyond the selected positions.
     */
    record Relight(List<Cuboid> selection, Channel channel, int level) implements BuildRequest {

        public static final int RECALCULATE = -1;
        public static final int MAX_LEVEL = 15;

        public Relight(List<Cuboid> selection, Channel channel) {
            this(selection, channel, RECALCULATE);
        }

        public enum Channel {

            BOTH("Both"),
            BLOCK("Block"),
            SKY("Sky");

            public final String title;

            Channel(String title) {
                this.title = title;
            }
        }

        public Relight {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(channel);
        }
    }

    /** Drops sand, gravel, and other loose blocks in the selected columns onto the first support below them. */
    record Settle(List<Cuboid> selection) implements BuildRequest {

        public Settle {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /** Removes connected log and leaf clusters in the selection that no ground or tree outside it holds up. */
    record RemoveFloatingTrees(List<Cuboid> selection) implements BuildRequest {

        public RemoveFloatingTrees {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /** Removes unsupported vanilla signs, ladders, and torches in the region as an undoable edit. */
    record RemoveUnsupported(List<Cuboid> selection) implements BuildRequest {

        public RemoveUnsupported {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /** Runs the terrain smoothing of the Smooth brush over every block of a selection for a number of passes. */
    record SmoothSelection(List<Cuboid> selection, int passes, boolean naturalOnly, Terrain.Intent intent)
        implements BuildRequest {

        public static final int MAX_CELLS = 1 << 20;

        public SmoothSelection {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(intent);
        }
    }

    /** Applies a placement edit, then settles loose blocks in the columns it changed, as one history entry. */
    record SettleAfter(BuildRequest edit) implements BuildRequest {

        public SettleAfter {
            Objects.requireNonNull(edit);
        }
    }

    /** Applies a block-writing edit only where the mask allows changing the block already there. */
    record Masked(BuildRequest edit, BlockMask mask) implements BuildRequest {

        public Masked {
            Objects.requireNonNull(edit);
            Objects.requireNonNull(mask);
        }
    }

    /** Copies a disjoint list of inclusive selection boxes, and the entities inside them, to a clipboard. */
    record Copy(List<Cuboid> selection) implements BuildRequest {

        public Copy {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /** Replaces the interior of a disjoint selection while retaining the shell. Null material carves air. */
    record Hollow(List<Cuboid> selection, int thickness, Material material) implements BuildRequest {

        public static final int MAX_THICKNESS = 32;

        public Hollow {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /**
     * Places a clipboard with its minimum corner at the anchor, turned and mirrored about its middle like Move. Air
     * cells of the copied region clear the destination only when {@code pasteAir} is set.
     */
    record Paste(BlockClipboard clipboard, BlockPos anchor, BlockTransform transform, boolean pasteAir,
        BlockEntities blockEntities, Entities entities, boolean emptyOnly, Map<BlockPos, BlockVariant> reviewedClears)
        implements BuildRequest {

        /** A null review denotes a direct API paste. An empty review authorizes no removals. */
        public Paste(BlockClipboard clipboard, BlockPos anchor, BlockTransform transform, boolean pasteAir,
            BlockEntities blockEntities, Entities entities, boolean emptyOnly) {
            this(clipboard, anchor, transform, pasteAir, blockEntities, entities, emptyOnly, null);
        }

        public Paste(BlockClipboard clipboard, BlockPos anchor, BlockTransform transform, boolean pasteAir,
            BlockEntities blockEntities, Entities entities) {
            this(clipboard, anchor, transform, pasteAir, blockEntities, entities, false);
        }

        public Paste(BlockClipboard clipboard, BlockPos anchor) {
            this(clipboard, anchor, BlockTransform.NONE, false, BlockEntities.WITH_DATA, Entities.SKIP);
        }

        public Paste {
            if (reviewedClears != null) {
                if (!pasteAir) throw new IllegalArgumentException("Only Paste air reviews removals");
                reviewedClears = Map.copyOf(reviewedClears);
            }
            if (emptyOnly && (pasteAir || blockEntities != BlockEntities.SKIP || entities != Entities.SKIP))
                throw new IllegalArgumentException("Automatic stamps require blocks only");
            Objects.requireNonNull(transform);
            Objects.requireNonNull(blockEntities);
            Objects.requireNonNull(entities);
        }
    }

    /**
     * A line of copies. Offset is the regular step or, when distributed, the entire run to the final corner.
     * Count excludes the source and is per side. Rounding can put several samples in the same cell.
     */
    record Stack(List<Cuboid> selection, BlockPos offset, int copies, boolean bothSides, boolean skipAir,
        BlockEntities blockEntities, Entities entities, boolean distributed) implements BuildRequest {

        public static final int MAX_COPIES = 32;
        /** Largest step along each axis. */
        public static final int MAX_STEP = 1024;
        private static final BlockPos ZERO = new BlockPos(0, 0, 0);

        public Stack(List<Cuboid> selection, BlockPos step, int copies, boolean bothSides, boolean skipAir,
            BlockEntities blockEntities, Entities entities) {
            this(selection, step, copies, bothSides, skipAir, blockEntities, entities, false);
        }

        public Stack {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(offset);
            Objects.requireNonNull(blockEntities);
            Objects.requireNonNull(entities);
        }

        public BlockPos step() {
            return distributed ? first(offset, copies) : offset;
        }

        public List<BlockPos> offsets() {
            return distributed ? distribute(offset, copies, bothSides) : offsets(offset, copies, bothSides);
        }

        /** First distinct copy, where the drag handle sits. */
        public static BlockPos first(BlockPos run, int copies) {
            for (int i = 1; i <= copies; i++) {
                BlockPos point = interpolate(run, i, copies);
                if (!point.equals(ZERO)) return point;
            }
            return ZERO;
        }

        /** Sample the full run at each fraction, rounding ties away from zero so opposite sides mirror exactly. */
        public static List<BlockPos> distribute(BlockPos run, int copies, boolean bothSides) {
            if (copies <= 0 || run.equals(ZERO)) return List.of();
            List<BlockPos> result = new ArrayList<>();
            BlockPos previous = ZERO;
            for (int i = bothSides ? -copies : 1; i <= copies; i++) {
                BlockPos point = interpolate(run, i, copies);
                // Each axis is monotonic. Repeated samples are always consecutive.
                if (!point.equals(ZERO) && !point.equals(previous)) result.add(point);
                previous = point;
            }
            return result;
        }

        private static BlockPos interpolate(BlockPos run, int index, int copies) {
            return new BlockPos(
                fraction(run.x, index, copies),
                fraction(run.y, index, copies),
                fraction(run.z, index, copies));
        }

        private static int fraction(int distance, int index, int copies) {
            long product = (long) distance * index;
            int value = (int) ((Math.abs(product) + copies / 2) / copies);
            return product < 0 ? -value : value;
        }

        public static boolean withinStepLimit(BlockPos offset, int intervals) {
            long limit = (long) MAX_STEP * intervals;
            return Math.abs((long) offset.x) <= limit && Math.abs((long) offset.y) <= limit
                && Math.abs((long) offset.z) <= limit;
        }

        /** The offset of every copy, from the farthest negative one to the farthest positive one. */
        public static List<BlockPos> offsets(BlockPos step, int copies, boolean bothSides) {
            if (step.equals(ZERO)) return List.of();
            List<BlockPos> offsets = new ArrayList<>();
            for (int copy = bothSides ? -copies : 1; copy <= copies; copy++) {
                if (copy != 0) offsets.add(step.times(copy));
            }
            return offsets;
        }

        /** The step that places a copy right next to the source on one side of an axis. */
        public static BlockPos adjacent(Cuboid source, int axis, boolean negative) {
            int sign = negative ? -1 : 1;
            return switch (axis) {
                case 0 -> new BlockPos(sign * (source.max.x - source.min.x + 1), 0, 0);
                case 1 -> new BlockPos(0, sign * (source.max.y - source.min.y + 1), 0);
                case 2 -> new BlockPos(0, 0, sign * (source.max.z - source.min.z + 1));
                default -> throw new IllegalArgumentException("Invalid stack axis");
            };
        }

        public static boolean inWorld(Cuboid box, int worldHeight) {
            return inWorld(box.min, worldHeight) && inWorld(box.max, worldHeight);
        }

        public static boolean inWorld(BlockPos pos, int worldHeight) {
            return pos.y >= 0 && pos.y < worldHeight
                && pos.x >= -30_000_000
                && pos.x < 30_000_000
                && pos.z >= -30_000_000
                && pos.z < 30_000_000;
        }

        /** Largest copy count per side whose copies all fit in the world. */
        public static int maxCopies(Cuboid source, BlockPos step, boolean bothSides, int worldHeight) {
            for (int copy = 1; copy <= MAX_COPIES; copy++) {
                BlockPos forward = new BlockPos(step.x * copy, step.y * copy, step.z * copy);
                BlockPos back = new BlockPos(-forward.x, -forward.y, -forward.z);
                if (!inWorld(source.translated(forward), worldHeight)
                    || bothSides && !inWorld(source.translated(back), worldHeight)) return copy - 1;
            }
            return MAX_COPIES;
        }
    }

    /**
     * Stacks a disjoint selection around an axis through the middle of {@code pivot}: rotated copies, or with
     * {@code sweep} a revolve through {@code degrees}. {@link Revolve} places the cells.
     */
    record StackAround(List<Cuboid> selection, BlockPos pivot, boolean sweep, int copies, int rise, int degrees,
        boolean skipAir, BlockEntities blockEntities, Revolve.Axis axis) implements BuildRequest {

        public StackAround(List<Cuboid> selection, BlockPos pivot, boolean sweep, int copies, int rise, int degrees,
            boolean skipAir, BlockEntities blockEntities) {
            this(selection, pivot, sweep, copies, rise, degrees, skipAir, blockEntities, Revolve.Axis.Y);
        }

        public StackAround {
            Objects.requireNonNull(axis);
            selection = List.copyOf(selection);
            Objects.requireNonNull(pivot);
            Objects.requireNonNull(blockEntities);
        }

        public Map<BlockPos, Revolve.Landing> landings(Set<BlockPos> source) {
            return axis.landings(source, pivot, sweep, copies, rise, degrees);
        }

        public String problem(int height) {
            if (!Stack.inWorld(pivot, height)) return "Stack axis is outside the world";
            if (!sweep && (copies < 1 || copies > Stack.MAX_COPIES)) return "Invalid copy count";
            long volume = 0;
            for (Cuboid box : selection) {
                if (!Stack.inWorld(box, height)) return "Selection outside the world";
                volume += box.volume();
                if (volume > Revolve.MAX_CELLS) return Revolve.TOO_LARGE;
            }
            return "";
        }
    }

    /** Turns, mirrors, then moves selected blocks by an offset, and fills vacated cells with air. */
    record Move(List<Cuboid> selection, BlockPos offset, BlockTransform transform, boolean skipAir,
        BlockEntities blockEntities, Entities entities) implements BuildRequest {

        /** Largest offset along each axis. */
        public static final int MAX_DISTANCE = 1024;

        public Move {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(offset);
            Objects.requireNonNull(transform);
            Objects.requireNonNull(blockEntities);
            Objects.requireNonNull(entities);
        }
    }

    /**
     * Places the exact cells produced by the editor's shape and selection geometry. Cells listed in {@code variants},
     * such as a path's stairs or a pin's own material, take that block instead of {@code material}.
     */
    record PlaceShape(List<BlockPos> blocks, Material material, Map<BlockPos, BlockVariant> variants, long revisionOf,
        long shapeId, String recipe) implements BuildRequest {

        public static final int MAX_RECIPE = 16384;

        public PlaceShape(List<BlockPos> blocks, Material material, Map<BlockPos, BlockVariant> variants,
            long revisionOf, long shapeId) {
            this(blocks, material, variants, revisionOf, shapeId, "");
        }

        /** Bound the extra position index used to compare an existing build to its replacement. */
        public static final int MAX_REVISION_CELLS = 131_072;

        public PlaceShape(List<BlockPos> blocks, Material material, Map<BlockPos, BlockVariant> variants) {
            this(blocks, material, variants, 0, 0);
        }

        public boolean revise() {
            return revisionOf != 0;
        }

        public PlaceShape {
            if (recipe.length() > MAX_RECIPE || !recipe.isEmpty() && shapeId == 0)
                throw new IllegalArgumentException("Invalid build recipe");
            blocks = Collections.unmodifiableList(new ArrayList<>(blocks));
            variants = Map.copyOf(variants);
        }

        public PlaceShape(List<BlockPos> blocks, Material material) {
            this(blocks, material, Map.of());
        }
    }

    /** Releases part of a saved build without changing the blocks in the world. */
    record DetachSection(long revisionOf, long shapeId, String recipe, List<BlockPos> detached)
        implements BuildRequest {

        public DetachSection {
            if (revisionOf == 0 || shapeId == 0
                || shapeId == SavedBuilds.HISTORY_ONLY
                || revisionOf == shapeId
                || recipe.isEmpty()
                || recipe.length() > PlaceShape.MAX_RECIPE
                || detached.isEmpty()
                || detached.size() > PlaceShape.MAX_REVISION_CELLS)
                throw new IllegalArgumentException("Invalid section revision");
            detached = List.copyOf(detached);
        }
    }

    /** Replaces the paintable blocks captured by a finished brush stroke. */
    record PaintStroke(Set<BlockPos> blocks, OutputPattern pattern, boolean includeBuried, boolean volume)
        implements BuildRequest {

        public PaintStroke(Set<BlockPos> blocks, OutputPattern pattern, boolean includeBuried) {
            this(blocks, pattern, includeBuried, false);
        }

        public static final int MAX_BLOCKS = 2 * Brush.MAX_SIZE * Brush.MAX_SIZE * Brush.MAX_SIZE;

        public PaintStroke {
            blocks = Collections.unmodifiableSet(new LinkedHashSet<>(blocks));
            Objects.requireNonNull(pattern);
        }

        public PaintStroke(Set<BlockPos> blocks, Material material, boolean includeBuried) {
            this(blocks, new OutputPattern(material), includeBuried);
        }
    }

    /** Reshapes the terrain under the dabs of a finished brush stroke. An empty mask allows every block. */
    record Sculpt(List<BlockPos> dabs, int size, Brush.Footprint footprint, Terrain.Mode mode, int strength,
        boolean naturalOnly, List<Cuboid> mask, Terrain.Intent intent, Symmetry symmetry, Terrain.Falloff falloff,
        int taper) implements BuildRequest {

        public static final int MAX_DABS = 4096;
        public static final int MAX_REACH = 256;
        public static final int MAX_STRENGTH = 16;

        public Sculpt(List<BlockPos> dabs, int size, Brush.Footprint footprint, Terrain.Mode mode, int strength,
            boolean naturalOnly, List<Cuboid> mask, Terrain.Intent intent) {
            this(dabs, size, footprint, mode, strength, naturalOnly, mask, intent, Symmetry.OFF);
        }

        public Sculpt(List<BlockPos> dabs, int size, Brush.Footprint footprint, Terrain.Mode mode, int strength,
            boolean naturalOnly, List<Cuboid> mask, Terrain.Intent intent, Symmetry symmetry) {
            this(dabs, size, footprint, mode, strength, naturalOnly, mask, intent, symmetry, Terrain.Falloff.ROUND);
        }

        public Sculpt(List<BlockPos> dabs, int size, Brush.Footprint footprint, Terrain.Mode mode, int strength,
            boolean naturalOnly, List<Cuboid> mask, Terrain.Intent intent, Symmetry symmetry, Terrain.Falloff falloff) {
            this(
                dabs,
                size,
                footprint,
                mode,
                strength,
                naturalOnly,
                mask,
                intent,
                symmetry,
                falloff,
                Terrain.FULL_TAPER);
        }

        public Sculpt {
            Objects.requireNonNull(falloff);
            if (taper < 1 || taper > Terrain.FULL_TAPER) throw new IllegalArgumentException("Invalid brush taper");
            dabs = Collections.unmodifiableList(new ArrayList<>(dabs));
            mask = Collections.unmodifiableList(new ArrayList<>(mask));
            Objects.requireNonNull(footprint);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(intent);
            Objects.requireNonNull(symmetry);
        }

        /** Keeps a stroke within a bounded distance of its first dab. */
        public static boolean reaches(BlockPos first, BlockPos dab) {
            return Math.abs(dab.x - first.x) <= MAX_REACH && Math.abs(dab.z - first.z) <= MAX_REACH;
        }
    }

    /**
     * Generates the output pattern, or the legacy block an expression assigns to type and data, where an expression is
     * true, or deforms each cell to the block an expression samples. Deform ignores the pattern and hollow fill. With
     * brush dabs, it runs over a stroke's brush volume with each cell's coordinates relative to its nearest dab, and a
     * non-empty selection only limits the stroke like Sculpt's. Distort ignores the expression and copies each cell
     * from the position its noise gives, which must then be set.
     */
    record Formula(List<Cuboid> selection, Mode mode, String expression, Expression.Coordinates coordinates,
        boolean hollow, OutputPattern pattern, List<BlockPos> dabs, int size, Brush.Footprint footprint,
        Distort distort) implements BuildRequest {

        public static final long MAX_VOLUME = (long) Shape.MAX_SIZE * Shape.MAX_SIZE * Shape.MAX_SIZE;

        public enum Mode {

            GENERATE("Generate"),
            DEFORM("Deform"),
            DISTORT("Distort");

            public final String label;

            Mode(String label) {
                this.label = label;
            }
        }

        public Formula(List<Cuboid> selection, Mode mode, String expression, Expression.Coordinates coordinates,
            boolean hollow, OutputPattern pattern) {
            this(selection, mode, expression, coordinates, hollow, pattern, List.of(), 1, Brush.Footprint.CUBE, null);
        }

        public Formula {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            dabs = Collections.unmodifiableList(new ArrayList<>(dabs));
            Objects.requireNonNull(footprint);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(expression);
            Objects.requireNonNull(coordinates);
        }
    }

    /**
     * Sets the biome of every column under the selection, like WorldEdit's setbiome, or with a non-empty expression
     * only the columns where it is above zero at the selection's middle height, like generatebiome.
     */
    record SetBiome(List<Cuboid> selection, int biome, String expression, Expression.Coordinates coordinates)
        implements BuildRequest {

        public SetBiome(List<Cuboid> selection, int biome) {
            this(selection, biome, "", Expression.Coordinates.NORMALIZED);
        }

        public SetBiome {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            Objects.requireNonNull(expression);
            Objects.requireNonNull(coordinates);
        }
    }

    /** Replaces the selected blocks with the dimension generator's terrain, like WorldEdit's regen. */
    record Regenerate(List<Cuboid> selection) implements BuildRequest {

        public Regenerate {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
        }
    }

    /** Removes loaded entities of the chosen kinds whose coordinates fall inside the selection. */
    record Cleanup(List<Cuboid> selection, Set<Kind> kinds) implements BuildRequest {

        public static final int MAX_RADIUS = 64;

        /** What a cleanup may remove. Pets, named mobs, villagers, and golems only go when ticked themselves. */
        public enum Kind {

            HOSTILE("Hostile mobs"),
            PASSIVE("Passive animals"),
            AMBIENT("Ambient (bats)"),
            PETS("Tamed pets"),
            NAMED("Named mobs"),
            VILLAGERS("Villagers / NPCs"),
            GOLEMS("Golems"),
            ITEMS("Dropped items"),
            EXPERIENCE("Experience orbs"),
            PROJECTILES("Projectiles"),
            FALLING_BLOCKS("Falling blocks"),
            PAINTINGS("Paintings"),
            ITEM_FRAMES("Item frames"),
            VEHICLES("Minecarts & boats"),
            TNT("Primed TNT");

            public final String label;

            Kind(String label) {
                this.label = label;
            }
        }

        public Cleanup {
            selection = Collections.unmodifiableList(new ArrayList<>(selection));
            kinds = Collections.unmodifiableSet(kinds.isEmpty() ? EnumSet.noneOf(Kind.class) : EnumSet.copyOf(kinds));
        }
    }

    /** Forgets every recorded edit without touching the world, like {@code //clearhistory}. */
    record ClearHistory() implements BuildRequest {}

    /** Zero lists the player's saved builds. A positive id requests one full preview. */
    record SavedBuilds(long id, BlockPos at) implements BuildRequest {

        public SavedBuilds(long id) {
            this(id, null);
        }

        public SavedBuilds {
            if (at != null && id != 0) throw new IllegalArgumentException("Choose a build or a position");
        }

        public static final long HISTORY_ONLY = -1;
    }

    /** Moves to a position in the latest timeline from this backend. */
    record Navigate(int target) implements BuildRequest {}
}
