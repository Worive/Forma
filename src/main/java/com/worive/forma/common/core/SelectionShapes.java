package com.worive.forma.common.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/** Builds disjoint selection boxes from a traced polygon or a connected set of blocks. */
public final class SelectionShapes {

    public static final int MAX_CONNECTED = 32768;
    public static final int MAX_RANGE = 128;
    public static final int MAX_GAP = 32;
    /** Most blocks Keep masked tests in one go. */
    public static final int MAX_MASKED = 1_048_576;
    /** Most blocks a sphere, ellipsoid, cylinder, or convex hull may select. */
    public static final int MAX_SOLID = 131_072;
    public static final int MAX_RADIUS = 30;
    public static final int MAX_HEIGHT = 64;
    public static final int MAX_HULL_POINTS = 32;
    public static final int MAX_POLYGON_POINTS = 64;
    public static final int MAX_CHUNK_RADIUS = 4;

    private SelectionShapes() {}

    public static boolean canDetail(Cuboid box, BlockPos normal, int amount, boolean bevel) {
        if (box == null || normal == null
            || amount < 1
            || bevel && amount > MAX_HEIGHT
            || Math.abs(normal.x) + Math.abs(normal.y) + Math.abs(normal.z) != 1) return false;
        int depth = bevel ? amount : 0;
        return box.max.x - box.min.x >= (normal.x == 0 ? 2L * amount : depth)
            && box.max.y - box.min.y >= (normal.y == 0 ? 2L * amount : depth)
            && box.max.z - box.min.z >= (normal.z == 0 ? 2L * amount : depth);
    }

    /** A face inset is a single slice. A bevel steps out one block per layer back to the original box. */
    public static List<Cuboid> faceDetail(Cuboid box, BlockPos normal, int amount, boolean bevel) {
        if (!canDetail(box, normal, amount, bevel)) return List.of();
        int axis = normal.x != 0 ? 0 : normal.y != 0 ? 1 : 2;
        int direction = normal.x + normal.y + normal.z;
        int[] lo = { box.min.x, box.min.y, box.min.z };
        int[] hi = { box.max.x, box.max.y, box.max.z };
        int face = direction > 0 ? hi[axis] : lo[axis];
        List<Cuboid> result = new ArrayList<>();
        for (int depth = 0; depth < (bevel ? amount : 1); depth++) {
            int[] a = lo.clone(), b = hi.clone();
            for (int i = 0; i < 3; i++) {
                if (i == axis) a[i] = b[i] = face - direction * depth;
                else {
                    a[i] += amount - depth;
                    b[i] -= amount - depth;
                }
            }
            result.add(new Cuboid(new BlockPos(a[0], a[1], a[2]), new BlockPos(b[0], b[1], b[2])));
        }
        if (bevel) result.add(box.contracted(normal.times(-amount)));
        return result;
    }

