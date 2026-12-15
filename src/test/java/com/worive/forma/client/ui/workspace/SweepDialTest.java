package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;

public class SweepDialTest {

    @Test
    public void dragSnapsClockwiseButArrowKeysRemainPrecise() {
        EditorState state = new EditorState();
        SweepDial dial = new SweepDial(state);
        dial.bounds = new Rect(50, 20, 25, 25);
        Input input = new Input(dial);
        assertTrue(input.down(63, 22, 0));
        assertEquals(360, state.revolveDegrees);
        input.move(69, 25);
        assertEquals(45, state.revolveDegrees);
        input.move(72, 33);
        assertEquals(90, state.revolveDegrees);
        input.move(62, 32);
        assertEquals(90, state.revolveDegrees);
        input.move(62, 42);
        assertEquals(180, state.revolveDegrees);
        input.move(52, 31);
        assertEquals(270, state.revolveDegrees);
        input.up(52, 31, 0);
        assertTrue(input.key(UiKey.LEFT, '\0', false, false));
        assertEquals(269, state.revolveDegrees);
    }
}
