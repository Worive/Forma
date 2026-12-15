package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Distances and bounds for an ordered set of block-center pins. */
public final class Measure {

    private Measure() {}

    public static double distance(BlockPos a, BlockPos b) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The length of the path through every pin in order. */
    public static double length(List<BlockPos> pins) {
        double total = 0;
        for (int i = 1; i < pins.size(); i++) total += distance(pins.get(i - 1), pins.get(i));
        return total;
    }

    /** The box spanning every pin, or null without pins. */
    public static Cuboid bounds(List<BlockPos> pins) {
        if (pins.isEmpty()) return null;
        List<Cuboid> cells = new ArrayList<>(pins.size());
        for (BlockPos pin : pins) cells.add(new Cuboid(pin, pin));
        return Cuboid.span(cells);
    }

    public static String blocks(double distance) {
        return String.format(Locale.ROOT, "%.1f", distance);
    }
}
