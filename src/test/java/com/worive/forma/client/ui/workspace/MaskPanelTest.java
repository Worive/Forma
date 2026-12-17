package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class MaskPanelTest {

    private final EditorState state = new EditorState();
    private final MaskPanel panel = new MaskPanel(state, null, null);
    private final Input input = new Input(panel);

    @Test
    public void reservedBoxesSurviveSelectionChangesAndCanBeShownAndClearedSeparately() {
        layout();
        state.selection.commit(new Cuboid(new BlockPos(2, 10, 0), new BlockPos(0, 10, 0)), false);
        click("Reserve selection");
        state.selection.clear();
        state.selection.commit(new Cuboid(new BlockPos(6, 10, 0), new BlockPos(7, 10, 0)), false);
        click("Reserve selection");
        var snapshot = state.globalMask.mask();
        assertTrue(snapshot.active());
        assertEquals("Reserved 2", state.globalMask.label());
        click("Show (2)");
        assertTrue(state.globalMask.inspecting);
        click("Hide");
        assertFalse(state.globalMask.inspecting);
        assertEquals(2, state.selection.count());
        click("Solid");
        click("Clear reserved");
        assertTrue(state.globalMask.solid);
        assertEquals(0, state.globalMask.reservedCount());
        assertEquals(
            2,
            snapshot.reserved()
                .size());
        click("Reserve selection");
        click("Clear mask");
        assertNull(state.globalMask.mask());
    }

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

    @Test
    public void disablingFiltersBeforeReservingDoesNotDisableClearanceProtection() {
        state.tool(Tool.VEGETATION);
        state.unmasked.add(Tool.VEGETATION);
        state.globalMask.solid = true;
        BlockPos track = new BlockPos(2, 10, 0);
        state.selection.commit(new Cuboid(track, new BlockPos(2, 12, 4)), false);
        layout();
        click("Reserve selection");
        assertFalse(
            state.mask()
                .solid());
        assertTrue(
            state.mask()
                .reserved()
                .get(0)
                .contains(track));
        assertTrue(
            state.mask()
                .reserved()
                .get(0)
                .contains(new BlockPos(2, 12, 4)));
        click("Ignore reserves once");
        assertTrue(state.ignoresReservations());
        assertNull(state.mask());
        state.tool(Tool.SCULPT);
        state.tool(Tool.VEGETATION);
        assertFalse(state.ignoresReservations());
        assertEquals(
            1,
            state.mask()
                .reserved()
                .size());
    }

    private void layout() {
        panel.layout(new Rect(0, 0, 240, panel.contentHeight()));
    }

    private void click(String label) {
        layout();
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
