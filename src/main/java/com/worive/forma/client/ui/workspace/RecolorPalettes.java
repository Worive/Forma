package com.worive.forma.client.ui.workspace;

import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.GroupPattern;
import com.worive.forma.client.editor.RecolorLibrary;
import com.worive.forma.client.editor.RecolorLibrary.Palette;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

final class RecolorPalettes extends Widget {

    private final EditorState state;
    private final MaterialPalette materials;
    private final RecolorSession draft;
    private final RecolorLibrary library;
    private final Button[] choices = new Button[5];
    private final Button previous, next, save, duplicate, remove, reference;
    private final TextField name;
    private final Consumer<String> notice;
    private int page;
    private Palette armed;

    RecolorPalettes(EditorState state, Input input, MaterialPalette materials, TextEdit.Clipboard clipboard,
        Consumer<String> notice, Consumer<Tool> selectTool) {
        this.notice = notice;
        this.state = state;
        this.materials = materials;
        draft = state.recolor;
        library = draft.library;
        name = add(
            new TextField(
                new TextEdit("", 48, v -> true, clipboard),
                "New palette name",
                null,
                v -> armed = null,
                () -> {},
                v -> true));
        name.help = "Name a building palette";
        save = button("Save", () -> save(RecolorLibrary.capture(name.value(), draft)));
        name.enter = () -> {
            save.press();
            if (name.value()
                .isEmpty()) input.focus(null);
        };
        save.primary = true;
        save.enabled = () -> draft.active() != null && !name.value()
            .isBlank();
        save.disabledHelp = () -> draft.active() == null ? "Choose a selection first" : "Enter a new palette name";
        duplicate = button("Duplicate", () -> {
            String title = name.value()
                .trim();
            Palette source = draft.currentPalette();
            save(new Palette(title.isEmpty() ? source.name() + " copy" : title, source.slots()));
        });
        duplicate.help = "Copy the highlighted palette using the name above or a default copy name";
        remove = button("", () -> {
            Palette current = draft.currentPalette();
            if (armed != current) {
                armed = current;
                return;
            }
            draft.deletePalette(current);
            armed = null;
            notice.accept("Deleted " + current.name() + " · Materials kept in draft");
        });
        remove.label = () -> armed != null ? "Confirm delete" : "Delete";
        remove.help = "Delete the highlighted palette and keep its materials in the draft";
        remove.enabled = duplicate.enabled = this::selectionVisible;
        reference = button("Sample another selection", () -> {
            draft.begin(RecolorSession.Task.REFERENCE, state.selection);
            selectTool.accept(Tool.BOX);
            notice.accept("Select a reference build, then return to Recolor");
        });
        reference.enabled = () -> draft.active() != null;
        previous = button("", () -> changePage(-1));
        previous.icon = Icon.PREVIOUS;
        previous.help = "Previous page of saved palettes";
        previous.enabled = () -> page > 0;
        next = button("", () -> changePage(1));
        next.icon = Icon.DISCLOSE;
        next.help = "Next page of saved palettes";
        next.enabled = () -> (page + 1) * choices.length < count();
        for (int i = 0; i < choices.length; i++) {
            int index = i;
            Button b = choices[i] = add(new Button("", null, () -> load(entry(index))) {

                @Override
                protected void draw(Paint paint, Input input) {
                    Palette p = entry(index);
                    if (p == null) return;
                    boolean current = p == draft.currentPalette();
                    Theme.surface(
                        paint,
                        bounds,
                        current ? Theme.ACTIVE : input.hovered(this) ? Theme.HOVER : Theme.CONTROL,
                        current ? Theme.ACCENT : Theme.LINE);
                    if (input.focusVisible(this)) Theme.focus(paint, bounds);
                    int left = bounds.x + 8;
                    if (current) {
                        Icon.CHECK.draw(paint, left, bounds.y + 5, 15, Theme.ACCENT);
                        left += 20;
                    }
                    paint.label(
                        p.name(),
                        new Rect(left, bounds.y + 1, bounds.right() - left - 92, 23),
                        Theme.TEXT,
                        Paint.Face.BODY,
                        Paint.Align.LEFT);
                    paint.label(
                        groups(p),
                        new Rect(bounds.right() - 90, bounds.y + 1, 82, 23),
                        Theme.MUTED,
                        Paint.Face.SMALL,
                        Paint.Align.RIGHT);
                    preview(paint, p, new Rect(bounds.x + 8, bounds.y + 26, bounds.width - 16, 25));
                }
            });
            b.label = () -> entry(index) == null ? "" : entry(index).name() + " · " + groups(entry(index));
            b.enabled = () -> draft.active() != null;
        }
    }

    private static String groups(Palette p) {
        int count = p.slots()
            .size();
        return count + (count == 1 ? " group" : " groups");
    }

