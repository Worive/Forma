package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Picks where scattered copies of schematics land on exposed ground. The same ground, sizes, settings, and fit test
 * give the same copies, so the editor preview and the server edit agree.
 */
public final class Scatter {

    public static final int MAX_SPACING = 64;

    /** Density is a percentage of ground columns tried; spacing is the least distance between copy centers. */
    public record Settings(int density, int spacing, boolean turn, boolean mirror, long seed) {}

    /**
     * One copy: which source, how it turns and mirrors, and its unturned minimum corner, like a Paste anchor. The
     * copy's footprint is centered on its site and its bottom rests on the highest ground under it.
     */
    public record Copy(int source, BlockTransform transform, BlockPos anchor) {

        /** The box the copy fills once turned. */
        public Cuboid landed(BlockPos extent) {
            Cuboid span = new Cuboid(anchor, anchor.add(extent));
            return transform.apply(span, span);
        }
    }

    private Scatter() {}

    /**
     * Tries ground sites in a seeded order. {@code ground} holds the first air cell above each exposed ground column,
     * {@code extents} each source's extent, and {@code fits} whether a copy can go there; a copy that does not fit
     * keeps no room from later ones.
     */
    public static List<Copy> pick(List<BlockPos> ground, List<BlockPos> extents, Settings settings,
        Predicate<Copy> fits) {
        List<Copy> copies = new ArrayList<>();
        PlanSteps steps = new PlanSteps();
        pick(steps, ground, extents, settings, (candidate, copy, accept) -> {
            if (fits.test(copy)) {
                copies.add(copy);
                accept.run();
            }
        });
        steps.complete();
        return copies;
    }

    @FunctionalInterface
    public interface Fit {

        void check(PlanSteps candidate, Copy copy, Runnable accept);
    }

    /** Preserve the sorted Fisher-Yates order, including random draws for rejected sites. */
    public static void pick(PlanSteps steps, Iterable<BlockPos> ground, List<BlockPos> extents, Settings settings,
        Fit fits) {
        if (extents.isEmpty()) return;
        pick(steps, prepareGround(steps, ground), extents, settings, fits);
    }

    /** Build the height index and canonical site order once, before planning with any settings. */
    public static Ground prepareGround(PlanSteps steps, Iterable<BlockPos> ground) {
        Ground heights = new Ground();
        PriorityQueue<BlockPos> sorted = new PriorityQueue<>(
            Comparator.<BlockPos>comparingInt(pos -> pos.x)
                .thenComparingInt(pos -> pos.z)
                .thenComparingInt(pos -> pos.y));
        steps.each(ground, site -> {
            heights.add(site);
            sorted.add(site);
        });
        steps.until(() -> {
            if (!sorted.isEmpty()) heights.sites.add(sorted.remove());
            return sorted.isEmpty();
        });
        return heights;
    }

