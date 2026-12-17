package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.function.Predicate;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.workspace.FormulaStack.Operation;
import com.worive.forma.client.ui.workspace.FormulaStack.Step;
import com.worive.forma.common.core.Expression;

public class FormulaGraphTest {

    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final FormulaInspector inspector;
    private final FormulaOperations operations;
    private final FormulaGraph graph;

    public FormulaGraphTest() {
        state.tool = Tool.DEFORM;
        state.generateExpression = "r=2;((x<r)||(z>1))&&!(y>0); ";
        root.bounds = new Rect(0, 0, 200, 700);
        inspector = root.add(
            new FormulaInspector(
                state,
                new BuildActions(state, null, () -> 256),
                NumberFormat.getInstance(),
                input,
                null,
                new Button("", null, () -> {}),
                () -> ""));
        layout();
        operations = (FormulaOperations) child(inspector, w -> w instanceof FormulaOperations);
        graph = (FormulaGraph) child(operations, w -> w instanceof FormulaGraph);
    }

    private void layout() {
        inspector.layout(3, 5, 194, true, true, Rect.EMPTY);
        input.reconcileLayout();
    }

    private Widget child(Widget parent, Predicate<Widget> filter) {
        return parent.childrenView()
            .stream()
            .filter(filter)
            .findFirst()
            .orElseThrow();
    }

    private Button button(Widget parent, String label) {
        return (Button) child(
            parent,
            w -> w.visible && w instanceof Button b
                && b.label.get()
                    .startsWith(label));
    }

    private Button icon(Icon icon) {
        return (Button) child(operations, w -> w.visible && w instanceof Button b && b.icon == icon);
    }

    private void click(Widget target) {
        Rect b = target.bounds;
        assertTrue(input.down(b.x + 5, b.y + 5, 0));
        input.up(b.x + 5, b.y + 5, 0);
        layout();
    }

    private void type(String source) {
        assertTrue(inspector.editingText());
        for (char c : source.toCharArray()) input.key(UiKey.OTHER, c, false, false);
        layout();
    }

    @Test
    public void namedResultsCanFeedLaterTestsAndProtectTheirDependencies() {
        String original = state.generateExpression;
        click(button(inspector, "Nodes"));
        click(button(operations, "1  Union"));
        Widget test = child(operations, w -> w instanceof TextField);
        click(child(operations, w -> w instanceof TextField && w != test));
        type("rim");
        click(button(operations, "Union"));
        String named = "r=2;rim=(x<r)||(z>1);(rim)&&!(y>0); ";
        assertEquals(named, state.generateExpression);
        click(button(operations, "Use · rim"));
        click(button(operations, "Union"));
        String branched = "r=2;rim=(x<r)||(z>1);((rim)&&!(y>0))||(rim); ";
        assertEquals(branched, state.generateExpression);
        assertTrue(button(operations, "rim · from 1").visible);
        assertEquals(
            1,
            Expression.compile(branched)
                .evaluate(new double[] { 0, 1, 0 }),
            0);
        assertFalse(icon(Icon.CLOSE).press());
        click(icon(Icon.DOWN));
        assertEquals("r=2;rim=((x<r)&&!(y>0))||(z>1);(rim)||(rim); ", state.generateExpression);
        click(icon(Icon.UNDO));
        click(button(graph, "Base"));
        type("z");
        assertEquals(branched.replace("x<r", "z"), state.generateExpression);
        click(icon(Icon.UNDO));
        click(button(inspector, "Nodes"));
        assertFalse(icon(Icon.CLOSE).press());
        click(icon(Icon.UNDO));
        assertEquals(named, state.generateExpression);
        click(icon(Icon.UNDO));
        assertEquals(original, state.generateExpression);
    }

