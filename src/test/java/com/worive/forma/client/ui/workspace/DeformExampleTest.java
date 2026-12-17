package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Expression.Coordinates;
import com.worive.forma.common.core.Expression.Frame;

public class DeformExampleTest {

    private static final Cuboid BOX = new Cuboid(new BlockPos(2, 60, -18), new BlockPos(18, 68, -2));
    private static final Frame FRAME = new Frame(Coordinates.NORMALIZED, BOX);

    @Test
    public void taperHalvesBothTopDimensionsAndTwistTurnsTheTopByNinetyDegrees() {
        Expression taper = Expression.compile(DeformExample.TAPER.source);
        Expression twist = Expression.compile(DeformExample.TWIST.source);
        BlockPos base = new BlockPos(12, 60, -13);
        assertEquals(base, taper.deform(FRAME, base));
        assertEquals(base, twist.deform(FRAME, base));
        BlockPos top = new BlockPos(12, 68, -13);
        assertEquals(new BlockPos(14, 68, -16), taper.deform(FRAME, top));
        assertEquals(new BlockPos(7, 68, -12), twist.deform(FRAME, top));
        assertEquals(new BlockPos(14, 64, -14), twist.deform(FRAME, new BlockPos(16, 64, -10)));
    }

    @Test
    public void shearMovesLayersLinearlyAndBendLiftsTheMiddleOfASpan() {
        Expression shear = Expression.compile(DeformExample.SHEAR.source);
        Expression bend = Expression.compile(DeformExample.BEND.source);
        for (int i = 0; i <= 4; i++) {
            int y = 60 + 2 * i;
            assertEquals(new BlockPos(10, y, -10), shear.deform(FRAME, new BlockPos(10 + i, y, -10)));
        }
        for (int x : new int[] { 2, 18 }) {
            BlockPos end = new BlockPos(x, 64, -10);
            assertEquals(end, bend.deform(FRAME, end));
        }
        assertEquals(new BlockPos(10, 64, -10), bend.deform(FRAME, new BlockPos(10, 66, -10)));
    }

    @Test
    public void everySliderValueKeepsSamplesWithinNormalizedBoundsAndZeroIsIdentity() {
        Cuboid grid = new Cuboid(new BlockPos(-2, -2, -2), new BlockPos(2, 2, 2));
        FormulaControls controls = new FormulaControls();
        for (DeformExample example : DeformExample.values()) {
            assertEquals(1, controls.update(example.source));
            for (int value = 0; value <= 256; value++) {
                Expression expression = Expression.compile(controls.change(0, value));
                assertFalse(expression.assignsBlock());
                for (BlockPos p : grid) {
                    double[] xyz = { p.x / 2.0, p.y / 2.0, p.z / 2.0 };
                    expression.evaluate(xyz);
                    for (double axis : xyz) assertTrue(Math.abs(axis) <= 1);
                }
                if (value == 0) for (BlockPos pos : BOX) assertEquals(pos, expression.deform(FRAME, pos));
            }
        }
    }

    @Test
    public void buttonsOnlyAppearInDeformAndLoadAdjustableNormalizedRequests() {
        EditorState state = new EditorState();
        state.tool = Tool.DEFORM;
        BuildActions builds = new BuildActions(state, null, () -> 256);
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 214, 900);
        Input input = new Input(root);
        FormulaInspector inspector = root.add(
            new FormulaInspector(
                state,
                builds,
                NumberFormat.getInstance(),
                input,
                null,
                new Button("", null, () -> {}),
                () -> ""));
        for (Formula.Mode mode : Formula.Mode.values()) {
            state.formulaMode = mode;
            inspector.layout(0, 0, 214, true, true, Rect.EMPTY);
            for (DeformExample example : DeformExample.values()) {
                Button button = (Button) inspector.childrenView()
                    .stream()
                    .filter(w -> w instanceof Button b && example.label.equals(b.label.get()))
                    .findFirst()
                    .orElseThrow();
                assertEquals(mode == Formula.Mode.DEFORM, button.visible);
                if (!button.visible) continue;
                state.coordinates = Coordinates.WORLD;
                assertTrue(button.press());
                inspector.layout(0, 0, 214, true, true, Rect.EMPTY);
                Formula request = builds.formulaRequest(List.of());
                assertEquals(Coordinates.NORMALIZED, request.coordinates());
                assertEquals(example.source, request.expression());
                Rect slider = inspector.childrenView()
                    .stream()
                    .filter(w -> w.visible && w instanceof NumberSlider)
                    .findFirst()
                    .orElseThrow().bounds;
                assertTrue(input.down(slider.x + 1, slider.y + 5, 0));
                input.up(slider.x + 1, slider.y + 5, 0);
                Formula adjusted = builds.formulaRequest(List.of());
                assertEquals(example.source.replaceFirst("=[0-9]+;", "=0;"), adjusted.expression());
            }
        }
    }
}
