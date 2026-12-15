package com.worive.forma.client.ui.workspace;

import java.io.IOException;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

/** Heightmaps become ordinary clipboard previews, so the builder can position and rotate before applying. */
final class HeightmapMenu extends Widget {

    private final EditorState state;
    private final BuildActions builds;
    private final Workspace.Host host;
    private final Input input;
    private final Toasts toasts;
    private final TextField name;
    private final NumberSlider height;
    private final Button folder;
    private final Button save;
    private final Button preview;
    private final Button close;
    private int layers = 16;

    HeightmapMenu(EditorState state, BuildActions builds, Workspace.Host host, Input input,
        TextEdit.Clipboard clipboard, Toasts toasts) {
        this.state = state;
        this.builds = builds;
        this.host = host;
        this.input = input;
        this.toasts = toasts;
        name = add(
            new TextField(
                new TextEdit("terrain", 64, value -> true, clipboard),
                "PNG name",
                null,
                value -> {},
                () -> {},
                Workspace.Schematic::validName));
        height = add(new NumberSlider(256, () -> layers, value -> layers = value));
        close = add(new Button("", Icon.CLOSE, input::closePopup));
        close.quiet = true;
        close.help = "Close heightmap";
        folder = button("Open folder", this::openFolder);
        save = button("Export active box", this::export);
        save.enabled = () -> state.selection.activeBox() != null && Workspace.Schematic.validName(name.value());
        save.disabledHelp = () -> state.selection.activeBox() == null ? "Select a box first" : "Enter a PNG name";
        save.help = "Save the top solid blocks as a new PNG, east right and south down";
        preview = button("Preview paste", this::load);
        preview.primary = true;
        preview.enabled = () -> builds.canWrite() && Workspace.Schematic.validName(name.value());
        preview.disabledHelp = () -> builds.canWrite() ? "Enter a PNG name" : builds.status(false);
        preview.help = "Replace the clipboard and position the terrain before placing it";
    }

    private Button button(String text, Runnable action) {
        Button button = add(new Button(text, null, action));
        button.centerLabel = true;
        return button;
    }

    void open() {
        Cuboid box = state.selection.activeBox();
        if (box != null) layers = Math.min(256, box.max.y - box.min.y + 1);
        input.openPopup(this);
        input.focus(name);
        name.selectAll();
    }

    boolean editingText() {
        return input.focused(name) || height.editing();
    }

    void layout(int width, int screenHeight) {
        int size = Math.min(390, width - 12);
        bounds = new Rect((width - size) / 2, (screenHeight - 202) / 2, size, 202);
        int x = bounds.x + 12, y = bounds.y, inner = size - 24;
        close.bounds = new Rect(x + inner - 24, y + 6, 24, 24);
        folder.bounds = new Rect(x + inner - 98, y + 36, 98, 26);
        name.bounds = new Rect(x, y + 36, inner - 143, 26);
        height.bounds = new Rect(x + 102, y + 72, inner - 102, 26);
        save.bounds = new Rect(x, y + 162, inner / 2 - 3, 28);
        preview.bounds = new Rect(x + inner / 2 + 3, y + 162, inner / 2 - 3, 28);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        int x = bounds.x + 12, y = bounds.y;
        paint.text("Heightmap", x, y + 12, Theme.TEXT, true);
        paint.text(".png", x + name.bounds.width + 3, y + 43, Theme.MUTED, false);
        paint.text("Paste height", x, y + 79, Theme.TEXT, false);
        String material = state.material == null ? "Stone" : state.material.name;
        paint.label(
            "Fill with " + material,
            new Rect(x, y + 104, bounds.width - 24, 22),
            Theme.TEXT,
            Face.BODY,
            Align.LEFT);
        paint.label(
            "Black = 1 block · White = " + layers + " · Transparent = skip",
            new Rect(x, y + 128, bounds.width - 24, 22),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }

    private void openFolder() {
        try {
            host.openHeightmapsFolder();
        } catch (IOException problem) {
            toasts.push(Toasts.Kind.ERROR, problem.getMessage(), null, null);
        }
    }

    private void export() {
        try {
            host.exportHeightmap(name.value(), state.selection.activeBox());
            toasts.push(Toasts.Kind.SUCCESS, "Saved heightmaps/" + name.value() + ".png", null, null);
        } catch (IOException problem) {
            toasts.push(Toasts.Kind.ERROR, problem.getMessage(), null, null);
        }
    }

    private void load() {
        try {
            BlockVariant material = state.material == null ? new BlockVariant("minecraft:stone", 0)
                : state.material.block();
            BlockClipboard clipboard = host.importHeightmap(name.value(), layers, material);
            input.closePopup();
            host.discardPaste();
            builds.loadClipboard(clipboard);
            host.pasteClipboard();
        } catch (IOException problem) {
            toasts.push(Toasts.Kind.ERROR, problem.getMessage(), null, null);
        }
    }
}
