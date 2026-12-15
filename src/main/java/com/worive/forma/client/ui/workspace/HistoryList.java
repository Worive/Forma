package com.worive.forma.client.ui.workspace;

import java.util.Locale;
import java.util.function.Consumer;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.Cuboid;

final class HistoryList extends Widget {

    static final int ROW = 26;
    private final BuildActions builds;
    private BuildTimeline timeline = BuildTimeline.EMPTY;
    private int first;
    private int focusedRow;
    private int pressedRow = -1;
    private int dragOffset = -1;
    private int previousRows;
    private final Consumer<Cuboid> frame;
    private final Widget menu = Workspace.popup();
    private Input menuInput;
    private int menuRow;
    private int pressedFrame = -1;

    HistoryList(BuildActions builds, Consumer<Cuboid> frame) {
        this.builds = builds;
        this.frame = frame;
        Button item = menu.add(new Button("Look at edit", Icon.FRAME, () -> {
            menuInput.closePopup();
            lookAt(menuRow);
        }));
        item.quiet = true;
        item.iconPixels = 20;
    }

    private Cuboid boundsOf(int row) {
        return row > 0 && row <= timeline.entries.size() ? timeline.entries.get(row - 1).bounds : null;
    }

    private void lookAt(int row) {
        Cuboid bounds = boundsOf(row);
        if (bounds != null) frame.accept(bounds);
    }

    private static Rect frameButton(Rect area) {
        return new Rect(area.right() - 22, area.y + 3, 18, 18);
    }

    // History stores display labels. Check removal before move because the words overlap.
    private record LabelRule(Icon icon, String... words) {}

    private static final LabelRule[] RULES = { new LabelRule(Icon.BIOME, "biome", "regenerate"),
        new LabelRule(Icon.STACK, "stack"), new LabelRule(Icon.ERASE, "erase", "remove", "cleanup"),
        new LabelRule(Icon.TRANSFORM, "move"), new LabelRule(Icon.RECOLOR, "recolor"),
        new LabelRule(Icon.CLIPBOARD, "paste"), new LabelRule(Icon.BRUSH, "paint"),
        new LabelRule(Icon.SMOOTH, "smooth"), new LabelRule(Icon.HOLLOW, "hollow"), new LabelRule(Icon.SHAPE, "shape"),
        new LabelRule(Icon.GENERATE, "deform", "generate"),
        new LabelRule(Icon.SCULPT, "sculpt", "raise", "lower", "terrain"),
        new LabelRule(Icon.SURFACE, "drain", "still", "waterfall", "liquid"), new LabelRule(Icon.VEGETATION, "plant"),
        new LabelRule(Icon.FILL, "replace", "fill") };

    static Icon toolIcon(String label) {
        String text = label.toLowerCase(Locale.ROOT);
        for (LabelRule rule : RULES) {
            for (String keyword : rule.words) if (text.contains(keyword)) return rule.icon;
        }
        return Icon.CUBE;
    }

    private void sync() {
        BuildTimeline latest = builds.timeline();
        int rows = visibleRows();
        boolean changed = timeline.position != latest.position || !timeline.entries.equals(latest.entries);
        timeline = latest;
        if (changed) focusedRow = timeline.position;
        if (changed || rows != previousRows) reveal(focusedRow);
        previousRows = rows;
    }

    void focusCurrent(Input input) {
        sync();
        if (timeline.entries.isEmpty()) return;
        focusedRow = timeline.position;
        reveal(focusedRow);
        input.focus(this);
    }

    private int visibleRows() {
        return Math.max(1, bounds.height / ROW);
    }

    private int scrollLimit() {
        return Math.max(0, timeline.entries.size() + 1 - visibleRows());
    }

    private void scrollTo(int value) {
        first = Math.max(0, Math.min(scrollLimit(), value));
    }

    private void reveal(int row) {
        scrollTo(Math.min(row, Math.max(first, row - visibleRows() + 1)));
    }

    private int rowAt(int x, int y) {
        if (!bounds.contains(x, y) || x >= bounds.x + rowWidth()) return -1;
        int offset = (y - bounds.y) / ROW;
        return offset < visibleRows() && first + offset <= timeline.entries.size() ? first + offset : -1;
    }

