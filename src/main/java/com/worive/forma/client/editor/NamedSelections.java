package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

/** Geometry only. A recalled selection has no material, clipboard or camera side effects. */
public final class NamedSelections {

    public record Saved(String name, List<Cuboid> boxes) {}

    private final List<Saved> saved = new ArrayList<>();
    private Consumer<String[]> persist = lines -> {};

    public List<Saved> list() {
        return java.util.Collections.unmodifiableList(saved);
    }

    public void bind(String[] lines, Consumer<String[]> sink) {
        saved.clear();
        persist = sink;
        for (String line : lines) {
            String[] fields = line.split("[|]");
            if (fields.length < 2 || !available(fields[0])) continue;
            List<Cuboid> boxes = new ArrayList<>();
            try {
                for (int i = 1; i < fields.length; i++) {
                    String[] values = fields[i].split(",");
                    if (values.length != 6) throw new NumberFormatException();
                    boxes.add(new Cuboid(point(values, 0), point(values, 3)));
                }
                saved.add(new Saved(fields[0], List.copyOf(boxes)));
            } catch (NumberFormatException ignored) {
                // A damaged record must not prevent the rest of the library from loading.
            }
        }
    }

    private static BlockPos point(String[] fields, int offset) {
        return new BlockPos(
            Integer.parseInt(fields[offset]),
            Integer.parseInt(fields[offset + 1]),
            Integer.parseInt(fields[offset + 2]));
    }

    public boolean available(String name) {
        return !name.trim()
            .isEmpty() && !name.contains("|")
            && saved.stream()
                .noneMatch(entry -> entry.name.equalsIgnoreCase(name.trim()));
    }

    public void save(String name, Selection selection) {
        if (!available(name) || selection.count() == 0) return;
        saved.add(new Saved(name.trim(), List.copyOf(selection.disjointSnapshot())));
        flush();
    }

    public void rename(int index, String name) {
        if (!available(name)) return;
        saved.set(index, new Saved(name.trim(), saved.get(index).boxes));
        flush();
    }

    public void remove(int index) {
        saved.remove(index);
        flush();
    }

    private void flush() {
        persist.accept(
            saved.stream()
                .map(entry -> {
                    StringBuilder line = new StringBuilder(entry.name);
                    for (Cuboid box : entry.boxes) {
                        line.append('|')
                            .append(box.min.x)
                            .append(',')
                            .append(box.min.y)
                            .append(',')
                            .append(box.min.z)
                            .append(',')
                            .append(box.max.x)
                            .append(',')
                            .append(box.max.y)
                            .append(',')
                            .append(box.max.z);
                    }
                    return line.toString();
                })
                .toArray(String[]::new));
    }
}
