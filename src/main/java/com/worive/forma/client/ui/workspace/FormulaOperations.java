package com.worive.forma.client.ui.workspace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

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
import com.worive.forma.client.ui.workspace.FormulaStack.Operation;
import com.worive.forma.client.ui.workspace.FormulaStack.Step;
import com.worive.forma.common.core.Expression;

/** Generate-only edits. The expression remains the single source for preview, placement and presets. */
final class FormulaOperations extends Widget {

    private static final String[] EXAMPLES = { "y>=0", "x^2+z^2<0.16", "abs(y)<0.2", "sin(x*12)>0", "x>z" };
    private final EditorState state;
    private final TextField expression;
    private final Input input;
    private final FormulaGraph graph;
    private final Deque<String> undo = new ArrayDeque<>();
    private final Deque<String> redo = new ArrayDeque<>();
    private final Button back;
    private final Button forward;
    private final Button example;
    private final TextField test;
    private final TextField name;
    private final Button reuse;
    private final Button[] actions = new Button[Operation.values().length];
    private final List<Row> rows = new ArrayList<>();
    private int selected = -1;
    private int exampleIndex;
    private String source;
    private FormulaStack stack;
    private boolean typing;

    FormulaOperations(EditorState state, TextField expression, Input input, TextEdit.Clipboard clipboard,
        Consumer<FormulaStack> editBase) {
        this.input = input;
        this.state = state;
        this.expression = expression;
        back = icon(Icon.UNDO, "Undo formula edit", () -> navigate(true));
        forward = icon(Icon.REDO, "Redo formula edit", () -> navigate(false));
        back.enabled = () -> canNavigate(true);
        forward.enabled = () -> canNavigate(false);
        example = add(new Button("Example", null, () -> {
            if (selected < 0) exampleIndex = (exampleIndex + 1) % EXAMPLES.length;
            selected = -1;
            testExample();
        }));
        example.label = () -> selected < 0 ? "Example" : "Cancel";
        example.centerLabel = true;
        example.face = Face.SMALL;
        test = add(
            new TextField(
                new TextEdit(EXAMPLES[0], Expression.MAX_LENGTH, s -> true, clipboard),
                "New test",
                null,
                value -> validate(),
                () -> {},
                value -> validTest()));
        test.enter = () -> input.focus(null);
        test.help = "Test positions using x, y, z or your parameters · Choose Union, Cut or Keep to apply";
        name = add(
            new TextField(
                new TextEdit("", Expression.MAX_LENGTH, s -> true, clipboard),
                "Name result",
                null,
                value -> validate(),
                () -> {},
                value -> value.isEmpty() || validTest()));
        name.help = "Optional result name · Apply Union, Cut or Keep to save it for later tests";
        name.enter = () -> input.focus(null);
        reuse = add(new Button("", null, () -> {
            test.set(nextInput());
            validate();
        }));
        reuse.face = Face.SMALL;
        reuse.label = () -> nextInput().isEmpty() ? "Use result" : "Use · " + nextInput();
        reuse.enabled = () -> !nextInput().isEmpty();
        reuse.help = "Replace the test with an earlier result · Click again to cycle";
        reuse.disabledHelp = () -> "Name an earlier operation to use its result here";
        graph = add(new FormulaGraph(state, () -> editBase.accept(stack)));
        for (Operation op : Operation.values()) {
            Button button = add(new Button(op.label, null, () -> {
                graph.reveal(
                    selected < 0 ? stack.steps()
                        .size() : selected);
                change(stack.edit(selected, candidate(op)), false);
            }));
            button.centerLabel = true;
            button.help = op.help;
            button.active = () -> selected >= 0 && stack.steps()
                .get(selected)
                .operation() == op;
            actions[op.ordinal()] = button;
        }
        sync();
    }

    boolean showingNodes() {
        return graph.visible;
    }

    void toggleNodes() {
        graph.visible = !graph.visible;
        graph.reveal(Math.max(0, selected));
        resetName();
        validate();
    }

