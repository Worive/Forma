package com.worive.forma.common.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.worive.forma.common.api.BuildRequest.Material;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;

/**
 * The ordered, immutable output palette captured for one edit. A position's block depends only on its world
 * coordinates, the pre-edit surface, the seed, and the layout, so previews, traversal order, and server tick slices all
 * agree.
 */
public record OutputPattern(List<Entry> entries, long seed, Layout layout) {

    public static final int MAX_WEIGHT = 999;
    public static final int MAX_SCALE = 64;
    public static final int MAX_DITHER = 32;
    public static final int DEFAULT_DAMP_STRENGTH = 80;

    public record Entry(Material material, int weight) {}

    /** How positions pick a row: each row's weight is its expected share of the cells, or of the gradient's span. */
    public sealed interface Layout permits Uniform,Clustered,Gradient,Depth,Wear,Damp,Shade,Occlusion {
    }

    /** Every position draws independently. */
    public record Uniform() implements Layout {}

    /** Positions draw per cell of a seeded 3D Voronoi noise with cells about {@code scale} blocks wide. */
    public record Clustered(int scale) implements Layout {

        public Clustered {
            if (scale < 1 || scale > MAX_SCALE) throw new IllegalArgumentException("Invalid cluster scale");
        }
    }

    /**
     * Rows follow each other from {@code from} to {@code to}, along that line or by distance from {@code from}, in
     * bands as wide as their weights. Dither shifts each position by up to half of {@code dither} blocks either way.
     */
    public record Gradient(BlockPos from, BlockPos to, boolean spherical, int dither) implements Layout {

        public Gradient {
            Objects.requireNonNull(from);
            Objects.requireNonNull(to);
            if (from.equals(to) || dither < 0 || dither > MAX_DITHER)
                throw new IllegalArgumentException("Invalid gradient");
        }
    }

    /** Follow each column's exposed top down through the existing build. */
    public record Depth(int scale) implements Layout {

        public Depth {
            if (scale < 1 || scale > MAX_SCALE) throw new IllegalArgumentException("Invalid depth");
        }
    }

    /** Favor later rows on exposed edges and corners, with coherent variation across each face. */
    public record Wear(int scale) implements Layout {

        public Wear {
            if (scale < 1 || scale > MAX_SCALE) throw new IllegalArgumentException("Invalid wear scale");
        }
    }

    /** Later rows climb exposed walls from the adjacent ground. Strength controls coverage in percent. */
    public record Damp(int height, int strength) implements Layout {

        public Damp {
            if (height < 1 || height > MAX_SCALE || strength < 0 || strength > 100)
                throw new IllegalArgumentException("Invalid dampness");
        }
    }

    /** Light from above and the northwest. The brightest exposed face determines the block's row. */
    public record Shade(int strength) implements Layout {

        public Shade {
            checkStrength(strength);
        }
    }

    /** Later rows collect in recesses beside exposed faces. */
    public record Occlusion(int strength) implements Layout {

        public Occlusion {
            checkStrength(strength);
        }
    }

    private static void checkStrength(int strength) {
        if (strength < 0 || strength > 100) throw new IllegalArgumentException("Invalid strength");
    }

