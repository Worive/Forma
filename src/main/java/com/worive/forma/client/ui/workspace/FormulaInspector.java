package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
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
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Expression.Coordinates;

/** Generate / Deform: an expression evaluated over each selected block, or Distort's seeded noise. */
final class FormulaInspector extends Widget {

    private final EditorState state;
    private final BuildActions builds;
    private final NumberFormat numbers;
    private final Input input;
    private final Button[] modes = new Button[Formula.Mode.values().length];
    private final Button[] coordinates = new Button[Coordinates.values().length];
    private final TextField expression;
    private final FormulaOperations operations;
    private final Button locateError;
    private final Button detail;
    private final Button hollow;
    private final Button nodes;
    private final Button[] targets = new Button[2];
    private final FormulaControls controls = new FormulaControls();
    private final NumberSlider[] parameters = new NumberSlider[FormulaControls.LIMIT];
    private boolean adjustingParameter;
    private final NumberSlider distortScale;
    private final NumberSlider distortStrength;
    private final TextField distortSeed;
    private final Button newSeed;
    private int displayedSeed;
    private final Button[] deformations = new Button[DeformExample.values().length];
    private final Button apply;

    FormulaInspector(EditorState state, BuildActions builds, NumberFormat numbers, Input input,
        TextEdit.Clipboard clipboard, Button apply, Supplier<String> placementStatus) {
        this.state = state;
        this.builds = builds;
        this.numbers = numbers;
        this.input = input;
        TextEdit edit = new TextEdit(state.expression(), Expression.MAX_LENGTH, value -> true, clipboard);
        expression = add(
            new TextField(edit, "", null, this::typed, this::finishTyping, value -> builds.formulaError() == null));
        expression.enter = () -> input.focus(null);
        detail = add(new Button("", null, () -> state.formulaControlsOnly = !state.formulaControlsOnly));
        detail.label = () -> compact() ? "Edit formula" : "Controls only";
        detail.help = "Switch between the named sliders and the full expression without changing the design";
        detail.face = Face.SMALL;
        detail.centerLabel = true;
        locateError = add(new Button("Go to error", null, () -> {
            Expression.SyntaxError error = builds.formulaError();
            if (error == null) return;
            input.focus(expression);
            edit.select(error.column - 1, false);
        }));
        locateError.centerLabel = true;
        locateError.help = "Move the caret to the invalid part of the expression";
        for (Formula.Mode mode : Formula.Mode.values()) {
            Button button = add(new Button(mode.label, null, () -> {
                if (state.formulaMode != mode) state.formulaControlsOnly = false;
                state.formulaMode = mode;
                expression.set(state.expression());
            }));
            button.active = () -> state.formulaMode == mode;
            button.selectedColor = ToolStyle.color(Tool.DEFORM);
            button.centerLabel = true;
            button.help = switch (mode) {
                case GENERATE -> "Place the output where the expression is above zero";
                case DEFORM -> "Assign x, y, and z to the position each block copies from";
                case DISTORT -> "Copy each block from a position moved by seeded noise";
            };
            modes[mode.ordinal()] = button;
        }
        for (Coordinates mode : Coordinates.values()) {
            Button button = add(new Button(mode.label, null, () -> state.coordinates = mode));
            button.active = () -> state.coordinates == mode;
            button.selectedColor = ToolStyle.color(Tool.DEFORM);
            button.centerLabel = true;
            button.help = mode == Coordinates.NORMALIZED ? "x, y, z run from −1 to 1 across the selection or brush"
                : mode == Coordinates.WORLD ? "x, y, z are world block coordinates"
                    : "x, y, z are blocks from the selection or brush center";
            coordinates[mode.ordinal()] = button;
        }
        hollow = add(new Button("Hollow", null, () -> state.generateHollow = !state.generateHollow));
        hollow.checkbox = true;
        hollow.active = () -> state.generateHollow;
        hollow.help = "Keep only blocks beside a position outside the shape";
        for (int i = 0; i < targets.length; i++) {
            boolean brush = i == 1;
            Button button = add(new Button(brush ? "Brush" : "Selection", null, () -> state.formulaBrush = brush));
            button.active = () -> state.formulaBrush == brush;
            button.selectedColor = ToolStyle.color(Tool.DEFORM);
            button.centerLabel = true;
            button.help = brush ? "Drag over blocks · A selection limits the stroke"
                : "Evaluate over the whole selection";
            targets[i] = button;
        }
        for (int i = 0; i < parameters.length; i++) {
            int index = i;
            parameters[i] = add(
                new NumberSlider(
                    0,
                    256,
                    () -> controls.get(index)
                        .value(),
                    value -> adjust(index, value),
                    false));
        }
        operations = add(new FormulaOperations(state, expression, input, clipboard, stack -> {
            input.focus(expression);
            edit.select(stack.baseStart(), false);
            edit.select(
                stack.baseStart() + stack.base()
                    .length(),
                true);
        }));
        nodes = add(new Button("Nodes", null, operations::toggleNodes));
        nodes.checkbox = true;
        nodes.active = operations::showingNodes;
        nodes.help = "Name operation results and reuse them as tests in later operations";
        distortScale = add(new NumberSlider(Distort.MAX_SCALE, () -> state.distortScale, v -> state.distortScale = v));
        distortScale.help = "Distance between noise samples in blocks";
        distortStrength = add(
            new NumberSlider(Distort.MAX_STRENGTH, () -> state.distortStrength, v -> state.distortStrength = v));
        distortStrength.help = "Maximum sample offset in blocks on each axis";
        state.invalidDistortSeed = false;
        displayedSeed = state.distortSeed;
        distortSeed = add(
            NumberText.showResult(new NumberField(NumberText.edit(state.distortSeed, clipboard), "", text -> {
                state.invalidDistortSeed = !NumberText.inRange(text, 0, Distort.MAX_SEED);
                if (!state.invalidDistortSeed) displayedSeed = state.distortSeed = NumberText.value(text);
            }, () -> {}, text -> NumberText.inRange(text, 0, Distort.MAX_SEED))));
        distortSeed.enter = () -> { if (!state.invalidDistortSeed) input.focus(null); };
        distortSeed.step = delta -> setSeed(Math.max(0, Math.min(Distort.MAX_SEED, state.distortSeed + delta)));
        distortSeed.help = "The same seed always distorts the same way · 0–" + Distort.MAX_SEED;
        newSeed = add(
            new Button(
                "New seed",
                null,
                () -> setSeed((int) ((state.distortSeed * 7919L + 104_729) % (Distort.MAX_SEED + 1)))));
        newSeed.centerLabel = true;
        for (DeformExample example : DeformExample.values()) {
            Button button = add(new Button(example.label, null, () -> {
                state.coordinates = Coordinates.NORMALIZED;
                state.deformExpression = example.source;
                expression.set(example.source);
            }));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.help = example.help + "\nLoad a normalized formula · Set the slider to 0 for no change";
            deformations[example.ordinal()] = button;
        }
        this.apply = apply;
        apply.icon = Icon.GENERATE;
        apply.primary = true;
        apply.centerLabel = true;
        apply.label = () -> state.formulaMode.label + " selection";
        apply.disabledHelp = () -> {
            String status = builds.status(false);
            if (!status.isEmpty()) return status;
            String problem = builds.formulaProblem();
            return problem.isEmpty() ? placementStatus.get() : problem;
        };
        apply.enabled = () -> builds.canFormula() && placementStatus.get()
            .isEmpty();
    }