    // One segment per group, with room for individual layers even on a single-group palette.
    private void preview(Paint paint, Palette p, Rect area) {
        int count = p.slots()
            .size();
        int columns = Math.min(count, area.width / 28);
        for (int i = 0; i < columns; i++) {
            int left = area.x + area.width * i / columns;
            int width = area.x + area.width * (i + 1) / columns - left - 3;
            if (i == columns - 1 && count > columns) {
                paint.label(
                    "+" + (count - i),
                    new Rect(left, area.y, width, area.height),
                    Theme.TEXT,
                    Paint.Face.SMALL,
                    Paint.Align.CENTER);
                break;
            }
            var slot = p.slots()
                .get(i);
            GroupPattern pattern = slot.pattern();
            int layers = pattern == null ? slot.shades()
                .size()
                : pattern.stops()
                    .size();
            int shown = Math.min(layers, Math.max(1, width / 20));
            for (int j = 0; j < shown; j++) {
                int index = shown == 1 ? 0 : j * (layers - 1) / (shown - 1);
                if (pattern != null && pattern.direction()
                    .vertical()) index = layers - 1 - index;
                var block = pattern == null ? slot.shades()
                    .get(index)
                    .output()
                    : pattern.stops()
                        .get(index)
                        .block();
                int start = width * j / shown;
                RecolorBlocks.texture(
                    paint,
                    materials.resolve(block),
                    new Rect(left + start, area.y, width * (j + 1) / shown - start - 1, area.height));
            }
        }
    }

    private boolean selectionVisible() {
        int index = library.list()
            .indexOf(draft.currentPalette());
        return index >= 0 && index / choices.length == page;
    }

    private void changePage(int delta) {
        page += delta;
        armed = null;
    }

    void open() {
        armed = null;
        page = Math.max(
            0,
            library.list()
                .indexOf(draft.currentPalette()))
            / choices.length;
    }

    void restoreDraft() {
        state.original = state.fillDifferences = false;
        draft.restoreDraft();
        open();
    }

    void beginSave(Input input) {
        input.focus(name);
        name.selectAll();
    }

    int count() {
        return library.list()
            .size();
    }

    String title() {
        Palette current = draft.currentPalette();
        int index = library.list()
            .indexOf(current);
        if (index < 0) return "Draft · " + count() + " saved";
        return (index + 1) + "/" + count() + "  ·  " + current.name();
    }

    void cycle(int direction) {
        var all = library.list();
        if (all.isEmpty()) return;
        int index = all.indexOf(draft.currentPalette());
        if (index < 0 && direction < 0) index = 0;
        load(all.get(Math.floorMod(index + direction, all.size())));
    }

    private void load(Palette p) {
        if (p == null || draft.active() == null) return;
        armed = null;
        page = library.list()
            .indexOf(p) / choices.length;
        state.original = state.fillDifferences = false;
        int missing = draft.audition(p, materials::resolve);
        if (missing > 0) notice.accept(missing + " unavailable materials skipped");
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x, y = bounds.y + 61, w = bounds.width;
        paint.label("Save current look", new Rect(x, bounds.y, w, 23), Theme.TEXT, Paint.Face.BODY, Paint.Align.LEFT);
        if (count() == 0) {
            paint.label(
                "No saved palettes yet",
                new Rect(x, y + 9, w, 24),
                Theme.TEXT,
                Paint.Face.BODY,
                Paint.Align.CENTER);
            paint.label(
                "Name your draft above to save it.",
                new Rect(x, y + 35, w, 23),
                Theme.MUTED,
                Paint.Face.SMALL,
                Paint.Align.CENTER);
            return;
        }
        String label = previous.visible
            ? "Saved · " + (page * choices.length + 1)
                + "–"
                + Math.min(count(), (page + 1) * choices.length)
                + " of "
                + count()
            : "Saved palettes · Click to preview";
        paint.label(
            label,
            new Rect(x, y, previous.visible ? w - 64 : w, 26),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.centerLabel = true;
        b.face = Paint.Face.SMALL;
        b.padding = 5;
        return b;
    }

    private Palette entry(int i) {
        int index = page * choices.length + i;
        return index < library.list()
            .size() ? library.list()
                .get(index) : null;
    }

    private void save(Palette p) {
        if (!library.save(p)) {
            notice.accept("Choose a new name and include at least one group");
            return;
        }
        draft.saved(p);
        armed = null;
        page = (library.list()
            .size() - 1) / choices.length;
        name.set("");
        notice.accept("Saved " + p.name());
    }

    int height() {
        return count() == 0 ? 173 : 159 + Math.min(count(), choices.length) * 62;
    }

    void layout(int x, int y, int w) {
        bounds = new Rect(x, y, w, height());
        page = Math.min(page, Math.max(0, count() - 1) / choices.length);
        if (armed != draft.currentPalette()) armed = null;
        y += 27;
        name.bounds = new Rect(x, y, w - 70, 28);
        remove.danger = armed != null;
        save.bounds = new Rect(x + w - 66, y, 66, 28);
        previous.visible = next.visible = count() > choices.length;
        previous.bounds = new Rect(x + w - 60, y + 34, 28, 26);
        next.bounds = new Rect(x + w - 28, y + 34, 28, 26);
        y += count() == 0 ? 106 : 65;
        for (int i = 0; i < choices.length; i++) {
            Palette p = entry(i);
            choices[i].visible = p != null;
            if (p == null) continue;
            choices[i].help = "Preview " + p.name() + " · Restore draft returns to your edits";
            choices[i].bounds = new Rect(x, y, w, 57);
            y += 62;
        }
        duplicate.visible = remove.visible = count() > 0;
        int half = (w - 4) / 2;
        duplicate.bounds = new Rect(x, y, half, 26);
        remove.bounds = new Rect(x + half + 4, y, half, 26);
        reference.bounds = new Rect(x, y + (duplicate.visible ? 32 : 0), w, 26);
    }
}