    private int rowWidth() {
        return bounds.width - (scrollLimit() > 0 ? 9 : 0);
    }

    private Rect thumb() {
        int height = Math.max(18, bounds.height * visibleRows() / (timeline.entries.size() + 1));
        int y = bounds.y + (bounds.height - height) * first / Math.max(1, scrollLimit());
        return new Rect(bounds.right() - 5, y, 4, height);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        sync();
        if (timeline.entries.isEmpty()) {
            paint.fit("No edits yet", new Rect(bounds.x + 2, bounds.y + 5, bounds.width - 4, 18), Theme.MUTED, false);
            return;
        }
        for (int row = first; row <= timeline.entries.size() && row < first + visibleRows(); row++) {
            drawRow(paint, input, row);
        }
        if (scrollLimit() > 0) {
            paint.fill(new Rect(bounds.right() - 5, bounds.y, 4, bounds.height), Theme.WELL);
            paint.fill(thumb(), Theme.MUTED);
        }
    }

    private Rect rowArea(int row) {
        return new Rect(bounds.x, bounds.y + (row - first) * ROW, rowWidth(), ROW - 2);
    }

    static String jumpLabel(BuildTimeline timeline, int row) {
        if (!timeline.canNavigate(row)) return "";
        boolean forward = timeline.replaysForward(row);
        String verb = forward ? "Redo " : "Undo ";
        if (row == timeline.position) return verb + "partial edit";
        // The first step can finish or reverse an interrupted edit without moving the cursor.
        int first = forward ? timeline.redoTarget() : timeline.undoTarget();
        int edits = Math.abs(row - first) + 1;
        return verb + edits + (edits == 1 ? " edit" : " edits");
    }

    private void drawRow(Paint paint, Input input, int row) {
        Rect area = rowArea(row);
        boolean current = row == timeline.position;
        boolean focused = input.focused(this) && row == focusedRow;
        boolean hovered = input.hovered(this, area);
        if (current) {
            paint.roundedFill(area, Theme.CORNER, Theme.ACTIVE);
        } else if (row == pressedRow || hovered) {
            paint.roundedFill(area, Theme.CORNER, Theme.CONTROL);
        }
        if (focused) Theme.focus(paint, area);
        BuildTimeline.Entry entry = row == 0 ? null : timeline.entries.get(row - 1);
        String label = entry == null ? "History start" : entry.label;
        boolean temporary = entry != null && entry.sessionOnly();
        Icon icon = entry == null || temporary ? Icon.CLOCK : toolIcon(label);
        icon.draw(paint, area.x + 6, area.y + 5, 14, temporary ? Theme.PREVIEW : current ? Theme.ACCENT : Theme.MUTED);
        boolean showFrame = entry != null && entry.bounds != null && (area.width >= 270 || focused || hovered);
        boolean overFrame = showFrame && input.hovered(this, frameButton(area));
        String detail = current
            ? (timeline.interrupted() ? "Partial" : "Current")
                + (entry != null && area.width >= 270 ? " · " + (entry.blocks + entry.entities) : "")
            : entry != null && area.width >= 190 ? Integer.toString(entry.blocks + entry.entities) : "";
        if (!overFrame && (hovered || focused && input.focusVisible(this)) && builds.canNavigate(row)) {
            detail = jumpLabel(timeline, row);
        }
        int detailWidth = detail.isEmpty() ? 0 : paint.monoWidth(detail) + 10;
        int frameWidth = showFrame ? 22 : 0;
        int inset = 26;
        paint.label(
            label,
            new Rect(area.x + inset, area.y, area.width - detailWidth - frameWidth - inset - 8, area.height),
            row <= timeline.position ? Theme.TEXT : Theme.MUTED,
            Face.BODY,
            Align.LEFT);
        if (!detail.isEmpty()) {
            paint.label(
                detail,
                new Rect(area.right() - detailWidth - frameWidth, area.y, detailWidth - 8, area.height),
                current ? Theme.TEXT : Theme.MUTED,
                Face.MONO,
                Align.RIGHT);
        }
        if (showFrame) {
            Rect button = frameButton(area);
            if (overFrame) paint.roundedFill(button, Theme.CORNER, Theme.ACTIVE);
            Icon.FRAME.draw(paint, button.x + 1, button.y + 1, 16, Theme.TEXT);
        }
    }

