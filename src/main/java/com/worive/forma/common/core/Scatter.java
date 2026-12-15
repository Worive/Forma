package com.worive.forma.common.core;

import java.util.ArrayList;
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
        Map<Long, Integer> heights = new HashMap<>();
        PriorityQueue<BlockPos> sorted = new PriorityQueue<>(
            Comparator.<BlockPos>comparingInt(pos -> pos.x)
                .thenComparingInt(pos -> pos.z)
                .thenComparingInt(pos -> pos.y));
        steps.each(ground, site -> {
            heights.merge(column(site.x, site.z), site.y, Math::max);
            sorted.add(site);
        });
        List<BlockPos> sites = new ArrayList<>();
        steps.until(() -> {
            if (!sorted.isEmpty()) sites.add(sorted.remove());
            return sorted.isEmpty();
        });
        Random random = new Random(settings.seed());
        steps.until(new BooleanSupplier() {

            private int remaining = -1;

            @Override
            public boolean getAsBoolean() {
                if (remaining < 0) remaining = sites.size();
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

                private int x = minX, z = minZ, floor = site.y;

                @Override
                public boolean getAsBoolean() {
                    Integer height = heights.get(column(x, z));
                    if (height != null) floor = Math.max(floor, height);
                    if (++z < minZ + length) return false;
                    z = minZ;
                    if (++x < minX + width) return false;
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
