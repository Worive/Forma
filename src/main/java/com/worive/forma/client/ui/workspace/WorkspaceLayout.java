package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import com.worive.forma.client.ui.core.Rect;

/** Preferred geometry in logical pixels. Fitting a smaller window never changes the saved arrangement. */
final class WorkspaceLayout {

    enum Resource {

        MATERIALS("Materials"),
        HISTORY("History"),
        MASK("Mask"),
        CLIPBOARD("Clipboard");

        final String title;

        Resource(String title) {
            this.title = title;
        }
    }

    enum Side {
        LEFT,
        RIGHT,
        FLOAT
    }

    static final int MIN_WIDTH = 240;
    static final int MIN_HEIGHT = 76;
    static final List<String> MODES = List.of("AUTO", "GRID", "LIST", "ICONS");
    final List<Resource> order = new ArrayList<>(List.of(Resource.values()));
    final EnumSet<Resource> visible = EnumSet.noneOf(Resource.class);
    final Map<Resource, Side> sides = new EnumMap<>(Resource.class);
    final Map<Resource, Integer> weights = new EnumMap<>(Resource.class);
    final int[] heights;
    int left = 284, right = 284;
    Rect picker, previewPicker;
    Rect floating = new Rect(0, 0, 300, 340);
    int inspector = 356, sections = 7, resized = -1, recolorWidth;
    boolean showInspector = true, collapsed;
    String mode = "AUTO";

    WorkspaceLayout(int sectionCount) {
        heights = new int[sectionCount];
        for (Resource resource : order) {
            sides.put(resource, resource == Resource.MATERIALS || resource == Resource.MASK ? Side.LEFT : Side.RIGHT);
            weights.put(resource, 100);
        }
    }

    void move(Resource resource, Side side, Resource before) {
        if (side == Side.FLOAT) {
            // One free window keeps every title reachable, even after a screen resize.
            sides.replaceAll((key, old) -> old == Side.FLOAT ? Side.RIGHT : old);
        }
        sides.put(resource, side);
        if (before == resource) return;
        order.remove(resource);
        order.add(before == null ? order.size() : order.indexOf(before), resource);
    }

    record Fit(Rect world, Map<Resource, Rect> frames, Map<Resource, Side> edges) {}

    boolean fits(int width, int height, int minWorld) {
        return !visible.isEmpty() && width >= MIN_WIDTH + minWorld
            && height >= Math.max(MIN_HEIGHT, visible.size() * 52);
    }

    Fit fit(Rect area, int minWorld) {
        Map<Resource, Rect> frames = new EnumMap<>(Resource.class);
        Map<Resource, Side> edges = new EnumMap<>(Resource.class);
        int room = area.width - minWorld;
        if (!fits(area.width, area.height, minWorld)) return new Fit(area, frames, edges);
        for (Resource resource : order) if (visible.contains(resource)) edges.put(resource, sides.get(resource));
        int columns = room / MIN_WIDTH;
        if (edges.containsValue(Side.FLOAT) && edges.containsValue(Side.LEFT)
            && edges.containsValue(Side.RIGHT)
            && columns < 3) edges.replaceAll((key, edge) -> edge == Side.RIGHT ? Side.LEFT : edge);
        if (columns == 1 && edges.size() > 1) {
            Side edge = edges.containsValue(Side.LEFT) ? Side.LEFT : Side.RIGHT;
            edges.replaceAll((key, old) -> edge);
        }
        if (edges.containsValue(Side.FLOAT)) room -= MIN_WIDTH;
        int l = edges.containsValue(Side.LEFT)
            ? Math.min(left, room - (edges.containsValue(Side.RIGHT) ? MIN_WIDTH : 0))
            : 0;
        int r = edges.containsValue(Side.RIGHT) ? Math.min(right, room - l) : 0;
        Rect world = new Rect(area.x + l, area.y, area.width - l - r, area.height);
        stack(new Rect(area.x, area.y, l, area.height), Side.LEFT, edges, frames);
        stack(new Rect(world.right(), area.y, r, area.height), Side.RIGHT, edges, frames);
        for (Resource resource : order) {
            if (edges.get(resource) != Side.FLOAT) continue;
            frames.put(resource, floatBounds(world, minWorld, floating));
        }
        return new Fit(world, frames, edges);
    }

    static Rect floatBounds(Rect world, int minWorld, Rect preferred) {
        // Leave room for viewport tabs and comparison buttons above, job controls below.
        int inset = Math.min(76, (world.height - MIN_HEIGHT) / 2);
        int w = Math.min(preferred.width, world.width - minWorld);
        int h = Math.min(preferred.height, world.height - 2 * inset);
        int x = clamp(preferred.x, world.x, world.right() - w);
        int y = clamp(preferred.y, world.y + inset, world.bottom() - inset - h);
        return new Rect(x, y, w, h);
    }