    @Test
    public void immediateAndPausedConsumersCannotMoveAboveTheirInput() {
        state.generateExpression = "rim=(x)||(y);(rim)&& (1||(rim));";
        layout();
        click(button(inspector, "Nodes"));
        assertFalse(icon(Icon.DOWN).press());
        assertFalse(icon(Icon.CLOSE).press());
        click(button(operations, "1  Union"));
        assertFalse(button(operations, "Use result").press());
        click(button(operations, "2  Keep"));
        assertTrue(button(operations, "Use · rim").enabled.getAsBoolean());
    }

    @Test
    public void nodesSelectSourceAndReuseValidatedEditingAndHistory() {
        String original = state.generateExpression;
        assertFalse(graph.visible);
        click(button(inspector, "Nodes"));
        assertTrue(graph.visible);
        assertFalse(icon(Icon.UNDO).enabled.getAsBoolean());
        click(button(graph, "Base"));
        type("x==0");
        assertEquals("r=2;((x==0)||(z>1))&&!(y>0); ", state.generateExpression);
        click(icon(Icon.UNDO));
        assertEquals(original, state.generateExpression);
        click(button(operations, "z>1"));
        type("y>");
        assertFalse(button(operations, "Keep").enabled.getAsBoolean());
        assertEquals(original, state.generateExpression);
        type("2");
        click(button(operations, "Keep"));
        String edited = "r=2;((x<r)&&(y>2))&&!(y>0); ";
        assertEquals(edited, state.generateExpression);
        click(button(operations, "On"));
        assertFalse(
            FormulaStack.read(state.generateExpression)
                .steps()
                .get(0)
                .enabled());
        click(button(operations, "1  Keep"));
        assertTrue(input.focused(child(operations, w -> w instanceof TextField)));
        click(button(operations, "Cancel"));
        click(button(inspector, "Nodes"));
        assertFalse(graph.visible);
        assertTrue(button(operations, "1  Off · Keep · y>2").visible);
        click(icon(Icon.UNDO));
        assertEquals(edited, state.generateExpression);
        click(icon(Icon.UNDO));
        assertEquals(original, state.generateExpression);
        click(icon(Icon.REDO));
        assertEquals(edited, state.generateExpression);
    }

    @Test
    public void pagesFollowMovesAndAppendsAndClampAfterRemovalOrSourceReplacement() {
        String source = "x";
        for (int i = 1; i <= 12; i++) source = new Step(Operation.UNION, "y>" + i, true).apply(source);
        state.generateExpression = source;
        layout();
        click(button(inspector, "Nodes"));
        int height = inspector.contentHeight();
        assertTrue(inspector.bounds.bottom() <= root.bounds.bottom());
        Button first = button(operations, "1  Union");
        assertTrue(first.bounds.right() < button(operations, "y>1").bounds.x);
        assertTrue(first.bounds.bottom() < icon(Icon.DOWN).bounds.y);
        click(button(graph, "Later"));
        assertFalse(first.visible);
        assertEquals(height, inspector.contentHeight());
        assertEquals(source, state.generateExpression);
        click(icon(Icon.UP));
        assertTrue(button(operations, "3  Union").visible);
        assertEquals(
            "y>4",
            FormulaStack.read(state.generateExpression)
                .steps()
                .get(2)
                .test());
        click(icon(Icon.UNDO));
        assertEquals(source, state.generateExpression);
        click(button(operations, "Cut"));
        assertTrue(button(operations, "13  Cut").visible);
        click(icon(Icon.CLOSE));
        assertEquals(source, state.generateExpression);
        assertTrue(button(operations, "12  Union").visible);
        click(button(graph, "Earlier"));
        assertTrue(button(operations, "7  Union").visible);
        state.generateExpression = "1";
        layout();
        assertTrue(button(graph, "Base · 1").visible);
        assertFalse(icon(Icon.UNDO).enabled.getAsBoolean());
        assertTrue(inspector.contentHeight() < height);
        click(button(inspector, "Deform"));
        assertFalse(operations.visible);
        assertFalse(child(inspector, w -> w instanceof Button b && "Nodes".equals(b.label.get())).visible);
    }
}
