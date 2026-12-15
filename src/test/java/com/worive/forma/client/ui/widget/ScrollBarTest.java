package com.worive.forma.client.ui.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;

public class ScrollBarTest {

    private int scroll;

    @Test
    public void draggingTheThumbMapsTrackPositionToTheOwnersScrollRange() {
        Widget root = new Widget();
        ScrollBar bar = root.add(
            new ScrollBar(() -> scroll, () -> 300, value -> scroll = Math.max(0, Math.min(300, value)), 1, 4, false));
        root.bounds = new Rect(0, 0, 10, 100);
        bar.bounds = new Rect(0, 0, 6, 100);
        Input input = new Input(root);

        // 100 px of track shows a quarter of the content, so the thumb is 25 px tall.
        input.down(3, 5, 0);
        assertEquals(0, scroll);
        input.move(3, 50);
        assertEquals(180, scroll);
        input.move(3, 100);
        input.up(3, 100, 0);
        assertEquals(300, scroll);
    }
}