    public OutputPattern {
        entries = Collections.unmodifiableList(new ArrayList<>(entries));
        Objects.requireNonNull(layout);
        if (entries.isEmpty()) throw new IllegalArgumentException("The output pattern needs a block");
        Set<BlockVariant> variants = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.weight < 1 || entry.weight > MAX_WEIGHT || !variants.add(entry.material.block())) {
                throw new IllegalArgumentException("Invalid output block or weight");
            }
        }
    }

    public OutputPattern(List<Entry> entries, long seed) {
        this(entries, seed, new Uniform());
    }

    public OutputPattern(Material material) {
        this(Collections.singletonList(new Entry(material, 1)), 0L);
    }

    public String label() {
        if (entries.size() == 1) return entries.get(0).material.name();
        String mix = entries.size() + " block mix";
        return switch (layout) {
            case Uniform uniform -> mix;
            case Clustered clustered -> mix + " · clustered";
            case Depth depth -> mix + " · depth";
            case Shade shade -> mix + " · shade";
            case Occlusion occlusion -> mix + " · occlusion";
            case Damp damp -> mix + " · damp";
            case Wear wear -> mix + " · wear";
            case Gradient gradient -> mix + " · gradient";
        };
    }

    /** Surface-independent index or a representative swatch for a surface layout. */
    public int index(BlockPos pos) {
        return index(pos, null);
    }

    public int index(BlockPos pos, Brush.ReadCells surface) {
        if (entries.size() == 1) return 0;
        long total = 0;
        for (Entry entry : entries) total += entry.weight;
        long draw = switch (layout) {
            case Uniform uniform -> Long.remainderUnsigned(hash(seed, pos.x, pos.y, pos.z), total);
            case Clustered clustered -> scaled(unit(hash(seed, cell(clustered.scale, pos), 0, 0)), total);
            case Depth depth -> scaled(depth(pos, surface, depth.scale), total);
            case Shade shade -> scaled(shadow(pos, surface, shade.strength, false), total);
            case Occlusion occlusion -> scaled(shadow(pos, surface, occlusion.strength, true), total);
            case Damp damp -> scaled(damp(pos, surface, damp), total);
            case Wear wear -> scaled(wear(pos, surface, wear.scale), total);
            case Gradient gradient -> scaled(gradient(gradient, pos), total);
        };
        int index = 0;
        long limit = entries.get(0).weight;
        while (draw >= limit) limit += entries.get(++index).weight;
        return index;
    }

    private static double depth(BlockPos pos, Brush.ReadCells surface, int scale) {
        if (surface == null) return Math.max(0, Math.min(1, (double) pos.x / scale));
        int covered = 0;
        while (covered < scale) {
            Brush.Cell above = surface.at(pos.x, pos.y + covered + 1, pos.z);
            if (above == Brush.Cell.AIR || above == Brush.Cell.NON_OCCLUDING) break;
            covered++;
        }
        return (double) covered / scale;
    }

    private double wear(BlockPos pos, Brush.ReadCells surface, int scale) {
        int faces = surface == null ? 2 : Integer.bitCount(Brush.exposedFaces(pos.x, pos.y, pos.z, surface));
        if (faces == 0) return 0;
        double patch = unit(hash(seed, cell(scale, pos), 0, 0));
        double grain = unit(hash(seed, pos.x, pos.y, pos.z));
        return 0.4 * patch + 0.2 * grain + 0.2 * Math.min(2, faces - 1);
    }

    private double shadow(BlockPos pos, Brush.ReadCells surface, int strength, boolean occlusion) {
        if (unit(hash(seed, pos.x, pos.y, pos.z)) >= strength / 100.0) return 0;
        if (surface == null) return Math.max(0, Math.min(1, pos.x / 100.0));
        int faces = Brush.exposedFaces(pos.x, pos.y, pos.z, surface);
        if (faces == 0) return 0;
        if (!occlusion) {
            // Brush face bits in order: down, up, north, south, west, east.
            if ((faces & 2) != 0) return 0;
            if ((faces & 4) != 0) return 0.2;
            if ((faces & 16) != 0) return 0.4;
            if ((faces & 32) != 0) return 0.6;
            if ((faces & 8) != 0) return 0.8;
            return 1;
        }
        int blocked = 0;
        while (faces != 0 && blocked < 2) {
            blocked = Math.max(blocked, Brush.faceOcclusion(pos, Integer.numberOfTrailingZeros(faces), surface));
            faces &= faces - 1;
        }
        return Math.min(1, blocked / 2.0);
    }

    private double damp(BlockPos pos, Brush.ReadCells surface, Damp damp) {
        if (damp.strength == 0) return 0;
        // A shared draw along each column keeps the wet edge continuous as it rises.
        double coverage = unit(hash(seed, pos.x, 0, pos.z));
        if (coverage >= damp.strength / 100.0) return 0;
        if (surface == null) return Math.max(0, 1 - (double) pos.y / damp.height);
        if (!surface.at(pos.x, pos.y, pos.z)
            .paintable()) return 0;
        int distance = ground(surface, pos.x - 1, pos.y, pos.z, damp.height);
        distance = ground(surface, pos.x + 1, pos.y, pos.z, distance);
        distance = ground(surface, pos.x, pos.y, pos.z - 1, distance);
        distance = ground(surface, pos.x, pos.y, pos.z + 1, distance);
        return 1 - (double) distance / damp.height;
    }

    /** Count open blocks down to the first solid ledge. Closed sides and unknown terrain contribute nothing. */
    private static int ground(Brush.ReadCells surface, int x, int y, int z, int limit) {
        if (limit == 0) return 0;
        for (int down = 0; down <= limit; down++) {
            Brush.Cell cell = surface.at(x, y - down, z);
            if (cell == Brush.Cell.AIR || cell == Brush.Cell.NON_OCCLUDING) continue;
            return down > 0 && cell.paintable() ? down - 1 : limit;
        }
        return limit;
    }

    private static long scaled(double unit, long total) {
        return Math.min(total - 1, (long) (unit * total));
    }

    /** The hash of the Voronoi cell nearest to the position, among the 27 cells around it. */
    private long cell(int scale, BlockPos pos) {
        int cx = Math.floorDiv(pos.x, scale), cy = Math.floorDiv(pos.y, scale), cz = Math.floorDiv(pos.z, scale);
        double nearest = Double.MAX_VALUE;
        long best = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            long cell = hash(seed ^ 0x632BE59BD9B4E019L, cx + dx, cy + dy, cz + dz);
            double x = (cx + dx + unit(cell)) * scale - pos.x - 0.5;
            double y = (cy + dy + unit(cell * 0x9E3779B97F4A7C15L)) * scale - pos.y - 0.5;
            double z = (cz + dz + unit(cell * 0xD1B54A32D192ED03L)) * scale - pos.z - 0.5;
            double distance = x * x + y * y + z * z;
            if (distance < nearest) {
                nearest = distance;
                best = cell;
            }
        }
        return best;
    }

    /** The position's place along the gradient, from 0 at {@code from} to 1 at {@code to} and beyond. */
    private double gradient(Gradient gradient, BlockPos pos) {
        double dx = gradient.to.x - gradient.from.x, dy = gradient.to.y - gradient.from.y,
            dz = gradient.to.z - gradient.from.z;
        double px = pos.x - gradient.from.x, py = pos.y - gradient.from.y, pz = pos.z - gradient.from.z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double distance = gradient.spherical ? Math.sqrt(px * px + py * py + pz * pz)
            : (px * dx + py * dy + pz * dz) / length;
        if (gradient.dither > 0) distance += (unit(hash(seed, pos.x, pos.y, pos.z)) - 0.5) * gradient.dither;
        return Math.max(0, Math.min(1, distance / length));
    }

    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    private static long hash(long seed, long x, int y, int z) {
        long value = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xD1B54A32D192ED03L) ^ (z * 0x94D049BB133111EBL);
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }
}
