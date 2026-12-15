package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;

public class NumberSliderTest {

    @Test
    public void narrowSliderGivesTheWholeRowToItsStepper() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 90, 25);
        Input input = new Input(root);
        AtomicInteger current = new AtomicInteger(16);
        NumberSlider slider = root.add(new NumberSlider(25, current::get, current::set));
        slider.layout(root.bounds, true);
        input.down(3, 10, 0);
        input.up(3, 10, 0);
        assertEquals(15, current.get());
        assertTrue(
            input.tooltip()
                .startsWith("Click to step"));
        input.down(40, 10, 0);
        assertTrue(slider.editing());
    }

    @Test
    public void quickTrackStepsAndArithmeticShareOneValue() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 200, 25);
        Input input = new Input(root);
        AtomicInteger current = new AtomicInteger(1);
        NumberSlider slider = root.add(new NumberSlider(25, 50, current::get, current::set));
        slider.layout(root.bounds, true);
        input.down(20, 10, 0);
        input.up(205, 10, 0);
        assertEquals(25, current.get());
        input.down(190, 10, 0);
        input.up(190, 10, 0);
        assertEquals(26, current.get());
        input.down(160, 10, 0);
        assertTrue(slider.editing());
        for (char c : "7*6".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\n', false, false);
        assertEquals(42, current.get());
        input.down(130, 10, 0);
        input.up(130, 10, 0);
        assertEquals(41, current.get());
        input.key(UiKey.END, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(50, current.get());
    }

    @Test
    public void compactSignedFieldSupportsTypingSteppingAndDragging() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 96, 25);
        Input input = new Input(root);
        AtomicInteger current = new AtomicInteger(0);
        root.add(NumberText.field(current::get, current::set, -10, 10, input, null)).bounds = root.bounds;
        input.down(48, 10, 0);
        input.up(48, 10, 0);
        for (char c : "-2*3".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\n', false, false);
        assertEquals(-6, current.get());
        input.down(90, 10, 0);
        input.up(90, 10, 0);
        assertEquals(-5, current.get());
        input.down(5, 10, 0);
        input.up(-50, 10, 0);
        assertEquals(-10, current.get());
        assertFalse(input.hasCapture());
    }

    @Test
    public void speedUsesDisplayedMultipliersAndRejectsOutOfRangeInput() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 204, 25);
        Input input = new Input(root);
        AtomicInteger current = new AtomicInteger(4);
        NumberSlider slider = root.add(new NumberSlider(2, 40, current::get, current::set, true).format(4, "×"));
        slider.layout(root.bounds, true);
        input.down(155, 10, 0);
        for (char c : "15".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\n', false, false);
        assertTrue(slider.editing());
        assertEquals(4, current.get());
        input.key(UiKey.A, 'a', false, true);
        for (char c : "1.25".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\n', false, false);
        assertEquals(5, current.get());
    }

    @Test
    public void controlClickAcceptsArithmeticBeyondTheTrackRange() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 150, 25);
        Input input = new Input(root, new TextEdit.Clipboard() {

            @Override
            public String read() {
                return "24+6";
            }

            @Override
            public void write(String text) {}
        });
        AtomicInteger current = new AtomicInteger(1);
        NumberSlider slider = root.add(new NumberSlider(25, 50, current::get, current::set));
        slider.layout(root.bounds, true);
        input.down(20, 10, 0, true);
        assertTrue(slider.editing());
        assertFalse(input.hasCapture());
        input.key(UiKey.A, 'a', false, true);
        input.key(UiKey.V, 'v', false, true);
        input.key(UiKey.ENTER, '\n', false, false);
        assertEquals(30, current.get());
        assertFalse(slider.editing());
    }
}
