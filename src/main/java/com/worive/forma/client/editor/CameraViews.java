package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState.CameraView;

/** The ordered, named camera views of one world, saved through a sink whenever they change. */
public final class CameraViews {

    public record Named(String name, CameraView view) {}

    private final List<Named> views = new ArrayList<>();
    private Consumer<String[]> sink = lines -> {};

    /** Replaces the views with the stored lines and saves later changes through the sink. */
    public void bind(String[] stored, Consumer<String[]> sink) {
        views.clear();
        for (String line : stored) {
            Named named = decode(line);
            if (named != null) views.add(named);
        }
        this.sink = sink;
    }

    public List<Named> list() {
        return Collections.unmodifiableList(views);
    }

    /** Appends a view; a blank name becomes "View N". Returns its index. */
    public int add(String name, CameraView view) {
        String trimmed = name.trim();
        views.add(new Named(trimmed.isEmpty() ? "View " + (views.size() + 1) : trimmed, view));
        changed();
        return views.size() - 1;
    }

    public void rename(int index, String name) {
        if (name.isBlank()) return;
        views.set(index, new Named(name.trim(), views.get(index).view));
        changed();
    }

    public void update(int index, CameraView view) {
        views.set(index, new Named(views.get(index).name, view));
        changed();
    }

    public void remove(int index) {
        views.remove(index);
        changed();
    }

    /** Moves a view by the offset; returns its new index. */
    public int move(int index, int offset) {
        int target = index + offset;
        if (target < 0 || target >= views.size()) return index;
        views.add(target, views.remove(index));
        changed();
        return target;
    }

    private void changed() {
        sink.accept(
            views.stream()
                .map(CameraViews::encode)
                .toArray(String[]::new));
    }

    private static String encode(Named named) {
        CameraView v = named.view;
        return String.join(
            "|",
            Integer.toString(v.dimension()),
            Double.toString(v.x()),
            Double.toString(v.y()),
            Double.toString(v.z()),
            Float.toString(v.yaw()),
            Float.toString(v.pitch()),
            Boolean.toString(v.centered()),
            named.name);
    }

    private static Named decode(String line) {
        String[] part = line.split("\\|", 8);
        if (part.length < 8 || part[7].isBlank()) return null;
        try {
            return new Named(
                part[7],
                new CameraView(
                    Double.parseDouble(part[1]),
                    Double.parseDouble(part[2]),
                    Double.parseDouble(part[3]),
                    Float.parseFloat(part[4]),
                    Float.parseFloat(part[5]),
                    Boolean.parseBoolean(part[6]),
                    Integer.parseInt(part[0])));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