    private void adjust(int index, int value) {
        if (index >= controlCount()) return;
        String source = controls.change(index, value);
        if (state.generating()) {
            // A press on the knob can start capture before the first change arrives.
            operations.change(source, adjustingParameter && input.hasCapture());
            adjustingParameter = true;
        } else {
            state.deformExpression = source;
            expression.set(source);
        }
    }

    private void typed(String value) {
        if (state.generating()) operations.typed(value);
        else state.deformExpression = value;
    }

    private void finishTyping() {
        operations.finishTyping();
    }

    private void setSeed(int seed) {
        displayedSeed = state.distortSeed = seed;
        state.invalidDistortSeed = false;
        distortSeed.set(Integer.toString(seed));
    }

    private String hint() {
        return switch (state.coordinates) {
            case NORMALIZED -> state.formulaBrush ? "−1 to 1 across each brush dab" : "−1 to 1 across the selection";
            case WORLD -> "x, y, z are world block coordinates";
            case CENTER -> state.formulaBrush ? "Blocks from the nearest brush center"
                : "Blocks from the selection center";
        };
    }

    private int controlCount() {
        return state.distorting() ? 0 : controls.update(state.expression());
    }

    private boolean compact() {
        return state.formulaControlsOnly && controlCount() > 0 && builds.formulaError() == null;
    }

    int contentHeight() {
        if (compact()) return 90 + 30 * controlCount();
        return 184 + 30 * controlCount() + (state.generating() ? operations.height() + 4 : 0);
    }

    boolean editingText() {
        for (NumberSlider slider : parameters) if (slider.visible && slider.editing()) return true;
        return input.focused(expression) || operations.editing(input)
            || input.focused(distortSeed)
            || distortScale.editing()
            || distortStrength.editing();
    }

    boolean canNavigate(boolean back) {
        return operations.canNavigate(back);
    }

    void navigate(boolean back) {
        adjustingParameter = false;
        operations.navigate(back);
    }

