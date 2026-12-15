package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.ScrollBar;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** Pane that lists every action with its key chords, and rebinds one by capturing the next key press. */
final class KeybindingsMenu extends Widget {

    private static final int ROW = 24;
    private static final int KEY = 112;
    private static final int CAPTURE = 200;
    private static final int RESET = 22;

    private final Input input;
    private final TextField search;
    private final BooleanSupplier open;
    private final Button resetAll;
    private final Button replace;
    private final Button cancel;
    private final List<Button> pills = new ArrayList<>();
    private final Widget list;
    private final ScrollBar bar;
    private Keybindings model;
    private String filter = "";
    private String group = "";
    private int first, cursor, column;
    private int captureRow = -1;
    private int captureSlot;
    private int pendingCode;
    private int pendingModifiers;
    private String pendingConflict;

    KeybindingsMenu(Input input, TextEdit.Clipboard clipboard, BooleanSupplier open) {
        this.input = input;
        this.open = open;
        search = add(
            new TextField(
                new TextEdit("", 60, value -> true, clipboard),
                "Search actions or keys…",
                Icon.SEARCH,
                value -> {
                    filter = value.trim()
                        .toLowerCase(Locale.ROOT);
                    first = cursor = column = 0;
                },
                () -> {},
                value -> true));
        list = add(new Widget() {

            @Override
            protected boolean focusable() {
                return model != null && !rows().isEmpty();
            }

            @Override
            protected boolean key(com.worive.forma.client.ui.core.UiKey key, char character, boolean shift,
                boolean control) {
                List<Integer> filtered = rows();
                if (filtered.isEmpty()) return false;
                switch (key) {
                    case UP -> cursor--;
                    case DOWN -> cursor++;
                    case LEFT -> column = 0;
                    case RIGHT -> column = model.slots() - 1;
                    case HOME -> cursor = 0;
                    case END -> cursor = filtered.size() - 1;
                    case ENTER, SPACE -> {
                        int row = filtered.get(cursor);
                        if (model.editable(row) && !model.chord(row, column)
                            .isEmpty()) {
                            stopCapture();
                            captureRow = row;
                            captureSlot = column;
                        }
                    }
                    default -> {
                        return false;
                    }
                }
                cursor = Math.max(0, Math.min(filtered.size() - 1, cursor));
                if (model.chord(filtered.get(cursor), column)
                    .isEmpty()) column = 0;
                first = Math.max(
                    0,
                    Math.min(limit(), Math.min(cursor, Math.max(first, cursor - list.bounds.height / ROW + 1))));
                return true;
            }

            @Override
            protected void draw(Paint paint, Input input) {
                drawRows(paint, input);
            }

            @Override
            protected boolean down(Input input, int x, int y, int button) {
                if (button == 0) click(x, y);
                return false;
            }

            @Override
            protected boolean wheel(int x, int y, int steps) {
                first = Math.max(0, Math.min(limit(), first - steps * 3));
                return true;
            }
        });
        bar = add(
            new ScrollBar(
                () -> first * ROW,
                () -> limit() * ROW,
                px -> first = Math.max(0, Math.min(limit(), (px + ROW / 2) / ROW)),
                0,
                4,
                false));
        resetAll = add(new Button("Reset all", null, () -> {
            stopCapture();
            model.resetAll();
        }));
        resetAll.centerLabel = true;
        replace = add(new Button("Replace", null, () -> {
            model.assign(captureRow, captureSlot, pendingCode, pendingModifiers);
            stopCapture();
        }));
        replace.centerLabel = true;
        replace.primary = true;
        cancel = add(new Button("Cancel", null, this::stopCapture));
        cancel.centerLabel = true;
    }

    void model(Keybindings model) {
        this.model = model;
        for (int row = 0; row < model.size(); row++) {
            String name = model.group(row);
            if (pills.stream()
                .anyMatch(pill -> pill.help.equals(name))) continue;
            Button pill = add(new Button(name, null, () -> {
                group = name;
                first = cursor = column = 0;
                stopCapture();
            }));
            pill.help = name;
            pill.centerLabel = true;
            pill.tool = true;
            pill.face = Face.SMALL;
            pill.active = () -> filter.isEmpty() && group.equals(name);
            if (pills.isEmpty()) group = name;
            pills.add(pill);
        }
        layout(bounds);
    }