    /** Selects the blocks inside or on the XZ outline of the points, from minY to maxY, like WorldEdit's poly. */
    public static List<Cuboid> polygon(List<BlockPos> points, int minY, int maxY) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos point : points) {
            minX = Math.min(minX, point.x);
            maxX = Math.max(maxX, point.x);
            minZ = Math.min(minZ, point.z);
            maxZ = Math.max(maxZ, point.z);
        }
        List<int[]> strips = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            int start = 0;
            boolean open = false;
            for (int z = minZ; z <= maxZ + 1; z++) {
                boolean inside = z <= maxZ && contains(points, x, z);
                if (inside && !open) start = z;
                else if (!inside && open) strips.add(new int[] { x, minY, start, x, maxY, z - 1 });
                open = inside;
            }
        }
        return cuboids(join(strips, 0));
    }

    public enum PolygonMode {
        THIN,
        CONNECTED,
        COLUMNS
    }

    /**
     * Fills a loop through the picked 3D block centers. Triangulate in its dominant plane and interpolate the
     * remaining coordinate on each triangle. Returns null when the raster budget is exceeded, or an empty list
     * when the projected loop has no interior.
     */
    public static List<Cuboid> polygonSurface(List<BlockPos> points, int worldHeight) {
        return polygonSurface(points, worldHeight, PolygonMode.THIN);
    }

    public static List<Cuboid> polygonSurface(List<BlockPos> points, int worldHeight, PolygonMode mode) {
        if (points.size() < 3 || points.size() > MAX_POLYGON_POINTS) return List.of();
        long[] normal = new long[3];
        for (int i = 1; i < points.size() - 1; i++) {
            long[] part = cross(points.get(0), points.get(i), points.get(i + 1));
            for (int axis = 0; axis < 3; axis++) normal[axis] += part[axis];
        }
        int drop = 0;
        for (int axis = 1; axis < 3; axis++) if (Math.abs(normal[axis]) > Math.abs(normal[drop])) drop = axis;
        if (mode == PolygonMode.COLUMNS) drop = 1;
        int orientation = Long.signum(normal[drop]);
        if (orientation == 0) return List.of();
        List<Projected> loop = new ArrayList<>();
        for (BlockPos point : points) {
            loop.add(switch (drop) {
                case 0 -> new Projected(point.y, point.z, point.x);
                case 1 -> new Projected(point.z, point.x, point.y);
                default -> new Projected(point.x, point.y, point.z);
            });
        }
        if (!simpleLoop(loop)) return List.of();
        Map<Pixel, Integer> surface = new HashMap<>();
        long scanned = 0;
        while (loop.size() >= 3) {
            boolean found = false;
            for (int i = 0; i < loop.size(); i++) {
                Projected a = loop.get((i + loop.size() - 1) % loop.size());
                Projected b = loop.get(i);
                Projected c = loop.get((i + 1) % loop.size());
                long area = edge(a, b, c.u, c.v);
                if (Long.signum(area) != orientation) continue;
                boolean occupied = false;
                for (Projected point : loop) {
                    if (point != a && point != b && point != c && inside(a, b, c, point.u, point.v, orientation)) {
                        occupied = true;
                        break;
                    }
                }
                if (occupied) continue;
                int minU = Math.min(a.u, Math.min(b.u, c.u));
                int maxU = Math.max(a.u, Math.max(b.u, c.u));
                int minV = Math.min(a.v, Math.min(b.v, c.v));
                int maxV = Math.max(a.v, Math.max(b.v, c.v));
                scanned += (long) (maxU - minU + 1) * (maxV - minV + 1);
                if (scanned > 8L * MAX_SOLID) return null;
                for (int u = minU; u <= maxU; u++) for (int v = minV; v <= maxV; v++) {
                    if (!inside(a, b, c, u, v, orientation)) continue;
                    // Use differences from a's height to stay precise far from the origin.
                    double offset = (edge(c, a, u, v) * (double) (b.w - a.w) + edge(a, b, u, v) * (double) (c.w - a.w))
                        / area;
                    int w = a.w + (int) Math.round(offset);
                    surface.put(new Pixel(u, v), w);
                    if (surface.size() > MAX_SOLID) return null;
                }
                loop.remove(i);
                found = true;
                break;
            }
            if (!found) {
                if (loop.size() != 3) return List.of();
                break;
            }
        }
        int bottom = worldHeight, top = -1;
        for (BlockPos point : points) {
            bottom = Math.min(bottom, point.y);
            top = Math.max(top, point.y);
        }
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (var entry : surface.entrySet()) {
            int u = entry.getKey().u, v = entry.getKey().v;
            int low = entry.getValue(), high = low;
            if (mode == PolygonMode.COLUMNS) {
                low = bottom;
                high = top;
            } else if (mode == PolygonMode.CONNECTED) {
                // Extend the higher pixel to meet each neighbor, without expanding the outline.
                low = Math.min(low, surface.getOrDefault(new Pixel(u - 1, v), high));
                low = Math.min(low, surface.getOrDefault(new Pixel(u + 1, v), high));
                low = Math.min(low, surface.getOrDefault(new Pixel(u, v - 1), high));
                low = Math.min(low, surface.getOrDefault(new Pixel(u, v + 1), high));
            }
            if (drop == 1) {
                low = Math.max(low, 0);
                high = Math.min(high, worldHeight - 1);
            } else if ((drop == 0 ? u : v) < 0 || (drop == 0 ? u : v) >= worldHeight) continue;
            if ((long) high - low + 1 > MAX_SOLID - cells.size()) return null;
            for (int w = low; w <= high; w++) cells.add(switch (drop) {
                case 0 -> new BlockPos(w, u, v);
                case 1 -> new BlockPos(v, w, u);
                default -> new BlockPos(u, v, w);
            });
        }
        return merge(cells);
    }

    private record Pixel(int u, int v) {}

    private record Projected(int u, int v, int w) {}

    private static long edge(Projected a, Projected b, int u, int v) {
        return (long) (b.u - a.u) * (v - a.v) - (long) (b.v - a.v) * (u - a.u);
    }

    private static boolean inside(Projected a, Projected b, Projected c, int u, int v, int orientation) {
        return orientation * edge(a, b, u, v) >= 0 && orientation * edge(b, c, u, v) >= 0
            && orientation * edge(c, a, u, v) >= 0;
    }

    private static boolean simpleLoop(List<Projected> loop) {
        int count = loop.size();
        for (int i = 0; i < count; i++) {
            Projected a = loop.get(i);
            Projected b = loop.get((i + 1) % count);
            if (a.u == b.u && a.v == b.v) return false;
            for (int j = i + 2; j < count; j++) {
                if (i == 0 && j == count - 1) continue;
                Projected c = loop.get(j);
                Projected d = loop.get((j + 1) % count);
                if (Math.max(a.u, b.u) < Math.min(c.u, d.u) || Math.max(c.u, d.u) < Math.min(a.u, b.u)
                    || Math.max(a.v, b.v) < Math.min(c.v, d.v)
                    || Math.max(c.v, d.v) < Math.min(a.v, b.v)) continue;
                if (Long.signum(edge(a, b, c.u, c.v)) * Long.signum(edge(a, b, d.u, d.v)) <= 0
                    && Long.signum(edge(c, d, a.u, a.v)) * Long.signum(edge(c, d, b.u, b.v)) <= 0) return false;
            }
        }
        return true;
    }

    /**
     * An ellipsoid centered on a block, or a cylinder standing on it, with the given block radii. A cylinder rises
     * {@code height} blocks from the center block. Returns null above MAX_SOLID blocks.
     */
    public static List<Cuboid> solid(boolean cylinder, BlockPos center, int radiusX, int radiusY, int radiusZ,
        int height, int worldHeight) {
        if (radiusX < 0 || radiusY < 0
            || radiusZ < 0
            || radiusX > MAX_RADIUS
            || radiusY > MAX_RADIUS
            || radiusZ > MAX_RADIUS
            || cylinder && (height < 1 || height > MAX_HEIGHT))
            throw new IllegalArgumentException("Radius 0–" + MAX_RADIUS + ", height 1–" + MAX_HEIGHT);
        Shape shape = cylinder
            ? new Shape(
                Shape.Type.CYLINDER,
                Shape.Fill.SOLID,
                Shape.Anchor.BASE_CENTER,
                2 * radiusX + 1,
                height,
                2 * radiusZ + 1)
            : new Shape(
                Shape.Type.ELLIPSOID,
                Shape.Fill.SOLID,
                Shape.Anchor.CENTER,
                2 * radiusX + 1,
                2 * radiusY + 1,
                2 * radiusZ + 1);
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos cell : shape.blocks(center)) if (cell.y >= 0 && cell.y < worldHeight) cells.add(cell);
        return cells.size() > MAX_SOLID ? null : merge(cells);
    }

    /** One full-height box per chunk in the square of chunks within {@code radius} of the chunk holding the block. */
    public static List<Cuboid> chunks(BlockPos target, int radius, int worldHeight) {
        List<int[]> boxes = new ArrayList<>();
        for (int x = (target.x >> 4) - radius; x <= (target.x >> 4) + radius; x++)
            for (int z = (target.z >> 4) - radius; z <= (target.z >> 4) + radius; z++)
                boxes.add(new int[] { x << 4, 0, z << 4, (x << 4) + 15, worldHeight - 1, (z << 4) + 15 });
        return cuboids(join(join(join(boxes, 2), 0), 1));
    }

    /** Whether four of the points span a volume, so their convex hull has an inside. */
    public static boolean hullSpansVolume(List<BlockPos> points) {
        BlockPos a = points.get(0);
        for (BlockPos b : points) for (BlockPos c : points) {
            long[] normal = cross(a, b, c);
            if (normal[0] == 0 && normal[1] == 0 && normal[2] == 0) continue;
            for (BlockPos d : points) if (dot(normal, a, d) != 0) return true;
        }
        return false;
    }

    /**
     * The blocks inside or on the convex hull of the points, like WorldEdit's convex selection. Returns null when
     * the points do not span a volume or the hull's bounds exceed MAX_SOLID blocks.
     */
    public static List<Cuboid> convex(List<BlockPos> points, int worldHeight) {
        Set<BlockPos> unique = new LinkedHashSet<>(points);
        if (unique.size() > MAX_HULL_POINTS)
            throw new IllegalArgumentException("At most " + MAX_HULL_POINTS + " points");
        List<BlockPos> corners = new ArrayList<>(unique);
        if (corners.size() < 4 || !hullSpansVolume(corners)) return null;
        List<Cuboid> singles = new ArrayList<>();
        for (BlockPos point : corners) singles.add(new Cuboid(point, point));
        Cuboid span = Cuboid.span(singles);
        int minY = Math.max(0, span.min.y);
        int maxY = Math.min(worldHeight - 1, span.max.y);
        if ((long) (span.max.x - span.min.x + 1) * (span.max.z - span.min.z + 1) * Math.max(0, maxY - minY + 1)
            > MAX_SOLID) return null;
        // Every plane through three points with all points on one side bounds the hull; exact in integers.
        List<long[]> planes = new ArrayList<>();
        for (int i = 0; i < corners.size(); i++)
            for (int j = i + 1; j < corners.size(); j++) for (int k = j + 1; k < corners.size(); k++) {
                BlockPos a = corners.get(i);
                long[] normal = cross(a, corners.get(j), corners.get(k));
                int side = 0;
                boolean straddles = false;
                for (BlockPos d : corners) {
                    int sign = Long.signum(dot(normal, a, d));
                    if (sign != 0 && side != 0 && sign != side) straddles = true;
                    if (sign != 0) side = sign;
                }
                if (!straddles && side != 0) planes.add(
                    new long[] { normal[0] * side, normal[1] * side, normal[2] * side,
                        normal[0] * side * a.x + normal[1] * side * a.y + normal[2] * side * a.z });
            }
        List<BlockPos> cells = new ArrayList<>();
        for (int x = span.min.x; x <= span.max.x; x++)
            for (int y = minY; y <= maxY; y++) for (int z = span.min.z; z <= span.max.z; z++) {
                boolean inside = true;
                for (long[] plane : planes) {
                    if (plane[0] * x + plane[1] * y + plane[2] * z < plane[3]) {
                        inside = false;
                        break;
                    }
                }
                if (inside) cells.add(new BlockPos(x, y, z));
            }
        return merge(cells);
    }

    private static long[] cross(BlockPos a, BlockPos b, BlockPos c) {
        long ux = b.x - a.x, uy = b.y - a.y, uz = b.z - a.z;
        long vx = c.x - a.x, vy = c.y - a.y, vz = c.z - a.z;
        return new long[] { uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx };
    }

    private static long dot(long[] normal, BlockPos origin, BlockPos point) {
        return normal[0] * (point.x - origin.x) + normal[1] * (point.y - origin.y) + normal[2] * (point.z - origin.z);
    }

    static boolean contains(List<BlockPos> points, int x, int z) {
        boolean inside = false;
        for (int i = 0, j = points.size() - 1; i < points.size(); j = i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get(j);
            if ((long) (b.x - a.x) * (z - a.z) == (long) (b.z - a.z) * (x - a.x) && x >= Math.min(a.x, b.x)
                && x <= Math.max(a.x, b.x)
                && z >= Math.min(a.z, b.z)
                && z <= Math.max(a.z, b.z)) return true;
            if ((a.z > z) != (b.z > z) && x < (double) (b.x - a.x) * (z - a.z) / (b.z - a.z) + a.x) inside = !inside;
        }
        return inside;
    }

    /** How the magic wand compares a block with the clicked one. */
    public enum Match {

        /** The same block and metadata. */
        EXACT,
        /** The same block with any metadata. */
        ANY_METADATA,
        /** Any solid block. */
        SOLID,
        /** Any block but air. */
        NON_AIR;

        public <B> boolean matches(B seed, int seedMetadata, B block, int metadata, boolean air, boolean solid) {
            return matches(Map.of(seed, Set.of(seedMetadata)), block, metadata, air, solid);
        }

        public <B> boolean matches(Map<B, Set<Integer>> samples, B block, int metadata, boolean air, boolean solid) {
            return switch (this) {
                case EXACT -> samples.containsKey(block) && samples.get(block)
                    .contains(metadata);
                case ANY_METADATA -> samples.containsKey(block);
                case SOLID -> solid;
                case NON_AIR -> !air;
            };
        }
    }

    /** Neighbor offsets the wand may step to; diagonal adds the edge and corner neighbors of the allowed moves. */
    public static List<BlockPos> steps(boolean up, boolean down, boolean horizontal, boolean diagonal) {
        List<BlockPos> steps = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            int axes = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
            if (axes == 0 || axes > 1 && !diagonal
                || dy > 0 && !up
                || dy < 0 && !down
                || (dx != 0 || dz != 0) && !horizontal) continue;
            steps.add(new BlockPos(dx, dy, dz));
        }
        return steps;
    }

    /** Collects blocks 6-connected to the seed that match, within range on each axis, up to MAX_CONNECTED. */
    public static Set<BlockPos> connected(BlockPos seed, int range, Predicate<BlockPos> matches) {
        return connected(seed, range, matches, pos -> false, 0, steps(true, true, true, false), MAX_CONNECTED);
    }

    /**
     * Collects matching blocks reachable from the seed by the steps, within range on each axis, up to the limit. A
     * path may cross up to {@code gap} cells in a row that pass {@code gapCell}, such as air, without selecting them.
     */
    public static Set<BlockPos> connected(BlockPos seed, int range, Predicate<BlockPos> matches,
        Predicate<BlockPos> gapCell, int gap, List<BlockPos> steps, int limit) {
        return connected(Set.of(seed), range, matches, gapCell, gap, steps, limit);
    }

    /** Flood from all touched cells with one shared limit. Each cell extends the allowed search range. */
    public static Set<BlockPos> connected(Set<BlockPos> seeds, int range, Predicate<BlockPos> matches,
        Predicate<BlockPos> gapCell, int gap, List<BlockPos> steps, int limit) {
        Set<BlockPos> found = new HashSet<>();
        // Most gap cells still allowed on arriving at a cell; settled cells hold MAX_VALUE so they are not requeued.
        Map<BlockPos, Integer> reach = new HashMap<>();
        Deque<BlockPos> pending = new ArrayDeque<>();
        for (BlockPos seed : seeds) {
            reach.put(seed, gap);
            pending.add(seed);
        }
        while (!pending.isEmpty() && found.size() < limit) {
            BlockPos pos = pending.poll();
            int left = reach.get(pos);
            if (left == Integer.MAX_VALUE) continue;
            if (matches.test(pos)) {
                found.add(pos);
                reach.put(pos, Integer.MAX_VALUE);
                left = gap;
            } else if (seeds.contains(pos) || !gapCell.test(pos)) {
                reach.put(pos, Integer.MAX_VALUE);
                continue;
            } else if (--left < 0) continue;
            for (BlockPos step : steps) {
                BlockPos next = new BlockPos(pos.x + step.x, pos.y + step.y, pos.z + step.z);
                if (reach.getOrDefault(next, -1) >= left || !inRange(next, seeds, range)) continue;
                reach.put(next, left);
                pending.add(next);
            }
        }
        return found;
    }

    private static boolean inRange(BlockPos p, Set<BlockPos> seeds, int range) {
        for (BlockPos seed : seeds) {
            if (Math.abs(p.x - seed.x) <= range && Math.abs(p.y - seed.y) <= range && Math.abs(p.z - seed.z) <= range)
                return true;
        }
        return false;
    }

    /** The blocks of disjoint boxes that the filter keeps, merged into boxes. */
    public static List<Cuboid> keep(List<Cuboid> boxes, Predicate<BlockPos> filter) {
        List<BlockPos> kept = new ArrayList<>();
        for (Cuboid box : boxes) for (BlockPos cell : box) if (filter.test(cell)) kept.add(cell);
        return merge(kept);
    }

    /** Merges blocks into disjoint boxes: runs along Z, then equal runs along X, then equal rectangles along Y. */
    public static List<Cuboid> merge(Collection<BlockPos> cells) {
        List<int[]> boxes = new ArrayList<>(cells.size());
        for (BlockPos cell : cells) boxes.add(new int[] { cell.x, cell.y, cell.z, cell.x, cell.y, cell.z });
        return cuboids(join(join(join(boxes, 2), 0), 1));
    }

    /** Counts the distinct XZ columns under the boxes, one X slab at a time. */
    public static long columns(List<Cuboid> boxes) {
        TreeSet<Integer> edges = new TreeSet<>();
        for (Cuboid box : boxes) {
            edges.add(box.min.x);
            edges.add(box.max.x + 1);
        }
        long total = 0;
        Integer slab = null;
        for (int edge : edges) {
            if (slab != null) {
                List<Cuboid> crossing = new ArrayList<>();
                for (Cuboid box : boxes) if (box.min.x <= slab && box.max.x >= slab) crossing.add(box);
                crossing.sort(Comparator.comparingInt(box -> box.min.z));
                long covered = 0;
                long reach = Long.MIN_VALUE;
                for (Cuboid box : crossing) {
                    long from = Math.max(box.min.z, reach + 1);
                    if (box.max.z >= from) {
                        covered += box.max.z - from + 1;
                        reach = box.max.z;
                    }
                }
                total += covered * (edge - slab);
            }
            slab = edge;
        }
        return total;
    }

    /** Joins boxes that touch along an axis and share their extent on the other two axes. */
    private static List<int[]> join(List<int[]> boxes, int axis) {
        int a = (axis + 1) % 3;
        int b = (axis + 2) % 3;
        boxes.sort(
            Comparator.<int[]>comparingInt(box -> box[a])
                .thenComparingInt(box -> box[a + 3])
                .thenComparingInt(box -> box[b])
                .thenComparingInt(box -> box[b + 3])
                .thenComparingInt(box -> box[axis]));
        List<int[]> joined = new ArrayList<>();
        int[] last = null;
        for (int[] box : boxes) {
            if (last != null && last[axis + 3] + 1 == box[axis]
                && last[a] == box[a]
                && last[a + 3] == box[a + 3]
                && last[b] == box[b]
                && last[b + 3] == box[b + 3]) {
                last[axis + 3] = box[axis + 3];
            } else {
                joined.add(last = box);
            }
        }
        return joined;
    }

    private static List<Cuboid> cuboids(List<int[]> boxes) {
        List<Cuboid> result = new ArrayList<>(boxes.size());
        for (int[] box : boxes) result.add(new Cuboid(box[0], box[1], box[2], box[3], box[4], box[5]));
        return result;
    }
}
