package com.worive.forma.client.editor;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** A display-only cut plane or single layer for inspecting the interior of an isolated selection. */
public final class Cutaway {

    private int axis = 1;
    private boolean low;
    private int layers;
    private boolean single;

    public boolean single() {
        return single;
    }

    public void single(boolean value) {
        single = value;
    }

    public String layerLabel() {
        return single && bounds != null ? "Layer " + "XYZ".charAt(axis) + " " + boundary() : "Single layer";
    }

    private Cuboid bounds;

    public void reset(Cuboid bounds) {
        this.bounds = bounds;
        single = false;
        axis = 1;
        low = false;
        layers = 0;
    }

    private int value(BlockPos p) {
        return axis == 0 ? p.x : axis == 1 ? p.y : p.z;
    }

    public int layers() {
        return layers;
    }

    public int limit() {
        return bounds == null ? 0 : value(bounds.max) - value(bounds.min);
    }

    public void layers(int count) {
        layers = Math.max(0, Math.min(count, limit()));
    }

    public int side() {
        return low ? -axis - 1 : axis + 1;
    }

    public String label() {
        return "XYZ".charAt(axis) + (low ? "−" : "+");
    }

    public void nextAxis() {
        axis = (axis + 1) % 3;
        layers(layers);
    }

    public void flip() {
        low = !low;
    }

    private int boundary() {
        return low ? value(bounds.min) + layers : value(bounds.max) - layers;
    }

    public Cuboid clip(Cuboid box) {
        if (bounds == null || layers == 0 && !single) return box;
        int edge = boundary();
        if (single) {
            if (value(box.min) > edge || value(box.max) < edge) return null;
            return switch (axis) {
                case 0 -> new Cuboid(
                    new BlockPos(edge, box.min.y, box.min.z),
                    new BlockPos(edge, box.max.y, box.max.z));
                case 1 -> box.withHeight(edge, edge);
                default -> new Cuboid(
                    new BlockPos(box.min.x, box.min.y, edge),
                    new BlockPos(box.max.x, box.max.y, edge));
            };
        }
        if (low ? value(box.max) < edge : value(box.min) > edge) return null;
        int remove = low ? edge - value(box.min) : edge - value(box.max);
        if (low ? remove <= 0 : remove >= 0) return box;
        return box.contracted(new BlockPos(axis == 0 ? remove : 0, axis == 1 ? remove : 0, axis == 2 ? remove : 0));
    }
}
