package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.NamedSelections;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

final class SelectionLibrary extends Widget {

    private final NamedSelections library;
    private final Input input;
    private final TextField name;
    private final Button[] buttons;
    private int index;
    private boolean deleting;

    SelectionLibrary(EditorState state, Input input, TextEdit.Clipboard clipboard) {
        library = state.namedSelections;
        this.input = input;
        name = add(
            new TextField(
                new TextEdit("", 40, s -> !s.contains("|"), clipboard),
                "Selection name",
                null,
                s -> deleting = false,
                () -> {},
                s -> true));
        Button save = add(new Button("Save new", null, () -> {
            library.save(name.value(), state.selection);
            choose(
                library.list()
                    .size() - 1);
        }));
        save.enabled = () -> library.available(name.value()) && state.selection.count() > 0;
        save.disabledHelp = () -> "Select blocks and enter a unique name";
        name.enter = save::press;
        name.step = step -> choose(index - step);
        Button prev = add(new Button("Previous", null, () -> choose(index - 1)));
        prev.enabled = () -> index > 0;
        Button next = add(new Button("Next", null, () -> choose(index + 1)));
        next.enabled = () -> index + 1 < library.list()
            .size();
        Button rename = add(new Button("Rename", null, () -> {
            library.rename(index, name.value());
            choose(index);
        }));
        rename.enabled = () -> !library.list()
            .isEmpty() && library.available(name.value());
        Button delete = add(new Button("Delete", null, () -> {
            if (!deleting) deleting = true;
            else {
                library.remove(index);
                choose(index);
            }
        }));
        delete.label = () -> deleting ? "Confirm delete" : "Delete";
        delete.danger = true;
        delete.enabled = () -> !library.list()
            .isEmpty();
        Button restore = add(new Button("Recall", null, () -> {
            state.replaceSelection(
                library.list()
                    .get(index)
                    .boxes());
            input.closePopup();
        }));
        restore.primary = true;
        restore.enabled = delete.enabled;
        buttons = new Button[] { save, prev, next, rename, delete, restore,
            add(new Button("Close", null, input::closePopup)) };
        for (Button button : buttons) button.centerLabel = true;
    }

    void open() {
        choose(index);
        input.openPopup(this);
        input.focus(name);
    }

    private void choose(int target) {
        deleting = false;
        index = Math.max(
            0,
            Math.min(
                library.list()
                    .size() - 1,
                target));
        name.set("");
    }

    void layout(int width, int height) {
        int x = (width - 520) / 2, y = (height - 210) / 2;
        bounds = new Rect(x, y, 520, 210);
        name.bounds = new Rect(x + 16, y + 48, 360, 28);
        buttons[0].bounds = new Rect(x + 384, y + 48, 120, 28);
        for (int i = 1; i < 7; i++)
            buttons[i].bounds = new Rect(x + 16 + (i - 1) % 3 * 164, y + 124 + (i - 1) / 3 * 36, 160, 30);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        paint.label(
            "Named selections",
            new Rect(bounds.x + 16, bounds.y + 8, 488, 30),
            Theme.TEXT,
            Paint.Face.DIALOG_TITLE,
            Paint.Align.LEFT);
        String label = library.list()
            .isEmpty() ? "Save the current region to recall its boundaries later"
                : (index + 1) + " / "
                    + library.list()
                        .size()
                    + "   "
                    + library.list()
                        .get(index)
                        .name()
                    + "   ·   "
                    + library.list()
                        .get(index)
                        .boxes()
                        .stream()
                        .mapToLong(com.worive.forma.common.core.Cuboid::volume)
                        .sum()
                    + " blocks";
        paint.label(
            label,
            new Rect(bounds.x + 16, bounds.y + 84, 488, 28),
            Theme.TEXT,
            Paint.Face.BODY,
            Paint.Align.LEFT);
    }
}