    private Button icon(Icon icon, String help, Runnable action) {
        Button button = add(new Button("", icon, action));
        button.help = help;
        return button;
    }

    private void resetName() {
        name.set(
            selected < 0 ? ""
                : stack.steps()
                    .get(selected)
                    .name());
    }

    private String nextInput() {
        String first = "";
        boolean found = false;
        int limit = selected < 0 ? stack.steps()
            .size() : selected;
        for (int i = 0; i < limit; i++) {
            String result = stack.steps()
                .get(i)
                .name();
            if (result.isEmpty()) continue;
            if (found) return result;
            if (first.isEmpty()) first = result;
            found = result.equals(test.value());
        }
        return first;
    }

    private void testExample() {
        resetName();
        test.set(EXAMPLES[exampleIndex]);
        validate();
    }

    private Step candidate(Operation op) {
        return new Step(
            op,
            test.value(),
            selected < 0 || stack.steps()
                .get(selected)
                .enabled(),
            name.value());
    }

    private boolean validTest() {
        for (Button action : actions) if (action.enabled.getAsBoolean()) return true;
        return false;
    }

    private void validate() {
        for (Operation op : Operation.values()) {
            String problem = stack.problem(selected, candidate(op));
            Button button = actions[op.ordinal()];
            button.enabled = problem::isEmpty;
            button.disabledHelp = () -> problem;
        }
    }

    private void sync() {
        if (state.generateExpression.equals(source)) return;
        // A preset loaded outside the inspector starts its own history.
        undo.clear();
        redo.clear();
        typing = false;
        graph.reveal(0);
        read(state.generateExpression);
    }

    private void read(String value) {
        source = value;
        stack = FormulaStack.read(value);
        graph.read(stack);
        selected = -1;
        resetName();
        validate();
        for (Row row : rows) row.refresh();
    }

    void typed(String value) {
        change(value, typing);
        typing = true;
    }

    void finishTyping() {
        typing = false;
    }

    void change(String value, boolean continuing) {
        sync();
        if (source.equals(value)) return;
        if (!continuing || undo.isEmpty()) {
            if (undo.size() == 64) undo.removeLast();
            undo.push(source);
        }
        redo.clear();
        write(value);
    }

    boolean canNavigate(boolean backward) {
        // Controls only hides this widget, so layout may not have synchronized a loaded preset.
        sync();
        return !(backward ? undo : redo).isEmpty();
    }

    void navigate(boolean backward) {
        if (!canNavigate(backward)) return;
        finishTyping();
        Deque<String> from = backward ? undo : redo;
        Deque<String> to = backward ? redo : undo;
        to.push(source);
        write(from.pop());
    }

    private void write(String value) {
        state.generateExpression = value;
        if (!expression.value()
            .equals(value)) expression.set(value);
        read(value);
    }

    boolean editing(Input input) {
        return visible && (input.focused(test) || input.focused(name));
    }

    int height() {
        sync();
        int count = stack.steps()
            .size();
        return 90 + (graph.visible ? 30 + graph.height() : 30 * count);
    }

    void layout(int x, int y, int width) {
        bounds = new Rect(x, y, width, height());
        back.bounds = new Rect(x + width - 58, y, 27, 25);
        forward.bounds = new Rect(x + width - 28, y, 27, 25);
        example.bounds = new Rect(x, y + 30, 66, 25);
        example.help = selected < 0 ? "Cycle through example tests for normalized coordinates"
            : "Return to adding a new operation";
        test.bounds = new Rect(x + 70, y + 30, width - 70, 25);
        name.visible = reuse.visible = graph.visible;
        if (graph.visible) {
            reuse.bounds = new Rect(x, y + 60, width / 2 - 2, 25);
            name.bounds = new Rect(x + width / 2 + 2, y + 60, width - width / 2 - 2, 25);
            y += 30;
        }
        for (int i = 0; i < actions.length; i++) {
            int left = (width + 3) * i / actions.length;
            int right = (width + 3) * (i + 1) / actions.length;
            actions[i].bounds = new Rect(x + left, y + 60, right - left - 3, 25);
        }
        if (graph.visible) graph.layout(x, y + 90, width);
        while (rows.size() < stack.steps()
            .size()) rows.add(new Row(rows.size()));
        for (int i = 0; i < rows.size(); i++) rows.get(i)
            .layout(x, y + 90, width);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        String title = selected < 0 ? "Add operation" : "Edit operation " + (selected + 1);
        paint.label(title, new Rect(bounds.x, bounds.y, bounds.width - 60, 25), Theme.MUTED, Face.SMALL, Align.LEFT);
    }

