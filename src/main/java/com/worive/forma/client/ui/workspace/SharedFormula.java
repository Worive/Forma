package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.FormulaPreset;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;

/** The recipient can tune named values without touching the current tool until Load preview. */
final class SharedFormula extends Widget {

    final Widget actions = new Widget();
    private final EditorState state;
    private final Input input;
    private final Toasts toasts;
    private final Button copy, paste, load, cancel;
    private final FormulaControls controls = new FormulaControls();
    private final NumberSlider[] sliders = new NumberSlider[FormulaControls.LIMIT];
    private EditorState draft;
    private String localCopy;
    private boolean local;
    private int count;

    SharedFormula(EditorState state, Input input, Toasts toasts) {
        this.state = state;
        this.input = input;
        this.toasts = toasts;
        copy = actions.add(new Button("Copy design", null, this::copy));
        paste = actions.add(new Button("Paste design…", null, this::paste));
        copy.enabled = () -> input.clipboard != null && ToolPreferences.canSavePreset(state);
        copy.disabledHelp = () -> input.clipboard == null ? "Clipboard unavailable"
            : "Fix the current formula before sharing";
        paste.enabled = () -> input.clipboard != null;
        paste.disabledHelp = () -> "Clipboard unavailable";
        copy.help = "Copy the current operation and settings as text. Your selection, mask and materials stay here.";
        paste.help = "Inspect a shared design before loading it. Saved slots stay unchanged.";
        for (int i = 0; i < sliders.length; i++) {
            int index = i;
            sliders[i] = add(
                new NumberSlider(
                    0,
                    256,
                    () -> controls.get(index)
                        .value(),
                    v -> adjust(index, v),
                    false));
            sliders[i].visible = false;
        }
        cancel = add(new Button("Cancel", null, input::closePopup));
        load = add(new Button("Load preview", null, () -> {
            FormulaPreset.load(draft, state);
            input.closePopup();
        }));
        load.help = "Replace current settings. Use the normal editor controls to place the result.";
        load.primary = true;
        copy.centerLabel = paste.centerLabel = cancel.centerLabel = load.centerLabel = true;
    }

    private void copy() {
        String code = FormulaPreset.share(state);
        localCopy = code;
        try {
            input.clipboard.write(code);
            // Vanilla may swallow clipboard failures.
            if (code.equals(input.clipboard.read())) localCopy = null;
        } catch (RuntimeException unavailable) {
            // A local copy can still be opened in this workspace.
        }
        input.closePopup();
        if (localCopy != null)
            toasts.push(Toasts.Kind.WARNING, "Clipboard unavailable · Design copied in Forma only", null, null);
        else toasts.push(Toasts.Kind.SUCCESS, "Design copied · Share the text with a builder", null, null);
    }

    private void error(String text) {
        input.closePopup();
        toasts.push(Toasts.Kind.ERROR, text, null, null);
    }

    private void paste() {
        String text;
        try {
            text = input.clipboard.read();
        } catch (RuntimeException unavailable) {
            text = null;
        }
        local = localCopy != null && (text == null || text.isEmpty());
        draft = FormulaPreset.preview(local ? localCopy : text);
        if (draft == null) {
            error("Clipboard needs a valid Forma design code");
            return;
        }
        count = controls.update(draft.distorting() ? "" : draft.expression());
        for (int i = 0; i < sliders.length; i++) {
            sliders[i].visible = i < count;
            if (i < count) sliders[i].help = controls.get(i)
                .name() + " · Drag or enter an exact value";
        }
        input.openPopup(this);
    }

    private void adjust(int index, int value) {
        String source = controls.change(index, value);
        if (draft.generating()) draft.generateExpression = source;
        else draft.deformExpression = source;
    }

    void layout(int width, int height) {
        Rect row = actions.bounds;
        int half = (row.width - 6) / 2;
        copy.bounds = new Rect(row.x, row.y, half, row.height);
        paste.bounds = new Rect(row.x + half + 6, row.y, half, row.height);
        if (!input.popupOpen(this)) return;
        int w = Math.min(388, width - 12), h = 150 + count * 32;
        bounds = new Rect((width - w) / 2, (height - h) / 2, w, h);
        for (int i = 0; i < count; i++)
            sliders[i].bounds = new Rect(bounds.x + 112, bounds.y + 72 + i * 32, w - 124, 26);
        load.bounds = new Rect(bounds.right() - 146, bounds.bottom() - 38, 134, 26);
        cancel.bounds = new Rect(load.bounds.x - 96, load.bounds.y, 90, 26);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        int x = bounds.x + 12, y = bounds.y + 12;
        String target = draft.formulaBrush ? draft.brushFootprint.label + " brush · " + draft.brushSize : "Selection";
        paint.text((local ? "Local copy · " : "") + draft.formulaMode.label + " · " + target, x, y, Theme.TEXT, true);
        String detail = draft.distorting()
            ? "Scale " + draft.distortScale + " · Strength " + draft.distortStrength + " · Seed " + draft.distortSeed
            : draft.coordinates.label + (draft.generating() && draft.generateHollow ? " · Hollow" : "")
                + " · "
                + draft.expression();
        paint
            .label(detail, new Rect(x, y + 21, bounds.width - 24, 27), Theme.MUTED, Paint.Face.SMALL, Paint.Align.LEFT);
        for (int i = 0; i < count; i++) paint.label(
            controls.get(i)
                .name(),
            new Rect(x, sliders[i].bounds.y, 98, 26),
            Theme.TEXT,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
        paint.label(
            "Replaces tool settings only. No blocks will change.",
            new Rect(x, load.bounds.y - 32, bounds.width - 24, 26),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
