package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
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
import com.worive.forma.common.api.BuildRequest.Erase;

/** Live output browser. Never reuses the modal picker's current field or completion callback. */
final class MaterialShelf extends Widget {

    private enum Target {
        OUTPUT,
        EDGE,
        PIN
    }

    private final EditorState state;
    private final Input input;
    private final MaterialPalette palette;
    private final Button output, edge, pin, group;
    private final TextField search;
    private final PaletteGrid grid;
    private Rect detailRow = Rect.EMPTY;
    private Target target = Target.OUTPUT;

    MaterialShelf(EditorState state, Input input, TextEdit.Clipboard clipboard, MaterialPalette palette,
        List<Material> materials) {
        this.state = state;
        this.input = input;
        this.palette = palette;
        output = targetButton(Target.OUTPUT);
        output.label = this::outputLabel;
        output.enabled = this::supportsOutput;
        output.disabledHelp = () -> "This tool has no block output";
        edge = targetButton(Target.EDGE);
        edge.label = () -> "Edge";
        edge.help = "Edge & curbs · Override both sides of the deck";
        pin = targetButton(Target.PIN);
        pin.label = () -> "Pin " + (state.focusedPin + 1);
        pin.help = "Override the focused pin only";
        grid = new PaletteGrid(materials, this::current, this::choose);
        grid.colorTiles = true;
        search = add(
            new TextField(
                new TextEdit("", 100, value -> true, clipboard),
                "Search blocks",
                Icon.SEARCH,
                grid::filter,
                () -> {},
                value -> true));
        search.help = "Search name, mod or exact ID such as minecraft:wool:14";
        search.step = direction -> { if (grid.count() > 0) input.focus(grid); };
        search.enter = grid::activate;
        add(grid);
        group = add(grid.groupButton());
    }

    private Button targetButton(Target value) {
        Button button = add(new Button("", null, () -> target = value));
        button.active = () -> target == value;
        button.face = Face.SMALL;
        button.padding = 3;
        button.centerLabel = true;
        return button;
    }

    private boolean path() {
        return state.tool == Tool.SHAPE && state.pathMode && !state.copyPath();
    }

    private boolean supportsOutput() {
        return switch (state.tool) {
            case FILL -> !state.fillingNearest();
            case PAINT, FLOOD -> true;
            case DEFORM -> state.generating();
            case SHAPE -> !state.copyPath();
            case HOLLOW -> !state.hollowWithAir;
            case ERASE -> state.eraseMode == Erase.Mode.REPLACE_NEAR;
            default -> false;
        };
    }

    private String outputLabel() {
        if (!supportsOutput()) return "Browse only";
        if (state.pairOutputs()) return "Add paired output";
        if (state.usesFillMix()) return "Add to mix";
        if (path()) return state.deck == null ? "Path" : "Deck";
        return state.tool == Tool.FILL && state.replacing ? "Replace output" : state.tool.railLabel + " output";
    }

    private Material current() {
        return switch (target) {
            case OUTPUT -> supportsOutput() && !state.usesFillMix() ? state.material : null;
            case EDGE -> state.deckEdge;
            case PIN -> state.focusedPathPin() == null ? null
                : state.focusedPathPin()
                    .material();
        };
    }

    private void choose(Material material) {
        if (!visible || input.popupOpen() || !supportsOutput()) return;
        if (input.focused(grid) && !input.focusVisible(grid)) input.focus(null);
        switch (target) {
            case EDGE -> {
                if (!path() || state.deck == null) return;
                state.deckEdge = material;
            }
            case PIN -> {
                if (!path() || state.focusedPathPin() == null) return;
                state.setFocusedPinMaterial(material);
            }
            case OUTPUT -> {
                if (!state.usesFillMix()) {
                    palette.useOutput(material);
                    return;
                }
                if (!OutputPatternInspector.available(state, material, null)) return;
                state.fillMix.add(new EditorState.MixEntry(material));
                state.fillMixStarted = true;
            }
        }
        palette.used(material);
    }

    void layoutEmbedded(Rect area) {
        layout(area, true);
    }

    void layout(Rect area) {
        layout(area, false);
    }

    private void layout(Rect area, boolean embedded) {
        bounds = area;
        edge.visible = path() && state.deck != null;
        pin.visible = path() && state.focusedPathPin() != null;
        if (!path() || target == Target.EDGE && !edge.visible || target == Target.PIN && !pin.visible)
            target = Target.OUTPUT;
        output.visible = !embedded || !supportsOutput() || state.usesFillMix() || edge.visible || pin.visible;
        int columns = 1 + (edge.visible ? 1 : 0) + (pin.visible ? 1 : 0);
        int width = (area.width + 3) / columns;
        int targetHeight = embedded ? 21 : 23;
        output.bounds = new Rect(area.x, area.y, width - 3, targetHeight);
        edge.bounds = new Rect(area.x + width, area.y, width - 3, targetHeight);
        pin.bounds = new Rect(area.right() - width + 3, area.y, width - 3, targetHeight);
        int y = area.y + (output.visible ? targetHeight + (embedded ? 3 : 4) : 0);
        int searchHeight = embedded ? 23 : 25;
        search.bounds = new Rect(area.x, y, area.width - 58, searchHeight);
        group.bounds = new Rect(area.right() - 55, y, 55, searchHeight);
        detailRow = embedded || area.height >= 121 ? new Rect(area.x, search.bounds.bottom() + 2, area.width, 18)
            : Rect.EMPTY;
        int top = detailRow == Rect.EMPTY ? search.bounds.bottom() + 3 : detailRow.bottom() + (embedded ? 1 : 3);
        grid.layoutShelf(new Rect(area.x, top, area.width, area.bottom() - top), embedded);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (detailRow == Rect.EMPTY) return;
        Material shown = input.focused(grid) || input.focused(search) ? grid.candidate() : current();
        String detail = shown != null ? shown.registry + ":" + shown.metadata
            : target != Target.OUTPUT && current() == null ? "Inherits " + (state.deck == null ? "path" : "deck")
                : state.usesFillMix() ? state.fillMix.size() + " outputs" : "Choose a block";
        paint.label(detail, detailRow, Theme.MUTED, Face.MONO, Align.LEFT);
    }

    boolean scroll(int x, int y, int steps) {
        return visible && !input.popupOpen() && !input.hasCapture() && bounds.contains(x, y) && grid.wheel(x, y, steps);
    }

    boolean editingText() {
        return input.focused(search);
    }
}
