package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.worive.forma.common.core.Shape.Preview;

/**
 * A line, smooth curve, or hanging cable through ordered pins, swept with a sphere or a flat deck. Pins may override
 * the
 * footprint radius, and a 1-wide path can mark where it climbs so the editor places stairs and slabs there.
 */
public record BlockPath(int radius, Curve curve, boolean hollow, int slack, boolean inverted, boolean stepped,
    PathSurface surface, boolean closed) {

    public static final int MAX_RADIUS = 6;
    public static final int MAX_POINTS = 64;
    public static final int MAX_LENGTH = 1024;
    public static final int DEFAULT_STRENGTH = 100;
    public static final int MAX_STRENGTH = 200;
    /** Sag depth as a percentage of each segment's horizontal span. */
    public static final int MAX_SLACK = 100;

    public enum Curve {
        STRAIGHT,
        SMOOTH,
        SAG
    }

    /** A pinned point. A negative radius uses the path's radius. */
    public record Pin(BlockPos pos, int radius, int incoming, int outgoing) {

        public static final int INHERIT = -1;

        public Pin {
            if (pos == null || radius < INHERIT || radius > MAX_RADIUS)
                throw new IllegalArgumentException("Invalid pin");
            if (incoming < 0 || incoming > MAX_STRENGTH || outgoing < 0 || outgoing > MAX_STRENGTH)
                throw new IllegalArgumentException("Invalid tangent strength");
        }

        public Pin(BlockPos pos, int radius) {
            this(pos, radius, DEFAULT_STRENGTH, DEFAULT_STRENGTH);
        }

        public Pin(BlockPos pos) {
            this(pos, INHERIT);
        }
    }

    /** The default derivative at a smooth pin. Its Bézier control points are a third of this vector away. */
    public record Tangent(double x, double y, double z) {}

    public static Tangent tangent(BlockPos before, BlockPos after) {
        return new Tangent(
            (after.x - (double) before.x) / 2,
            (after.y - (double) before.y) / 2,
            (after.z - (double) before.z) / 2);
    }

    public enum Step {
        BLOCK,
        SLAB,
        STAIRS
    }

    /**
     * A placed cell: the pin whose half-segment it belongs to, and how a stepped path shapes it. Stairs ascend toward
     * {@code facing}, a horizontal Forge side; other steps keep -1.
     */
    public record Cell(int pin, Step step, int facing, boolean edge) {

        public Cell(int pin, Step step, int facing) {
            this(pin, step, facing, false);
        }
    }

    public BlockPath {
        if (closed && surface != null) throw new IllegalArgumentException("Surface profiles are open");
        if (radius < 0 || radius > MAX_RADIUS) throw new IllegalArgumentException("Invalid path radius");
        if (curve == null || slack < 0 || slack > MAX_SLACK) throw new IllegalArgumentException("Invalid path curve");
    }

    public BlockPath(int radius, boolean smooth, boolean hollow) {
        this(radius, smooth ? Curve.SMOOTH : Curve.STRAIGHT, hollow, 25, false, false);
    }

    public boolean smooth() {
        return curve == Curve.SMOOTH;
    }

    public BlockPath(int radius, Curve curve, boolean hollow, int slack, boolean inverted, boolean stepped) {
        this(radius, curve, hollow, slack, inverted, stepped, null);
    }

    public BlockPath(int radius, Curve curve, boolean hollow, int slack, boolean inverted, boolean stepped,
        PathSurface surface) {
        this(radius, curve, hollow, slack, inverted, stepped, surface, false);
    }

    public BlockPath withClosed(boolean value) {
        return new BlockPath(radius, curve, hollow, slack, inverted, stepped, surface, value);
    }

    public BlockPath withSurface(PathSurface value) {
        return new BlockPath(radius, curve, hollow, slack, inverted, stepped, value, closed && value == null);
    }

    public BlockPath withRadius(int value) {
        return new BlockPath(value, curve, hollow, slack, inverted, stepped, surface, closed);
    }

    public BlockPath withCurve(Curve value) {
        return new BlockPath(radius, value, hollow, slack, inverted, stepped, surface, closed);
    }

    public BlockPath withHollow(boolean value) {
        return new BlockPath(radius, curve, value, slack, inverted, stepped, surface, closed);
    }

    public BlockPath withSlack(int value) {
        return new BlockPath(radius, curve, hollow, value, inverted, stepped, surface, closed);
    }

    public BlockPath withInverted(boolean value) {
        return new BlockPath(radius, curve, hollow, slack, value, stepped, surface, closed);
    }

    public BlockPath withStepped(boolean value) {
        return new BlockPath(radius, curve, hollow, slack, inverted, value, surface, closed);
    }

    /** Whether every pin sweeps a single block, which steps need. */
    public boolean oneWide(List<Pin> pins) {
        for (Pin pin : pins) if (radius(pin) != 0) return false;
        return true;
    }

    public static boolean canAppend(List<BlockPos> points, BlockPos point) {
        if (point == null || points.size() >= MAX_POINTS) return false;
        if (points.isEmpty()) return true;
        BlockPos last = points.get(points.size() - 1);
        return !last.equals(point) && length(points) + distance(last, point) <= MAX_LENGTH;
    }

    public static boolean fits(List<BlockPos> points) {
        return points.size() <= MAX_POINTS && length(points) <= MAX_LENGTH;
    }

    public boolean accepts(List<BlockPos> points) {
        if (!fits(points)) return false;
        if (!closed) return true;
        int n = points.size();
        return n >= 3 && length(points) + distance(points.get(n - 1), points.get(0)) <= MAX_LENGTH
            && points.stream()
                .distinct()
                .count() == n;
    }

    public List<BlockPos> blocks(List<BlockPos> points, Selection selection, int worldHeight) {
        var result = cells(pins(points), selection, worldHeight);
        return result == null ? List.of() : new ArrayList<>(result.keySet());
    }

    /** Gathers all cells before clipping for a reflected placement. */
    public List<BlockPos> blocks(List<BlockPos> points) {
        return blocks(points, null, 0);
    }

    public Preview preview(List<BlockPos> points, Selection selection, int worldHeight) {
        return Shape.previewCells(blocks(points, selection, worldHeight));
    }

    public static List<Pin> pins(List<BlockPos> points) {
        List<Pin> pins = new ArrayList<>(points.size());
        for (BlockPos point : points) pins.add(new Pin(point));
        return pins;
    }

    /** The placed cells in path order, clipped to the selection and world height unless the selection is null. */
    public Map<BlockPos, Cell> cells(List<Pin> pins, Selection selection, int worldHeight) {
        return cells(pins, selection, worldHeight, null);
    }

    /** A centerline sample between pins endPin - 1 and endPin, where endPin == pin count wraps to pin zero. */
    public record Point(double x, double y, double z, int endPin, double fraction) {

        double pin() {
            return endPin - 1 + fraction;
        }
    }

    static boolean closedLine(List<Point> line) {
        if (line.size() < 4) return false;
        Point first = line.get(0), last = line.get(line.size() - 1);
        return first.x == last.x && first.y == last.y && first.z == last.z;
    }

    /** The same unrounded centerline drives picking, round paths and road surfaces. */
    public List<Point> centerline(List<Pin> pins) {
        List<BlockPos> points = new ArrayList<>(pins.size());
        for (Pin pin : pins) points.add(pin.pos());
        if (pins.isEmpty() || !accepts(points)) return List.of();

        if (surface != null && pins.size() > surface.split()) {
            int split = surface.split();
            BlockPath profile = withSurface(null);
            List<Point> joined = new ArrayList<>(profile.centerline(pins.subList(0, split)));
            for (Point p : profile.centerline(pins.subList(split, pins.size())))
                joined.add(new Point(p.x, p.y, p.z, split + p.endPin, p.fraction));
            return joined;
        }
        BlockPos first = points.get(0);
        List<Point> line = new ArrayList<>();
        line.add(new Point(first.x, first.y, first.z, 1, 0));
        int n = points.size();
        for (int i = 1; i < n || closed && i == n; i++) {
            Pin from = pins.get(i - 1);
            Pin to = pins.get(i % n);
            BlockPos start = from.pos;
            BlockPos end = to.pos;
            BlockPos before = closed || i >= 2 ? points.get((i + n - 2) % n) : start;
            BlockPos after = closed || i + 1 < n ? points.get((i + 1) % n) : end;
            Tangent outgoing = tangent(before, end);
            Tangent incoming = tangent(start, after);
            double fromStrength = from.outgoing / (double) DEFAULT_STRENGTH;
            double toStrength = to.incoming / (double) DEFAULT_STRENGTH;
            double sag = curve == Curve.SAG ? sagDepth(start, end) : 0;
            long steps = distance(start, end);
            if (curve == Curve.SMOOTH) steps = 2 * (steps + distance(before, start) + distance(end, after));
            if (curve == Curve.SAG) steps = 2 * (steps + 2 * (long) Math.ceil(sag));
            Catenary hang = sag > 0 ? new Catenary(horizontal(start, end), sag) : null;
            for (int j = 1; j <= steps; j++) {
                double t = (double) j / steps;
                double x = coordinate(start.x, end.x, outgoing.x * fromStrength, incoming.x * toStrength, t);
                double z = coordinate(start.z, end.z, outgoing.z * fromStrength, incoming.z * toStrength, t);
                double y = coordinate(start.y, end.y, outgoing.y * fromStrength, incoming.y * toStrength, t);
                if (hang != null)
                    y = start.y + t * (end.y - (double) start.y) + (inverted ? 1 : -1) * sag * hang.drop(t);
                line.add(new Point(x, y, z, i, t));
            }
        }
        return line;
    }

    public PathSurface.Mesh surfaceMesh(List<Pin> pins, Selection selection, int worldHeight) {
        if (surface == null || pins.size() < surface.split() + 2) return new PathSurface.Mesh(Map.of(), -1);
        List<Point> line = centerline(pins);
        return line.isEmpty() ? new PathSurface.Mesh(Map.of(), -1) : surface.mesh(line, selection, worldHeight);
    }

    /** A deck replaces the round footprint, including its hollow, step and radius settings. */
    public Map<BlockPos, Cell> cells(List<Pin> pins, Selection selection, int worldHeight, PathDeck deck) {
        if (surface != null) {
            PathSurface.Mesh mesh = surfaceMesh(pins, selection, worldHeight);
            return mesh == null ? null : mesh.cells();
        }
        List<Point> line = centerline(pins);
        if (line.isEmpty()) return Map.of();
        if (deck != null) return deck.cells(line, selection, worldHeight);

        Map<BlockPos, Sample> centers = new LinkedHashMap<>();
        BlockPos previous = pins.get(0).pos;
        centers.put(previous, new Sample(0, radius(pins.get(0))));
        for (int j = 1; j < line.size(); j++) {
            Point point = line.get(j);
            int i = point.endPin;
            double t = point.fraction;
            int fromRadius = radius(pins.get(i - 1));
            int end = i % pins.size();
            int toRadius = radius(pins.get(end));
            Sample sample = new Sample(
                t < 0.5 ? i - 1 : end,
                (int) Math.round(fromRadius + t * (toRadius - fromRadius)));
            BlockPos cell = new BlockPos(round(point.x), round(point.y), round(point.z));
            connect(centers, previous, cell, sample);
            previous = cell;
        }

        Map<BlockPos, Cell> steps = stepped && oneWide(pins) ? steps(centers) : Map.of();
        Map<BlockPos, Integer> volume = sweep(centers);
        Map<BlockPos, Cell> cells = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, Integer> entry : volume.entrySet()) {
            BlockPos cell = entry.getKey();
            if (selection != null && (cell.y < 0 || cell.y >= worldHeight || !selection.allows(cell.x, cell.y, cell.z)))
                continue;
            if (hollow && Shape.faces(cell, volume.keySet()) == 0) continue;
            Cell step = steps.get(cell);
            cells.put(cell, step != null ? step : new Cell(entry.getValue(), Step.BLOCK, -1));
        }
        return cells;
    }

    private int radius(Pin pin) {
        return pin.radius() < 0 ? radius : pin.radius();
    }

    private double sagDepth(BlockPos start, BlockPos end) {
        return horizontal(start, end) * slack / 100.0;
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        return Math.hypot((double) a.x - b.x, (double) a.z - b.z);
    }

    /**
     * A hanging chain whose lowest point sits {@code sag} below the chord at mid-span: y = a·cosh(x/a), with the
     * catenary parameter solved from the span and the sag.
     */
    private static final class Catenary {

        private final double shape;
        private final double rise;

        Catenary(double span, double sag) {
            // s/L = (cosh(k/2) - 1) / k with k = L/a grows with k, so bisection finds k.
            double ratio = sag / span;
            double low = 1e-9, high = 64;
            for (int i = 0; i < 100; i++) {
                double mid = (low + high) / 2;
                if ((Math.cosh(mid / 2) - 1) / mid < ratio) low = mid;
                else high = mid;
            }
            shape = (low + high) / 2;
            rise = Math.cosh(shape / 2) - 1;
        }

        /** How far below the chord the chain hangs at t, from 0 at the pins to 1 at mid-span. */
        double drop(double t) {
            return (Math.cosh(shape / 2) - Math.cosh(shape * (t - 0.5))) / rise;
        }
    }

    private record Sample(int pin, int radius) {}

    private static long length(List<BlockPos> points) {
        long length = 0;
        for (int i = 1; i < points.size(); i++) length += distance(points.get(i - 1), points.get(i));
        return length;
    }

    private static long distance(BlockPos a, BlockPos b) {
        return Math.abs((long) a.x - b.x) + Math.abs((long) a.y - b.y) + Math.abs((long) a.z - b.z);
    }

    private double coordinate(int start, int end, double from, double to, double t) {
        if (curve != Curve.SMOOTH) return start + t * (end - (double) start);
        // Cubic Hermite with independently scaled endpoint tangents. Default strengths give Catmull–Rom.
        double delta = end - (double) start;
        return start + t * (from + t * (3 * delta - 2 * from - to + t * (from + to - 2 * delta)));
    }

    static int round(double coordinate) {
        long rounded = Math.round(coordinate);
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, rounded));
    }

    private static void connect(Map<BlockPos, Sample> centers, BlockPos from, BlockPos to, Sample sample) {
        // Bridge diagonal samples so a one-block path has a connected face at every step.
        int x = from.x;
        int y = from.y;
        int z = from.z;
        while (x != to.x || y != to.y || z != to.z) {
            if (x != to.x) x += Integer.compare(to.x, x);
            else if (z != to.z) z += Integer.compare(to.z, z);
            else y += Integer.compare(to.y, y);
            centers.putIfAbsent(new BlockPos(x, y, z), sample);
        }
    }

    /**
     * Shapes the top of each column the path crosses: stairs where the previous or next column sits one block lower,
     * ascending away from it, and a slab where both do.
     */
    private static Map<BlockPos, Cell> steps(Map<BlockPos, Sample> centers) {
        List<BlockPos> tops = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        BlockPos column = null;
        for (Map.Entry<BlockPos, Sample> entry : centers.entrySet()) {
            BlockPos cell = entry.getKey();
            if (column != null && column.x == cell.x && column.z == cell.z) {
                if (cell.y > column.y) {
                    column = cell;
                    owners.set(owners.size() - 1, entry.getValue().pin);
                    tops.set(tops.size() - 1, cell);
                }
                continue;
            }
            column = cell;
            tops.add(cell);
            owners.add(entry.getValue().pin);
        }
        Map<BlockPos, Cell> steps = new HashMap<>();
        for (int i = 0; i < tops.size(); i++) {
            BlockPos top = tops.get(i);
            if (centers.containsKey(top.add(new BlockPos(0, 1, 0)))) continue;
            BlockPos lowerBefore = i > 0 && tops.get(i - 1).y == top.y - 1 ? tops.get(i - 1) : null;
            BlockPos lowerAfter = i + 1 < tops.size() && tops.get(i + 1).y == top.y - 1 ? tops.get(i + 1) : null;
            Cell cell;
            if (lowerBefore != null && lowerAfter != null) cell = new Cell(owners.get(i), Step.SLAB, -1);
            else if (lowerBefore != null || lowerAfter != null) {
                BlockPos lower = lowerBefore != null ? lowerBefore : lowerAfter;
                cell = new Cell(owners.get(i), Step.STAIRS, side(top.x - lower.x, top.z - lower.z));
            } else continue;
            steps.putIfAbsent(top, cell);
        }
        return steps;
    }

    /** The horizontal Forge side of a unit step: 2 north, 3 south, 4 west, 5 east. */
    static int side(int dx, int dz) {
        return dx > 0 ? 5 : dx < 0 ? 4 : dz > 0 ? 3 : 2;
    }

    private Map<BlockPos, Integer> sweep(Map<BlockPos, Sample> centers) {
        Map<Integer, List<BlockPos>> footprints = new HashMap<>();
        Map<BlockPos, Integer> volume = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, Sample> entry : centers.entrySet()) {
            Sample sample = entry.getValue();
            for (BlockPos offset : footprints.computeIfAbsent(sample.radius, BlockPath::footprint)) {
                volume.putIfAbsent(
                    entry.getKey()
                        .add(offset),
                    sample.pin);
            }
        }
        return volume;
    }

    private static List<BlockPos> footprint(int radius) {
        List<BlockPos> footprint = new ArrayList<>();
        for (int y = -radius; y <= radius; y++) {
            for (int z = -radius; z <= radius; z++) {
                for (int x = -radius; x <= radius; x++) {
                    if (x * x + y * y + z * z <= radius * radius) footprint.add(new BlockPos(x, y, z));
                }
            }
        }
        return footprint;
    }
}