    private final class Row {

        final int index;
        final Button toggle;
        final Button edit;
        final Button operand;
        final Button up;
        final Button down;
        final Button remove;

        Row(int index) {
            this.index = index;
            toggle = icon(
                Icon.PREVIEW,
                "Pause or resume this operation",
                () -> change(stack.edit(index, step().toggle()), false));
            toggle.active = () -> step().enabled();
            toggle.label = () -> graph.visible ? (step().enabled() ? "On" : "Off") + resultLabel() : "";
            toggle.face = Face.SMALL;

            Runnable select = () -> {
                selected = index;
                resetName();
                test.set(step().test());
                validate();
                if (graph.visible) {
                    input.focus(test);
                    test.selectAll();
                }
            };
            operand = add(new Button("", null, select));
            operand.face = Face.SMALL;
            operand.label = () -> graph.inputLabel(index);
            operand.help = "Edit this test";
            operand.active = () -> selected == index;
            edit = add(new Button("", null, select));
            edit.label = () -> graph.visible ? (index + 1) + "  " + step().operation().label
                : (index + 1) + "  "
                    + (step().enabled() ? "" : "Off · ")
                    + step().operation().label
                    + " · "
                    + step().test()
                    + resultLabel();
            edit.help = "Edit this test or change its operation · Applied from top to bottom";
            edit.face = Face.SMALL;
            edit.active = () -> selected == index;
            up = icon(Icon.UP, "Move operation up", () -> moveStep(-1));
            down = icon(Icon.DOWN, "Move operation down", () -> moveStep(1));
            remove = icon(Icon.CLOSE, "Remove operation", () -> change(stack.edit(index, null), false));
            refresh();
        }

        String resultLabel() {
            return step().name()
                .isEmpty() ? "" : " · " + step().name();
        }

        void guard(Button button, String source) {
            String problem = stack.problem(source);
            button.enabled = problem::isEmpty;
            button.disabledHelp = () -> problem;
        }

        void moveStep(int delta) {
            graph.reveal(index + delta);
            change(stack.move(index, delta), false);
        }

        void refresh() {
            if (index >= stack.steps()
                .size()) {
                show(false);
                return;
            }
            guard(toggle, stack.edit(index, step().toggle()));
            guard(remove, stack.edit(index, null));
            up.enabled = down.enabled = () -> false;
            up.disabledHelp = down.disabledHelp = () -> "";
            if (index > 0) guard(up, stack.move(index, -1));
            if (index + 1 < stack.steps()
                .size()) guard(down, stack.move(index, 1));
            toggle.help = step().enabled() ? "Pause this operation" : "Resume this operation";
        }

        Step step() {
            return stack.steps()
                .get(index);
        }

        void show(boolean visible) {
            toggle.visible = edit.visible = up.visible = down.visible = remove.visible = visible;
            operand.visible = visible && graph.visible;
        }

        void layout(int x, int y, int width) {
            show(
                index < stack.steps()
                    .size() && (!graph.visible || graph.containsStep(index)));
            if (!edit.visible) return;
            if (graph.visible) {
                graph.layoutStep(index, edit, operand, toggle, up, down, remove);
                return;
            }
            y += 30 * index;
            toggle.bounds = new Rect(x, y, 25, 25);
            edit.bounds = new Rect(x + 28, y, width - 112, 25);
            up.bounds = new Rect(x + width - 81, y, 25, 25);
            down.bounds = new Rect(x + width - 53, y, 25, 25);
            remove.bounds = new Rect(x + width - 25, y, 25, 25);
        }
    }
}