    boolean editingText() {
        return input.focused(search);
    }

    void focusSearch() {
        input.focus(search);
    }

    boolean capturing() {
        if (!open.getAsBoolean()) stopCapture();
        return captureRow >= 0 && pendingConflict == null;
    }

    /** Takes the chord the player pressed; a chord another action uses waits for Replace or Cancel. */
    void capture(int code, int modifiers) {
        String other = model.conflict(captureRow, code, modifiers);
        if (other == null) {
            model.assign(captureRow, captureSlot, code, modifiers);
            stopCapture();
            return;
        }
        pendingCode = code;
        pendingModifiers = modifiers;
        pendingConflict = other;
        cancel.visible = true;
        replace.visible = !model.reserved(code, modifiers);
    }

    void stopCapture() {
        captureRow = -1;
        pendingConflict = null;
        replace.visible = cancel.visible = false;
    }

    void layout(Rect area) {
        bounds = area;
        int pillsWidth = 0;
        for (Button pill : pills) pillsWidth += pill.help.length() * 7 + 22;
        search.bounds = new Rect(area.x, area.y, area.width - pillsWidth, 28);
        int pillX = area.right() - pillsWidth + 4;
        for (Button pill : pills) {
            int width = pill.help.length() * 7 + 18;
            pill.bounds = new Rect(pillX, area.y + 2, width, 24);
            pillX += width + 4;
        }
        list.bounds = new Rect(area.x, area.y + 52, area.width, Math.max(ROW, area.height - 52 - 62));
        bar.bounds = new Rect(list.bounds.right() - 6, list.bounds.y + 2, 4, list.bounds.height - 4);
        int strip = list.bounds.bottom() + 4;
        cancel.bounds = new Rect(area.right() - 72, strip, 72, 24);
        replace.bounds = new Rect(cancel.bounds.x - 6 - 80, strip, 80, 24);
        resetAll.bounds = new Rect(area.right() - 96, area.bottom() - 26, 96, 26);
        boolean conflict = pendingConflict != null;
        replace.visible = conflict && !model.reserved(pendingCode, pendingModifiers);
        cancel.visible = conflict;
        // Rows are 24px tall and the list shows whole rows only.
        list.bounds = new Rect(list.bounds.x, list.bounds.y, list.bounds.width, list.bounds.height / ROW * ROW);
        if (model == null) return;
        first = Math.min(first, limit());
        cursor = Math.max(0, Math.min(cursor, rows().size() - 1));
    }

    private List<Integer> rows() {
        List<Integer> rows = new ArrayList<>();
        for (int row = 0; row < model.size(); row++) {
            if (filter.isEmpty() ? model.group(row)
                .equals(group) : matches(row)) rows.add(row);
        }
        return rows;
    }

    private boolean matches(int row) {
        if (model.label(row)
            .toLowerCase(Locale.ROOT)
            .contains(filter)) return true;
        for (int slot = 0; slot < model.slots(); slot++) {
            if (model.chord(row, slot)
                .toLowerCase(Locale.ROOT)
                .contains(filter)) return true;
        }
        return false;
    }

    private int limit() {
        return model == null ? 0 : Math.max(0, rows().size() - list.bounds.height / ROW);
    }

    private int keyX(int slot) {
        int reset = list.bounds.right() - 14 - RESET;
        int alternate = model.slots() > 1 ? reset - 6 - KEY : reset;
        return slot == 0 ? alternate - 6 - KEY : alternate;
    }

    private Rect keycap(int rowY, int slot) {
        return new Rect(keyX(slot), rowY + 2, KEY, ROW - 4);
    }

    private void click(int x, int y) {
        if (model == null) return;
        List<Integer> rows = rows();
        int index = first + (y - list.bounds.y) / ROW;
        if (index >= rows.size()) return;
        int row = rows.get(index);
        int rowY = list.bounds.y + (index - first) * ROW;
        if (model.modified(row)
            && new Rect(list.bounds.right() - 14 - RESET, rowY + 1, RESET, ROW - 2).contains(x, y)) {
            stopCapture();
            model.reset(row);
            return;
        }
        for (int slot = 0; slot < model.slots(); slot++) {
            if (model.editable(row) && !model.chord(row, slot)
                .isEmpty() && keycap(rowY, slot).contains(x, y)) {
                stopCapture();
                captureRow = row;
                captureSlot = slot;
                return;
            }
        }
    }