    private void stack(Rect area, Side side, Map<Resource, Side> edges, Map<Resource, Rect> frames) {
        if (area.width == 0) return;
        int sum = 0, count = 0;
        for (Resource key : order) {
            if (edges.get(key) != side) continue;
            sum += weights.get(key);
            count++;
        }
        int min = Math.min(MIN_HEIGHT, area.height / count);
        int remaining = area.height - min * count;
        int y = area.y;
        for (Resource key : order) {
            if (edges.get(key) != side) continue;
            int weight = weights.get(key);
            int extra = (int) ((long) remaining * weight / sum);
            frames.put(key, new Rect(area.x, y, area.width, min + extra));
            remaining -= extra;
            sum -= weight;
            y += min + extra;
        }
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    String encode() {
        StringJoiner out = new StringJoiner(",");
        out.add("v2")
            .add(mode)
            .add(collapsed ? "1" : "0")
            .add(showInspector ? "1" : "0");
        for (int n : new int[] { inspector, sections, left, right, floating.x, floating.y, floating.width,
            floating.height, resized, recolorWidth }) out.add(Integer.toString(n));
        for (int height : heights) out.add(Integer.toString(height));
        for (Resource key : order) {
            out.add(key.name())
                .add(
                    sides.get(key)
                        .name())
                .add(visible.contains(key) ? "1" : "0")
                .add(
                    weights.get(key)
                        .toString());
        }
        appendPicker(out, picker);
        appendPicker(out, previewPicker);
        return out.toString();
    }

    private static void appendPicker(StringJoiner out, Rect bounds) {
        Rect r = bounds == null ? Rect.EMPTY : bounds;
        for (int n : new int[] { r.x, r.y, r.width, r.height }) out.add(Integer.toString(n));
    }

    private static Rect readPicker(List<String> fields, int i) {
        int x = number(fields.get(i), 0, 65535);
        int y = number(fields.get(i + 1), 0, 65535);
        int width = number(fields.get(i + 2), 0, 65535);
        int height = number(fields.get(i + 3), 0, 65535);
        if (x == 0 && y == 0 && width == 0 && height == 0) return null;
        if (width == 0 || height == 0) throw new IllegalArgumentException();
        return new Rect(x, y, width, height);
    }

    /** Reject an entire malformed slot before changing any live widgets. */
    static WorkspaceLayout decode(String value, int sectionCount) {
        boolean hasPickers = value.startsWith("v2,");
        if ((!hasPickers && !value.startsWith("v1,")) || value.length() > 1024) return null;
        List<String> fields = List.of(value.split(",", -1));
        int end = 14 + sectionCount + 4 * Resource.values().length;
        if (fields.size() != end + (hasPickers ? 8 : 0) || !MODES.contains(fields.get(1)))
            return null;
        WorkspaceLayout layout = new WorkspaceLayout(sectionCount);
        try {
            layout.mode = fields.get(1);
            layout.collapsed = number(fields.get(2), 0, 1) == 1;
            layout.showInspector = number(fields.get(3), 0, 1) == 1;
            layout.inspector = number(fields.get(4), 256, 65535);
            layout.sections = number(fields.get(5), 0, (1 << sectionCount) - 1);
            layout.left = number(fields.get(6), MIN_WIDTH, 65535);
            layout.right = number(fields.get(7), MIN_WIDTH, 65535);
            layout.floating = new Rect(
                number(fields.get(8), 0, 65535),
                number(fields.get(9), 0, 65535),
                number(fields.get(10), MIN_WIDTH, 65535),
                number(fields.get(11), MIN_HEIGHT, 65535));
            layout.resized = number(fields.get(12), -1, sectionCount - 1);
            layout.recolorWidth = number(fields.get(13), 0, 65535);
            int i = 14;
            for (int j = 0; j < sectionCount; j++) layout.heights[j] = number(fields.get(i++), 0, 65535);
            layout.order.clear();
            boolean floating = false;
            while (i < end) {
                Resource resource = Resource.valueOf(fields.get(i++));
                Side side = Side.valueOf(fields.get(i++));
                if (layout.order.contains(resource) || side == Side.FLOAT && floating) return null;
                floating |= side == Side.FLOAT;
                layout.order.add(resource);
                layout.sides.put(resource, side);
                if (number(fields.get(i++), 0, 1) == 1) layout.visible.add(resource);
                layout.weights.put(resource, number(fields.get(i++), 1, 65535));
            }
            if (hasPickers) {
                layout.picker = readPicker(fields, end);
                layout.previewPicker = readPicker(fields, end + 4);
            }
            return layout;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static int number(String field, int min, int max) {
        int n = Integer.parseInt(field);
        if (n < min || n > max) throw new IllegalArgumentException();
        return n;
    }
}
