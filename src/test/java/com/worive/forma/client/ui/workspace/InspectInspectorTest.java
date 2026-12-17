package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Inspection;
import com.worive.forma.client.editor.EditorState.Target;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class InspectInspectorTest {

    @Test
    public void machineBoundsReplaceTheSelectionOnlyWhilePinned() {
        EditorState state = new EditorState();
        InspectInspector inspector = new InspectInspector(state, null, new Widget());
        BlockPos at = new BlockPos(-16, 64, 3);
        state.selection.commit(new Cuboid(at, at), false);
        Target controller = new Target(at, "Freezer", "gregtech:gt.blockmachines", 0);
        Cuboid volume = new Cuboid(new BlockPos(-18, 63, 2), new BlockPos(-16, 65, 4));
        state.inspection = new Inspection(controller, 0, "Plains", 0, 15, "Machine", volume);
        state.editPin = at;
        Rect panel = new Rect(0, 0, 224, inspector.contentHeight());
        inspector.layout(panel, true, true, panel);
        Button select = (Button) inspector.childrenView()
            .stream()
            .filter(w -> w instanceof Button b && "Select machine bounds".equals(b.label.get()))
            .findFirst()
            .get();
        assertTrue(select.visible);
        assertTrue(select.press());
        assertEquals(27, state.selection.count());
        state.selection.undo();
        assertEquals(1, state.selection.count());
        Button exclude = (Button) inspector.childrenView()
            .stream()
            .filter(w -> w instanceof Button b && "Exclude from selection".equals(b.label.get()))
            .findFirst()
            .get();
        assertFalse(exclude.press());
        state.selection.commit(new Cuboid(new BlockPos(-19, 62, 1), new BlockPos(-15, 66, 5)), false);
        assertTrue(exclude.press());
        assertEquals(125 - 27, state.selection.count());
        assertFalse(state.selection.allows(-17, 64, 3));
        assertTrue(state.selection.allows(-19, 64, 3));
        assertFalse(exclude.press());
        state.selection.undo();
        assertEquals(125, state.selection.count());
        state.selection.undo();
        state.editPin = null;
        assertFalse(exclude.press());
        assertFalse(select.press());
        assertEquals(1, state.selection.count());
    }

    @Test
    public void copiesOnlyCurrentPinnedBlock() {
        EditorState state = new EditorState();
        Widget actions = new Widget();
        StringBuilder clipboard = new StringBuilder();
        InspectInspector inspector = new InspectInspector(state, new TextEdit.Clipboard() {

            @Override
            public String read() {
                return clipboard.toString();
            }

            @Override
            public void write(String value) {
                clipboard.replace(0, clipboard.length(), value);
            }
        }, actions);
        Button copy = (Button) actions.childrenView()
            .get(0);
        BlockPos at = new BlockPos(-17, 64, 32);
        Target chest = new Target(at, "Chest", "minecraft:chest", 2);
        state.inspection = new Inspection(
            chest,
            0,
            "Plains (#1)",
            0,
            15,
            "net.minecraft.tileentity.TileEntityChest",
            null);
        Rect panel = new Rect(0, 0, 256, inspector.contentHeight());
        Rect footer = new Rect(0, panel.bottom(), panel.width, 26);

        inspector.layout(panel, true, true, footer);
        assertFalse(copy.visible);
        assertFalse(copy.press());
        assertEquals("", inspector.status(true));
        state.editPin = at;
        inspector.layout(panel, true, true, footer);
        assertTrue(copy.press());
        assertEquals("minecraft:chest", clipboard.toString());

        state.editPin = new BlockPos(-16, 64, 32);
        assertFalse(copy.press());
        assertEquals("Pinned chunk is unavailable", inspector.status(false));
        assertEquals("minecraft:chest", clipboard.toString());
    }

    @Test
    public void measurementsStartBelowTheTabsAndRemovalTargetsTheFocusedPin() {
        EditorState state = new EditorState();
        Widget actions = new Widget();
        InspectInspector inspector = new InspectInspector(state, null, actions);
        state.measuring = true;
        Rect panel = new Rect(0, 0, 224, 400);
        Rect footer = new Rect(0, 400, 114, 28);
        inspector.layout(panel, true, true, footer);
        Button remove = (Button) actions.childrenView()
            .get(1);
        assertEquals(29, inspector.contentHeight());
        assertEquals(
            2,
            inspector.childrenView()
                .stream()
                .filter(w -> w.visible)
                .count());
        assertTrue(remove.visible);
        assertFalse(remove.press());
        assertFalse(
            remove.tooltip(0, 0)
                .isEmpty());
        BlockPos first = new BlockPos(-1, 64, 0);
        state.addMeasurePin(first);
        assertEquals("Pick a second block to measure", inspector.status(false));
        for (int i = 0; i < 10; i++) state.addMeasurePin(new BlockPos(i, 65, 1));
        state.addMeasurePin(first);
        inspector.layout(panel, true, true, footer);
        assertEquals("Total distance between consecutive block centers", inspector.tooltip(100, 50));
        assertEquals("Remove pin 1", remove.label.get());
        assertTrue(remove.press());
        assertEquals(new BlockPos(0, 65, 1), state.focusedPin());
        assertEquals(10, state.measurePins.size());
        assertEquals("", inspector.status(false));
        state.measuring = false;
        inspector.layout(panel, true, true, footer);
        assertFalse(remove.visible);
        assertFalse(remove.press());
    }
}