    private void drawRows(Paint paint, Input input) {
        Rect area = list.bounds;
        Theme.surface(paint, area, Theme.WELL, Theme.LINE);
        if (model == null) return;
        List<Integer> rows = rows();
        if (rows.isEmpty()) paint.label("No matching actions", area, Theme.MUTED, Face.BODY, Align.CENTER);
        int end = Math.min(rows.size(), first + area.height / ROW);
        for (int index = first; index < end; index++) {
            int row = rows.get(index);
            int y = area.y + (index - first) * ROW;
            int labelEnd = keyX(0) - 8;
            paint.label(
                model.label(row),
                new Rect(area.x + 10, y, labelEnd - area.x - 10, ROW),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            for (int slot = 0; slot < model.slots(); slot++) {
                String chord = model.chord(row, slot);
                if (chord.isEmpty()) continue;
                boolean editable = model.editable(row);
                Rect cap = keycap(y, slot);
                if (!editable && slot == 0
                    && model.slots() > 1
                    && model.chord(row, 1)
                        .isEmpty())
                    cap = new Rect(cap.x, cap.y, keycap(y, 1).right() - cap.x, cap.height);
                boolean hovered = editable && input.hovered(list, cap);
                boolean unbound = chord.equals("Unbound");
                if (editable) Theme.surface(paint, cap, hovered ? Theme.HOVER : Theme.CONTROL, Theme.OUTLINE);
                if (input.focusVisible(list) && index == cursor && column == slot) Theme.focus(paint, cap);
                paint.label(
                    editable ? chord : "Fixed · " + chord,
                    new Rect(cap.x + 4, cap.y, cap.width - 8, cap.height),
                    !editable ? Theme.DISABLED : unbound ? Theme.MUTED : Theme.TEXT,
                    unbound ? Face.SMALL : Face.MONO,
                    editable ? Align.CENTER : Align.LEFT);
            }
            if (model.modified(row)) {
                Rect reset = new Rect(area.right() - 14 - RESET, y + 1, RESET, ROW - 2);
                if (input.hovered(list, reset)) Theme.surface(paint, reset, Theme.HOVER, Theme.HOVER);
                Icon.UNDO.draw(paint, reset.x + 3, reset.y + (reset.height - 16) / 2, Theme.MUTED);
            }
        }
        if (captureRow >= 0) {
            int index = rows.indexOf(captureRow);
            if (index >= first && index < end) {
                Rect cap = keycap(area.y + (index - first) * ROW, captureSlot);
                Rect wide = new Rect(cap.right() - CAPTURE, cap.y, CAPTURE, cap.height);
                Theme.surface(paint, wide, Theme.PANEL, Theme.PRIMARY);
                Theme.focus(paint, wide, Theme.CORNER, Theme.PRIMARY);
                paint.label(
                    "Press a key… Esc to cancel",
                    new Rect(wide.x + 4, wide.y, wide.width - 8, wide.height),
                    Theme.TEXT,
                    Face.SMALL,
                    Align.CENTER);
            }
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        bar.visible = limit() > 0;
        int strip = list.bounds.bottom() + 4;
        if (pendingConflict != null) {
            paint.label(
                model.describe(pendingCode, pendingModifiers) + " is already used by " + pendingConflict,
                new Rect(bounds.x, strip, replace.bounds.x - bounds.x - 6, 24),
                Theme.INVALID,
                Face.SMALL,
                Align.LEFT);
        }
        String saved = model == null ? "" : "Saved to " + model.file();
        paint.smallText(saved, bounds.x, bounds.bottom() - 20, Theme.MUTED);
        if (model != null) {
            paint.label(
                rows().size() + " actions shown",
                new Rect(bounds.x, bounds.bottom() - 20, resetAll.bounds.x - bounds.x - 12, 12),
                Theme.MUTED,
                Face.SMALL,
                Align.RIGHT);
            int head = list.bounds.y - 16;
            paint.smallText("Action", list.bounds.x + 10, head, Theme.MUTED);
            paint.smallText("Primary", keyX(0), head, Theme.MUTED);
            if (model.slots() > 1) paint.smallText("Alternate", keyX(1), head, Theme.MUTED);
        }
    }
}