    @Override
    protected boolean focusable() {
        return !builds.timeline().entries.isEmpty();
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        sync();
        if (button == 1) {
            int row = rowAt(x, y);
            if (row < 0 || boundsOf(row) == null) return false;
            focusedRow = row;
            menuInput = input;
            menuRow = row;
            Rect area = input.screen();
            int left = Math.max(area.x, Math.min(x, area.right() - 180));
            int top = Math.max(area.y, Math.min(y, area.bottom() - 35));
            menu.bounds = new Rect(left, top, 180, 35);
            for (Widget item : menu.childrenView()) item.bounds = new Rect(left + 4, top + 4, 172, 27);
            input.openPopup(menu);
            return true;
        }
        if (button != 0) return false;
        if (scrollLimit() > 0 && x >= bounds.x + rowWidth()) {
            Rect thumb = thumb();
            dragOffset = thumb.contains(x, y) ? y - thumb.y : thumb.height / 2;
            move(input, x, y);
            return true;
        }
        int row = rowAt(x, y);
        if (row < 0 || timeline.entries.isEmpty()) return false;
        focusedRow = row;
        if (boundsOf(row) != null && frameButton(rowArea(row)).contains(x, y)) {
            pressedFrame = row;
            return true;
        }
        if (!builds.canNavigate(row)) return false;
        pressedRow = row;
        return true;
    }

    @Override
    protected void move(Input input, int x, int y) {
        if (dragOffset < 0 || scrollLimit() == 0) return;
        int track = Math.max(1, bounds.height - thumb().height);
        scrollTo((int) Math.round((y - bounds.y - dragOffset) * (double) scrollLimit() / track));
    }

    @Override
    protected void up(Input input, int x, int y) {
        if (pressedFrame >= 0 && pressedFrame == rowAt(x, y) && frameButton(rowArea(pressedFrame)).contains(x, y)) {
            lookAt(pressedFrame);
        } else if (pressedRow >= 0 && pressedRow == rowAt(x, y)) builds.navigate(pressedRow);
        cancelCapture();
    }

    @Override
    protected void cancelCapture() {
        pressedRow = -1;
        pressedFrame = -1;
        dragOffset = -1;
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        sync();
        int previous = first;
        scrollTo(first - steps);
        return first != previous;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        sync();
        if (timeline.entries.isEmpty()) return false;
        switch (key) {
            case UP -> focusedRow = Math.max(0, focusedRow - 1);
            case DOWN -> focusedRow = Math.min(timeline.entries.size(), focusedRow + 1);
            case HOME -> focusedRow = 0;
            case END -> focusedRow = timeline.entries.size();
            case RIGHT -> lookAt(focusedRow);
            case ENTER, SPACE -> builds.navigate(focusedRow);
            default -> {
                return false;
            }
        }
        reveal(focusedRow);
        return true;
    }

    @Override
    public String tooltip(int x, int y) {
        int row = rowAt(x, y);
        if (row < 0 || timeline.entries.isEmpty()) return "";
        if (row == 0) return "Earliest retained state";
        BuildTimeline.Entry entry = timeline.entries.get(row - 1);
        if (entry.bounds != null && frameButton(rowArea(row)).contains(x, y)) {
            return "Look at edit\tRight arrow\n" + entry.label + "  ·  " + entry.bounds.dimensions();
        }
        String count = entry.blocks + (entry.blocks == 1 ? " block" : " blocks");
        if (entry.entities > 0) {
            count = (entry.blocks == 0 ? "" : count + ", ") + entry.entities
                + (entry.entities == 1 ? " entity" : " entities");
        }
        return entry.label + "\n"
            + count
            + (entry.bounds == null ? "" : "  ·  " + entry.bounds.dimensions())
            + (entry.sessionOnly() ? "\nOutside the current save window" : "");
    }
}