    boolean apply() {
        return apply.press();
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect action) {
        visible = shown;
        if (!input.hasCapture()) adjustingParameter = false;
        bounds = new Rect(x, y, width, contentHeight());
        row(modes, y);
        row(targets, y + 30);
        boolean distorting = state.distorting();
        boolean simple = compact();
        detail.visible = controlCount() > 0 && builds.formulaError() == null;
        detail.bounds = simple ? new Rect(x, y + 60 + 30 * controlCount(), width, 25)
            : new Rect(x + width - 104, y + 135, 104, 22);
        row(coordinates, y + 60);
        for (Button button : coordinates) button.visible = !distorting && !simple;
        expression.bounds = new Rect(x, y + 108, width, 26);
        expression.visible = !distorting && !simple;
        locateError.bounds = new Rect(x, y + 136, width, 21);
        locateError.visible = active && builds.formulaError() != null;
        if (active && !distorting) {
            if (!expression.value()
                .equals(state.expression())) expression.set(state.expression());
            expression.help = (state.generating()
                ? "x^2 + y^2 + z^2 < 1 · Assign type and data to override the output"
                    + "\n+ − * / % ^ < <= > >= == != && || ! · sin, sqrt, abs, min, max"
                : "y += 1 samples one block above in World or Center mode" + "\n+ − * / % ^ · sin, sqrt, abs, min, max")
                + "\nStart with up to 3 values like width=4; for adjustable controls (0–256).";
        }
        hollow.bounds = new Rect(x, y + 159, width / 2, 25);
        nodes.bounds = new Rect(x + width / 2, y + 159, width - width / 2, 25);
        nodes.visible = state.generating() && !simple;
        hollow.visible = state.generating() && !simple;
        distortScale.bounds = slider(y + 60);
        distortStrength.bounds = slider(y + 90);
        distortSeed.bounds = new Rect(x + 62, y + 122, width - 62 - 94, 26);
        newSeed.bounds = new Rect(x + width - 90, y + 122, 87, 25);
        distortScale.visible = distortStrength.visible = distortSeed.visible = newSeed.visible = distorting;
        if (distorting && displayedSeed != state.distortSeed) setSeed(state.distortSeed);
        row(deformations, y + 159);
        for (Button button : deformations) button.visible = state.formulaMode == Formula.Mode.DEFORM && !simple;
        int count = controlCount();
        for (int i = 0; i < parameters.length; i++) {
            NumberSlider slider = parameters[i];
            slider.visible = i < count;
            if (slider.visible) {
                slider.bounds = new Rect(x + 84, y + (simple ? 60 : 188) + 30 * i, width - 84, 25);
                slider.help = controls.get(i)
                    .name() + " · Drag or enter an exact value";
            }
        }
        operations.visible = state.generating() && !simple;
        if (operations.visible) operations.layout(x, y + 188 + 30 * count, width);
        apply.bounds = action;
        apply.visible = active && !state.formulaBrush;
    }

    private Rect slider(int y) {
        return new Rect(bounds.x + 62, y, bounds.width - 62, 25);
    }

    private void row(Button[] buttons, int y) {
        for (int i = 0; i < buttons.length; i++) {
            int left = bounds.width * i / buttons.length;
            int right = bounds.width * (i + 1) / buttons.length;
            buttons[i].bounds = new Rect(bounds.x + left, y, right - left - 3, 25);
        }
    }

    String status() {
        String problem = builds.formulaProblem();
        if (!problem.isEmpty()) return problem;
        String preview = state.targetPreviewStatus;
        if (state.formulaBrush && state.stroke != EditorState.Stroke.IDLE) {
            String verb = state.formulaMode.label.toLowerCase(Locale.ROOT);
            return BrushProfile.strokeStatus(state.stroke, verb, preview);
        }
        if (!preview.isEmpty()) return preview;
        if (state.formulaBrush) return BrushProfile.idleStatus(state);
        return numbers.format(state.selection.count()) + " selected";
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x;
        int y = bounds.y;
        if (state.distorting()) {
            drawSetting(paint, "Scale", distortScale);
            drawSetting(paint, "Strength", distortStrength);
            drawSetting(paint, "Seed", distortSeed);
        } else {
            if (expression.visible) paint.label(
                state.generating() ? "Place where expression > 0" : "Source coordinates",
                new Rect(x, y + 88, bounds.width, 18),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            for (int i = 0; i < parameters.length; i++) {
                if (parameters[i].visible) paint.label(
                    controls.get(i)
                        .name(),
                    new Rect(x, parameters[i].bounds.y, 82, 25),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
            }
            if (expression.visible && !locateError.visible) paint.label(
                hint(),
                new Rect(x, y + 136, bounds.width - (detail.visible ? 108 : 0), 20),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
        if (state.distorting()) {
            paint.label(
                "Larger scale gives smoother offsets",
                new Rect(x, y + 159, bounds.width, 25),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
    }

    private void drawSetting(Paint paint, String label, Widget control) {
        paint.label(label, new Rect(bounds.x, control.bounds.y, 60, 25), Theme.MUTED, Face.SMALL, Align.LEFT);
    }
}
