package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;
import java.util.function.Predicate;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.workspace.FormulaStack.Operation;
import com.worive.forma.client.ui.workspace.FormulaStack.Step;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Expression;

public class FormulaOperationsTest {

    private final EditorState state = new EditorState();
    private final BuildActions builds = new BuildActions(state, null, () -> 256);
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final FormulaInspector inspector;
    private final FormulaOperations operations;

    public FormulaOperationsTest() {
        state.tool = Tool.DEFORM;
        state.generateExpression = "r=2; type=5; data=3; abs(x)<r || z>1; ";
        root.bounds = new Rect(0, 0, 240, 900);
        inspector = root.add(
            new FormulaInspector(
                state,
                builds,
                NumberFormat.getInstance(),
                input,
                null,
                new Button("", null, () -> {}),
                () -> ""));
        layout();
        operations = (FormulaOperations) child(inspector, w -> w instanceof FormulaOperations);
    }

    private void layout() {
        inspector.layout(0, 0, 214, true, true, Rect.EMPTY);
        input.reconcileLayout();
    }

    private Widget child(Widget parent, Predicate<Widget> filter) {
        return parent.childrenView()
            .stream()
            .filter(w -> w.visible && filter.test(w))
            .findFirst()
            .orElseThrow();
    }

    private void click(Widget widget) {
        Rect b = widget.bounds;
        assertTrue(input.down(b.x + 5, b.y + 5, 0));
        input.up(b.x + 5, b.y + 5, 0);
        layout();
    }

    private Button button(String text) {
        return (Button) child(
            operations,
            w -> w instanceof Button b && b.label.get()
                .startsWith(text));
    }

    private Button icon(Icon icon) {
        return (Button) child(operations, w -> w instanceof Button b && b.icon == icon);
    }

    private void type(Widget parent, String value) {
        click(child(parent, w -> w instanceof TextField));
        assertTrue(inspector.editingText());
        input.key(UiKey.A, 'a', false, true);
        for (char c : value.toCharArray()) input.key(UiKey.OTHER, c, false, false);
        layout();
    }

    private boolean inside() {
        double[] cell = { 0, 1, 0, 0, 0 };
        boolean result = Expression.compile(state.generateExpression)
            .evaluate(cell) > 0;
        assertEquals(5, cell[3], 0);
        assertEquals(3, cell[4], 0);
        return result;
    }

    @Test
    public void orderedOperationsPreserveAssignmentsAndCanBePausedEditedRemovedAndUndone() {
        String base = state.generateExpression;
        click(button("Cut"));
        assertFalse(inside());
        type(operations, "abs(y)<r && (z==0 || x>3)");
        click(button("Union"));
        assertTrue(inside());
        String original = state.generateExpression;
        click(icon(Icon.DOWN));
        assertFalse(inside());
        click(icon(Icon.PREVIEW));
        assertFalse(inside());
        click(icon(Icon.UNDO));
        click(icon(Icon.UNDO));
        assertEquals(original, state.generateExpression);
        click(button("2  Union"));
        click(button("Keep"));
        assertFalse(inside());
        click(icon(Icon.PREVIEW));
        assertTrue(inside());
        click(icon(Icon.CLOSE));
        click(icon(Icon.CLOSE));
        assertEquals(base, state.generateExpression);
        click(icon(Icon.UNDO));
        click(icon(Icon.REDO));
        assertEquals(base, state.generateExpression);
    }

    @Test
    public void sliderAndPresetRoundTripUseTheSameSourceForPreviewAndBuild() {
        state.generateExpression = "r=0; type=5; data=3; abs(x)<r || z>1; ";
        layout();
        click(button("Cut"));
        click(icon(Icon.PREVIEW));
        String before = state.generateExpression;
        Rect b = child(inspector, w -> w instanceof NumberSlider).bounds;
        input.down(b.x + 6, b.y + 6, 0);
        input.move(b.x + 25, b.y + 6);
        input.up(b.x + 32, b.y + 6, 0);
        layout();
        String after = state.generateExpression;
        assertFalse(before.equals(after));
        assertTrue(after.endsWith(before.substring(3)));
        click(icon(Icon.UNDO));
        assertEquals(before, state.generateExpression);
        click(icon(Icon.REDO));
        state.formulaBrush = true;
        state.generateHollow = true;
        ToolPreferences slots = new ToolPreferences();
        slots.savePreset(1, state);
        type(inspector, "0");
        assertEquals(Tool.DEFORM, slots.loadPreset(1, state, List.of()));
        layout();
        assertFalse(operations.visible);
        assertEquals(after, state.generateExpression);
        click(child(inspector, w -> w instanceof Button mode && "Edit formula".equals(mode.label.get())));
        assertTrue(operations.visible);
        assertFalse(icon(Icon.UNDO).enabled.getAsBoolean());
        assertFalse(icon(Icon.PREVIEW).active.getAsBoolean());
        List<BlockPos> dabs = List.of(new BlockPos(4, 20, 6));
        assertEquals(
            after,
            builds.previewFormula(dabs, null)
                .expression());
        assertEquals(
            after,
            builds.formulaRequest(dabs)
                .expression());
        click(icon(Icon.PREVIEW));
        assertFalse(inside());
        click(child(inspector, w -> w instanceof Button mode && "Deform".equals(mode.label.get())));
        assertFalse(operations.visible);
    }

    @Test
    public void invalidDraftAndLengthLimitLeaveHistoryAndSourceUntouched() {
        String original = state.generateExpression;
        for (String invalid : List.of("missing", "x);(y", "x)||(y", "1;type=1", "x+")) {
            type(operations, invalid);
            assertFalse(button("Union").press());
            assertEquals(original, state.generateExpression);
            assertFalse(icon(Icon.UNDO).press());
        }
        type(operations, "1");
        type(inspector, "1" + " ".repeat(Expression.MAX_LENGTH - 1));
        assertFalse(button("Keep").press());
        assertTrue(
            button("Keep").disabledHelp.get()
                .contains("256"));
        click(icon(Icon.UNDO));
        assertEquals(original, state.generateExpression);
        click(button("Union"));
        assertFalse(icon(Icon.REDO).press());
    }

    @Test
    public void pausingAnyOperationIsNeutralAndRestoresItsExactGroupedTest() {
        for (Operation op : Operation.values()) {
            Step step = new Step(op, "(x>0)||(y<1)", true);
            for (String base : List.of("0", "1")) {
                String source = FormulaStack.read(base)
                    .edit(-1, step.toggle());
                assertEquals(
                    Double.parseDouble(base),
                    Expression.compile(source)
                        .evaluate(new double[3]),
                    0);
                assertEquals(
                    List.of(step.toggle()),
                    FormulaStack.read(source)
                        .steps());
                assertEquals(
                    step.apply(base),
                    FormulaStack.read(source)
                        .edit(0, step));
            }
        }
        assertTrue(
            FormulaStack.read("(x)||(y)&&(z)")
                .steps()
                .isEmpty());
    }
}
