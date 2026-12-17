package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.FormulaPreset;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class SharedFormulaTest {

    private String text;
    private boolean unavailable;
    private final EditorState state = new EditorState();
    private final Input input = new Input(new Widget(), new TextEdit.Clipboard() {

        @Override
        public String read() {
            return text;
        }

        @Override
        public void write(String value) {
            if (!unavailable) text = value;
        }
    });
    private final SharedFormula menu = new SharedFormula(state, input, new Toasts());

    public SharedFormulaTest() {
        state.tool(Tool.DEFORM);
        menu.actions.bounds = new Rect(10, 10, 328, 26);
        menu.layout(640, 360);
    }

    private void press(Widget parent, String label) {
        Button b = (Button) parent.childrenView()
            .stream()
            .filter(
                w -> w instanceof Button button && button.label.get()
                    .equals(label))
            .findFirst()
            .get();
        assertTrue(b.press());
        menu.layout(640, 360);
    }

    @Test
    public void inspectCancelAndLoadPreserveDestinationAndKeepTheReviewedCode() {
        String original = "width=3; h=8; r=1; (x<width)&&!(y>h)";
        state.generateExpression = original;
        press(menu.actions, "Copy design");
        state.generateExpression = "z>0";
        state.globalMask.minY = 12;
        BlockPos at = new BlockPos(10, 12, 8);
        state.selection.commit(new Cuboid(at, at), false);
        press(menu.actions, "Paste design…");
        assertTrue(input.popupOpen(menu));
        assertEquals(
            3,
            menu.childrenView()
                .stream()
                .filter(w -> w instanceof NumberSlider && w.visible)
                .count());
        assertTrue(menu.bounds.bottom() < 360);
        press(menu, "Cancel");
        assertEquals("z>0", state.generateExpression);
        press(menu.actions, "Paste design…");
        text = "a different clipboard";
        press(menu, "Load preview");
        assertEquals(original, state.generateExpression);
        assertTrue(state.formulaControlsOnly);
        assertEquals(Integer.valueOf(12), state.globalMask.minY);
        assertEquals(at, state.selection.activeBox().min);
        assertFalse(input.popupOpen());
    }

    @Test
    public void unsupportedAndDamagedCodesCannotReplaceTheDraft() {
        String token = FormulaPreset.share(state);
        String source = state.expression();
        for (String invalid : new String[] { null, "", "Forma/DEFORM|1|", token.replace("|1|", "|2|"), token + "|extra",
            token + "!", "A".repeat(1201), "Forma/DEFORM|1|GENERATE|SELECTION|0|CENTER|0|eCs=" }) {
            text = invalid;
            press(menu.actions, "Paste design…");
            assertFalse(input.popupOpen());
            assertEquals(source, state.expression());
        }
    }

    @Test
    public void silentClipboardFailureKeepsTheLocalCopyButNeverOverridesNewClipboardText() {
        unavailable = true;
        String old = state.expression();
        press(menu.actions, "Copy design");
        state.generateExpression = "z>0";
        press(menu.actions, "Paste design…");
        press(menu, "Load preview");
        assertEquals(old, state.expression());
        text = "unrelated";
        press(menu.actions, "Paste design…");
        assertFalse(input.popupOpen());
    }

    @Test
    public void allModesAndTargetsRoundTrip() {
        for (Formula.Mode mode : Formula.Mode.values()) for (boolean brush : new boolean[] { false, true }) {
            state.formulaMode = mode;
            state.formulaBrush = brush;
            String value = FormulaPreset.share(state);
            assertEquals(value, FormulaPreset.share(FormulaPreset.preview(" " + value + "\n")));
        }
    }
}
