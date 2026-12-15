package com.worive.forma.client.ui.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;

public class ButtonTest {

    private int presses;

    @Test
    public void clickingRunsTheActionWithoutKeepingFocus() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Button button = root.add(new Button("Apply", null, () -> presses++));
        button.bounds = new Rect(10, 10, 40, 20);
        Input input = new Input(root);

        input.down(20, 15, 0);
        input.up(20, 15, 0);

        assertEquals(1, presses);
        // Focus would swallow flight keys and let Space re-run the action.
        assertFalse(input.hasFocus());
    }
}
