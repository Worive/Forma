package com.worive.forma.common.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.worive.forma.common.core.BlockPath.Cell;
import com.worive.forma.common.core.BlockPath.Point;
import com.worive.forma.common.core.BlockPath.Step;

/** A single road surface, centered on the pins. The two outside lanes can carry one-block curbs. */
public record PathDeck(int radius, boolean curbs, int pierSpacing) {

    public PathDeck(int radius, boolean curbs) {
        this(radius, curbs, 0);
    }

    public PathDeck {
        if (pierSpacing < 0 || pierSpacing > PathCopies.MAX_SPACING)
            throw new IllegalArgumentException("Invalid pier spacing");
        if (radius < 1 || radius > BlockPath.MAX_RADIUS) throw new IllegalArgumentException("Invalid deck radius");
    }

    public int width() {
        return 2 * radius + 1;
    }

    record Surface(double distance, int y, int pin, boolean pastEnd, int lane) {}

    /** Only fill clear columns with a foundation within 64 blocks. Never replace the foundation. */
    public void addPiers(List<Point> line, Map<BlockPos, BlockVariant> deck, Selection clip,
        Predicate<BlockPos> clear) {
        if (pierSpacing == 0) return;
        // Rounding a point on a slope can land above or below the deck's projected surface.
        Map<BlockPos, BlockPos> floors = new LinkedHashMap<>();
        for (BlockPos pos : deck.keySet()) {
            BlockPos column = new BlockPos(pos.x, 0, pos.z);
            floors.merge(column, pos, (a, b) -> a.y < b.y ? a : b);
        }
        for (BlockPos sample : PathCopies.anchors(line, pierSpacing)) {
            BlockPos anchor = floors.remove(new BlockPos(sample.x, 0, sample.z));
            if (anchor == null) continue;
            BlockVariant material = deck.get(anchor);
            if (material == null) continue;
            int y = anchor.y - 1;
            while (y >= 0 && anchor.y - y <= 65) {
                BlockPos pos = new BlockPos(anchor.x, y, anchor.z);
                if (!clear.test(pos)) {
                    for (int level = y + 1; level < anchor.y; level++)
                        deck.putIfAbsent(new BlockPos(anchor.x, level, anchor.z), material);
                    break;
                }
                if (!clip.allows(pos.x, y, pos.z)) break;
                y--;
            }
        }
    }

    static Map<BlockPos, Surface> surface(List<Point> line, int radius, boolean profile) {
        // Project onto the unrounded centerline. The nearest span owns each column, so the outside of a
        // bend stays filled and the inside doesn't get a curb across the road where two spans overlap.
        boolean closed = BlockPath.closedLine(line);
        Map<BlockPos, Surface> columns = new LinkedHashMap<>();
        for (int i = 1; i < line.size(); i++) {
            Point a = line.get(i - 1);
            Point b = line.get(i);
            double dx = b.x() - a.x(), dz = b.z() - a.z();
            double lengthSquared = dx * dx + dz * dz;
            if (lengthSquared == 0) continue;
            int x0 = BlockPath.round(Math.min(a.x(), b.x())), x1 = BlockPath.round(Math.max(a.x(), b.x()));
            int z0 = BlockPath.round(Math.min(a.z(), b.z())), z1 = BlockPath.round(Math.max(a.z(), b.z()));
            int extent = Math.max(2, radius);
            for (int x = -extent; x <= x1 - x0 + extent; x++) {
                for (int z = -extent; z <= z1 - z0 + extent; z++) {
                    double rx = x0 + x - a.x(), rz = z0 + z - a.z();
                    double projection = (rx * dx + rz * dz) / lengthSquared;
                    double t = Math.max(0, Math.min(1, projection));
                    double distance = Math.hypot(rx - t * dx, rz - t * dz);
                    // Leave a full curb lane outside the face-connected center on narrow diagonals.
                    if (distance >= radius + (!profile && radius == 1 ? Math.sqrt(0.5) : 0.5)) continue;
                    BlockPos column = new BlockPos(x0 + x, 0, z0 + z);
                    Surface old = columns.get(column);
                    if (old != null && old.distance <= distance) continue;
                    // Keep the entire last row where the end plane crosses the middle of a voxel.
                    double overrun = projection - t;
                    boolean pastEnd = !closed && (i == 1 && overrun < 0 || i == line.size() - 1 && overrun > 0)
                        && overrun * overrun * lengthSquared > 0.25;
                    int y = BlockPath.round(a.y() + t * (b.y() - a.y()));
                    int pin = BlockPath.round(a.pin() + t * (b.pin() - a.pin()));
                    if (closed && pin == line.get(line.size() - 1)
                        .endPin()) pin = 0;
                    int lane = profile ? BlockPath.round((dx * rz - dz * rx) / Math.sqrt(lengthSquared)) : 0;
                    columns.put(column, new Surface(distance, y, pin, pastEnd, lane));
                }
            }
        }

        return columns;
    }

    Map<BlockPos, Cell> cells(List<Point> line, Selection selection, int height) {
        Map<BlockPos, Surface> columns = surface(line, radius, false);
        Map<BlockPos, Cell> cells = new LinkedHashMap<>();
        columns.forEach((column, surface) -> {
            if (surface.pastEnd) return;
            // A three-wide diagonal needs the face neighbors of its center blocks clear of curbs.
            boolean edge = radius == 1 ? surface.distance > Math.sqrt(0.5) : surface.distance >= radius - 0.5;
            Cell cell = new Cell(surface.pin, Step.BLOCK, -1, edge);
            for (int dy = 0; dy <= (edge && curbs ? 1 : 0); dy++) {
                int y = surface.y + dy;
                if (selection == null || y >= 0 && y < height && selection.allows(column.x, y, column.z))
                    cells.put(new BlockPos(column.x, y, column.z), cell);
            }
        });
        return cells;
    }
}
