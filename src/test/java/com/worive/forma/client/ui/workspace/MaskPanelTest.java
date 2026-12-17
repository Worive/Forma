package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.core.BlockMask;

public class MaskPanelTest {

    private final EditorState state = new EditorState();
    private final MaskPanel panel = new MaskPanel(state, null, null);
    private final Input input = new Input(panel);

    @Test
    public void terrainControlsCombineAndClearWithTheBlockList() {
        layout();
        click("Any slope");
        assertEquals(
            BlockMask.Slope.FLAT,
            state.globalMask.mask()
                .slope());
        click("Avoid");
        click("Radius 2");
        Widget nearby = panel.childrenView()
            .stream()
            .filter(BlockChips.class::isInstance)
            .reduce((first, last) -> last)
            .orElseThrow();
        var brick = MaterialPalette.chip(new Material("Brick", "minecraft:stonebrick", 0, null));
        nearby.childrenView()
            .get(0).dropped.accept(brick);
        layout();
        var proximity = state.globalMask.mask()
            .proximity();
        assertFalse(proximity.avoid());
        assertEquals(3, proximity.radius());
        click("Radius 3");
        assertEquals(
            1,
            state.globalMask.mask()
                .proximity()
                .radius());
        click("Clear mask");
        assertNull(state.globalMask.mask());
    }

    private void layout() {
        panel.layout(new Rect(0, 0, 240, panel.contentHeight()));
    }

    private void click(String label) {
        for (Widget child : panel.childrenView()) {
            if (child instanceof Button button && label.equals(button.label.get())) {
                Rect r = child.bounds;
                assertTrue(r.bottom() <= panel.bounds.bottom());
                assertTrue(input.down(r.x + 2, r.y + 2, 0));
                input.up(r.x + 2, r.y + 2, 0);
                return;
            }
        }
        throw new AssertionError(label);
    }
}