    /** Plan against a prepared ground snapshot, using a private shuffle for each plan. */
    public static void pick(PlanSteps steps, Ground heights, List<BlockPos> extents, Settings settings, Fit fits) {
        if (extents.isEmpty()) return;
        List<BlockPos> sites = new ArrayList<>();
        Random random = new Random(settings.seed());
        steps.until(new BooleanSupplier() {

            private int remaining = -1;

            @Override
            public boolean getAsBoolean() {
                if (remaining < 0) {
                    sites.addAll(heights.sites);
                    remaining = sites.size();
                }
                if (remaining > 1) {
                    Collections.swap(sites, remaining - 1, random.nextInt(remaining));
                    remaining--;
                }
                return remaining <= 1;
            }
        });
        Centers centers = new Centers(settings.spacing());
        steps.sequence(sites, (site, candidate) -> {
            // Every site draws the same numbers, so toggling turns or mirrors keeps the other copies in place.
            boolean tried = random.nextInt(100) < settings.density();
            int source = random.nextInt(extents.size());
            int turns = random.nextInt(4);
            boolean flip = random.nextBoolean();
            if (!tried || centers.tooClose(site)) return;
            BlockTransform transform = BlockTransform.NONE;
            if (settings.turn()) for (int i = 0; i < turns; i++) transform = transform.rotated(1, 1);
            if (settings.mirror() && flip) transform = transform.mirrored(0);
            BlockTransform orientation = transform;
            BlockPos extent = extents.get(source);
            Cuboid at = new Cuboid(new BlockPos(0, 0, 0), extent);
            Cuboid turned = transform.apply(at, at);
            int width = turned.max.x - turned.min.x + 1;
            int length = turned.max.z - turned.min.z + 1;
            int minX = site.x - (width - 1) / 2;
            int minZ = site.z - (length - 1) / 2;
            candidate.until(new BooleanSupplier() {

                private final int firstZ = Math.max(minZ >> 3, heights.minZ);
                private final int lastX = Math.min((minX + width - 1) >> 3, heights.maxX);
                private final int lastZ = Math.min((minZ + length - 1) >> 3, heights.maxZ);
                private int x = Math.max(minX >> 3, heights.minX), z = firstZ, floor = site.y;

                @Override
                public boolean getAsBoolean() {
                    // The site is inside the footprint. On flat ground its height already proves the maximum.
                    if (floor < heights.highest) {
                        Tile tile = heights.tiles.get(column(x, z));
                        if (tile != null && tile.highest > floor) {
                            int dx = minX - (x << 3), dz = minZ - (z << 3);
                            floor = tile.raise(floor, dx, dz, dx + width, dz + length);
                        }
                        if (floor < heights.highest) {
                            if (++z <= lastZ) return false;
                            z = firstZ;
                            if (++x <= lastX) return false;
                        }
                    }
                    Copy copy = new Copy(
                        source,
                        orientation,
                        new BlockPos(minX - turned.min.x, floor - turned.min.y, minZ - turned.min.z));
                    fits.check(candidate, copy, () -> centers.add(site));
                    return true;
                }
            });
        });
    }

    /** One step checks at most one 8x8 tile. Only partially covered tiles need individual column reads. */
    private static final class Tile {

        private final int[] columns = new int[64];
        private int highest = Integer.MIN_VALUE;

        Tile() {
            Arrays.fill(columns, Integer.MIN_VALUE);
        }

        void add(BlockPos site) {
            int index = (site.x & 7) * 8 + (site.z & 7);
            columns[index] = Math.max(columns[index], site.y);
            highest = Math.max(highest, site.y);
        }

        int raise(int floor, int x0, int z0, int x1, int z1) {
            if (x0 <= 0 && z0 <= 0 && x1 >= 8 && z1 >= 8) return highest;
            for (int x = Math.max(0, x0); x < Math.min(8, x1); x++) {
                for (int z = Math.max(0, z0); z < Math.min(8, z1); z++) {
                    floor = Math.max(floor, columns[x * 8 + z]);
                }
            }
            return floor;
        }
    }

    public static final class Ground {

        private final List<BlockPos> sites = new ArrayList<>();
        private final Map<Long, Tile> tiles = new HashMap<>();
        private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, highest = Integer.MIN_VALUE;

        private Ground() {}

        void add(BlockPos site) {
            int x = site.x >> 3, z = site.z >> 3;
            tiles.computeIfAbsent(column(x, z), key -> new Tile())
                .add(site);
            minX = Math.min(minX, x);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxZ = Math.max(maxZ, z);
            highest = Math.max(highest, site.y);
        }
    }

    /** Only the nine neighboring spacing buckets can contain a conflicting center. */
    private static final class Centers {

        private final Map<Long, List<BlockPos>> buckets = new HashMap<>();
        private final int spacing;

        Centers(int spacing) {
            this.spacing = spacing;
        }

        void add(BlockPos site) {
            if (spacing == 0) return;
            long key = column(Math.floorDiv(site.x, spacing), Math.floorDiv(site.z, spacing));
            buckets.computeIfAbsent(key, k -> new ArrayList<>())
                .add(site);
        }

        boolean tooClose(BlockPos site) {
            if (spacing == 0) return false;
            int x = Math.floorDiv(site.x, spacing), z = Math.floorDiv(site.z, spacing);
            for (int i = x - 1; i <= x + 1; i++) for (int j = z - 1; j <= z + 1; j++) {
                List<BlockPos> bucket = buckets.get(column(i, j));
                if (bucket == null) continue;
                for (BlockPos center : bucket) {
                    long dx = site.x - center.x, dz = site.z - center.z;
                    if (dx * dx + dz * dz < (long) spacing * spacing) return true;
                }
            }
            return false;
        }
    }

    private static long column(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }
}
