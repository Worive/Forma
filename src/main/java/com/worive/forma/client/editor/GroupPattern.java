package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import com.worive.forma.client.editor.RecolorSession.Band;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** A reusable material recipe. The extent comes from the current group, never from the saved build. */
public record GroupPattern(List<Stop> stops, Direction direction, boolean clustered, int seed, int spread,
    int fadeHeight) {

    public static final int MAX_SPREAD = 16;
    public static final int DEFAULT_FADE = 6;
    public static final int MAX_FADE = 64;

    public GroupPattern(List<Stop> stops, Direction direction, boolean clustered, int seed, int spread) {
        this(stops, direction, clustered, seed, spread, DEFAULT_FADE);
    }

    public GroupPattern(List<Stop> stops, Direction direction, boolean clustered, int seed) {
        this(stops, direction, clustered, seed, 3);
    }

    public enum Direction {

        MIX,
        Y,
        X,
        Z,
        BASE;

        public boolean vertical() {
            return this == Y || this == BASE;
        }
    }

    public record Stop(BlockVariant block, int weight) {

        public Stop {
            if (block == null || weight < 1 || weight > 99)
                throw new IllegalArgumentException("Invalid material weight");
        }
    }

    public GroupPattern {
        if (fadeHeight < 2 || fadeHeight > MAX_FADE) throw new IllegalArgumentException("Invalid fade height");
        if (spread < 0 || spread > MAX_SPREAD) throw new IllegalArgumentException("Invalid stagger spread");
        stops = List.copyOf(stops);
        if (stops.isEmpty() || direction == null) throw new IllegalArgumentException("Empty pattern");
    }

    public GroupPattern withStops(List<Stop> entries) {
        return new GroupPattern(entries, direction, clustered, seed, spread, fadeHeight);
    }

    public GroupPattern append(BlockVariant block) {
        var entries = new ArrayList<>(stops);
        entries.add(new Stop(block, 1));
        return withStops(entries);
    }

    public static GroupPattern from(Role role, Direction direction) {
        List<Stop> entries = new ArrayList<>();
        for (Band band : role.bands) entries.add(new Stop(band.target, 1));
        return new GroupPattern(entries, direction, false, 0);
    }

    public GroupPattern replace(int index, BlockVariant block) {
        List<Stop> entries = new ArrayList<>(stops);
        entries.set(index, new Stop(block, stops.get(index).weight));
        return withStops(entries);
    }

    public int totalWeight() {
        int total = 0;
        for (Stop stop : stops) total += stop.weight;
        return total;
    }

    private int axis(BlockPos p) {
        return switch (direction) {
            case MIX -> 0;
            case Y, BASE -> p.y;
            case X -> p.x;
            case Z -> p.z;
        };
    }

    public record Extent(int min, int max) {}

    public Extent extent(Role role) {
        if (direction == Direction.MIX) return new Extent(0, 0);
        if (direction == Direction.BASE) return new Extent(0, fadeHeight - 1);
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (Band band : role.bands) for (BlockPos p : band.cells) {
            int value = axis(p);
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        return new Extent(min, max);
    }

    /** Count from the group's lowest occupied block at each X/Z. Windows never restart the fade. */
    static ToIntFunction<BlockPos> fromBase(Role role) {
        record Column(int x, int z) {}
        Map<Column, Integer> bases = new HashMap<>();
        for (Band band : role.bands) for (BlockPos p : band.cells) bases.merge(new Column(p.x, p.z), p.y, Math::min);
        return p -> p.y - bases.get(new Column(p.x, p.z));
    }

    public ToIntFunction<BlockPos> sampler(Role role) {
        return sampler(extent(role), direction == Direction.BASE ? fromBase(role) : this::axis);
    }

    /** The miniature and world use the same sampler. Weights set shares for mixes and course widths for gradients. */
    public ToIntFunction<BlockPos> sampler(Extent bounds) {
        return sampler(bounds, this::axis);
    }

    private ToIntFunction<BlockPos> sampler(Extent bounds, ToIntFunction<BlockPos> height) {
        int[] ends = new int[stops.size()];
        int sum = 0;
        for (int i = 0; i < ends.length; i++) ends[i] = sum += stops.get(i).weight;
        int total = sum;
        return p -> {
            if (direction == Direction.MIX) {
                int scale = clustered ? 2 : 1;
                return find(
                    ends,
                    noise(Math.floorDiv(p.x, scale), Math.floorDiv(p.y, scale), Math.floorDiv(p.z, scale)) * total);
            }
            int value = height.applyAsInt(p);
            if (value <= bounds.min) return 0;
            if (value >= bounds.max) return ends.length - 1;
            double unit = (double) total / (bounds.max - bounds.min + 1);
            double center = (value - bounds.min + .5) * unit;
            int base = find(ends, center);
            if (!clustered || spread == 0) return base;
            // Combine drifting patches with single-block variation so adjacent courses interleave.
            int a = direction == Direction.X ? p.z : p.x;
            int b = direction.vertical() ? p.z : p.y;
            double shift = stagger(a, b, value);
            return Math.max(base - 1, Math.min(base + 1, find(ends, center + shift * spread * unit)));
        };
    }

    private double stagger(int a, int b, int layer) {
        // Overlapping neighborhoods keep patches continuous across the origin and cell boundaries.
        int x = Math.floorDiv(a, 3), z = Math.floorDiv(b, 3);
        double u = Math.floorMod(a, 3) / 3d, v = Math.floorMod(b, 3) / 3d;
        double near = noise(x, z, 0) * (1 - u) + noise(x + 1, z, 0) * u;
        double far = noise(x, z + 1, 0) * (1 - u) + noise(x + 1, z + 1, 0) * u;
        double patch = near * (1 - v) + far * v;
        double grain = noise(a, b, layer ^ 0x51633e2d);
        return Math.max(-1, Math.min(1, (patch - .5) * 1.6 + (grain - .5) * 1.5));
    }

    private static int find(int[] ends, double value) {
        int lo = 0, hi = ends.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (value < ends[mid]) hi = mid;
            else lo = mid + 1;
        }
        return lo;
    }

    private double noise(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ seed * 0x9e3779b9;
        h = (h ^ (h >>> 16)) * 0x7feb352d;
        h = (h ^ (h >>> 15)) * 0x846ca68b;
        return ((h ^ (h >>> 16)) & 0x7fffffff) / 2147483648.0;
    }
}
