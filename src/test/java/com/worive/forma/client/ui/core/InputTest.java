package com.worive.forma.client.ui.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class InputTest {

    @Test
    public void hitTestingClipsChildrenAndCaptureOwnsMotionAndRelease() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Widget panel = root.add(new Widget());
        panel.bounds = new Rect(20, 20, 30, 40);
        Probe slider = panel.add(new Probe(new Rect(40, 20, 30, 20)));
        Input input = new Input(root);
        input.down(55, 25, 0);
        assertEquals(0, slider.downs);
        input.down(45, 25, 0);
        assertTrue(input.focused(slider));
        assertTrue(input.hasCapture());
        assertTrue(
            input.inspect()
                .contains("root/0/0 Probe bounds=40,20 30x20 clip=40,20 10x20 focus hover capture"));
        input.move(99, 99);
        input.up(99, 99, 1);
        assertTrue(input.hasCapture());
        input.up(110, 106, 0);
        assertEquals(110, slider.lastX);
        assertEquals(1, slider.releases);
        assertFalse(input.hasCapture());

        input.down(45, 25, 0);
        input.reset();
        assertEquals(1, slider.cancels);
        assertFalse(input.hasCapture());
        assertFalse(input.hasFocus());
    }

    @Test
    public void replacingAMenuRestoresTheOriginalTrigger() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Probe trigger = root.add(new Probe(root.bounds));
        Input input = new Input(root);
        input.focus(trigger);
        for (int i = 0; i < 2; i++) {
            Widget menu = new Widget();
            menu.bounds = root.bounds;
            Probe field = menu.add(new Probe(menu.bounds));
            input.openPopup(menu);
            assertTrue(input.focused(field));
        }
        input.closePopup();
        assertTrue(input.focused(trigger));
    }

    @Test
    public void popupTrapsTabAndConsumesOutsideClick() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Probe trigger = root.add(new Probe(new Rect(10, 10, 10, 10)));
        Probe outside = root.add(new Probe(new Rect(50, 10, 10, 10)));
        Widget popup = new Widget();
        popup.bounds = new Rect(10, 20, 25, 20);
        Probe item = popup.add(new Probe(popup.bounds));
        Input input = new Input(root);
        input.focus(trigger);
        input.openPopup(popup);
        assertTrue(input.focused(item));
        input.key(UiKey.TAB, '\0', true, false);
        assertTrue(input.focused(item));
        assertTrue(input.down(55, 15, 0));
        assertEquals(0, outside.downs);
        assertTrue(input.focused(trigger));
    }

    @Test
    public void resizedLayoutDropsFocusAndCaptureFromHiddenControls() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Probe field = root.add(new Probe(new Rect(40, 20, 30, 20)));
        Input input = new Input(root);
        input.down(45, 25, 0);
        field.visible = false;
        input.reconcileLayout();
        assertFalse(input.hasFocus());
        assertFalse(input.hasCapture());
        assertEquals(1, field.cancels);
    }

    @Test
    public void dragFromSourceDropsOnAcceptingTargetAndSkipsTheClick() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Probe source = root.add(new Probe(new Rect(0, 0, 20, 20)));
        source.dragSource = () -> new Drag("chip", null, "Chip");
        Widget target = root.add(new Widget());
        target.bounds = new Rect(60, 60, 20, 20);
        List<Object> dropped = new ArrayList<>();
        target.dropAccepts = drag -> "chip".equals(drag.payload());
        target.dropped = drag -> dropped.add(drag.payload());
        Widget refuses = root.add(new Widget());
        refuses.bounds = new Rect(60, 10, 20, 20);
        refuses.dropAccepts = drag -> false;
        refuses.dropped = drag -> dropped.add("wrong");
        Input input = new Input(root);

        input.down(5, 5, 0);
        input.move(7, 6);
        assertEquals(null, input.dragging());
        input.move(30, 30);
        assertEquals(
            "Chip",
            input.dragging()
                .label());
        assertEquals(1, source.cancels);
        assertFalse(input.hasCapture());
        assertEquals(
            1,
            input.dropAreas()
                .size());
        assertEquals(
            60,
            input.dropAreas()
                .get(0).x);
        input.up(70, 70, 0);
        assertEquals(List.of("chip"), dropped);
        assertEquals(0, source.releases);
        assertEquals(null, input.dragging());

        input.down(5, 5, 0);
        input.move(30, 15);
        input.up(70, 20, 0);
        assertEquals(List.of("chip"), dropped);
    }

    @Test
    public void pressWithoutMovingStillClicksADragSource() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Probe source = root.add(new Probe(new Rect(0, 0, 20, 20)));
        source.dragSource = () -> new Drag("chip", null, "Chip");
        Input input = new Input(root);
        input.down(5, 5, 0);
        input.move(7, 7);
        input.up(7, 7, 0);
        assertEquals(1, source.releases);
    }

    @Test
    public void dragLeavingAPopupClosesItAndCancelDropsNothing() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Widget popup = new Widget();
        popup.bounds = new Rect(0, 0, 50, 50);
        Probe source = popup.add(new Probe(new Rect(0, 0, 20, 20)));
        source.dragSource = () -> new Drag("chip", null, "Chip");
        Widget target = root.add(new Widget());
        target.bounds = new Rect(60, 60, 20, 20);
        List<Object> dropped = new ArrayList<>();
        target.dropAccepts = drag -> true;
        target.dropped = drag -> dropped.add(drag.payload());
        Input input = new Input(root);
        input.openPopup(popup);
        input.down(5, 5, 0);
        input.move(40, 40);
        assertFalse(input.popupOpen());
        assertEquals(
            "Chip",
            input.dragging()
                .label());
        assertTrue(input.cancelDrag());
        input.up(70, 70, 0);
        assertTrue(dropped.isEmpty());
    }

    @Test
    public void worldDragClicksWhenItNeverLeavesThePressAndDropsOtherwise() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 100, 100);
        Widget target = root.add(new Widget());
        target.bounds = new Rect(60, 60, 20, 20);
        List<Object> dropped = new ArrayList<>();
        target.dropAccepts = drag -> true;
        target.dropped = drag -> dropped.add(drag.payload());
        Input input = new Input(root);
        int[] clicks = { 0 };
        Drag drag = new Drag("block", null, "Block", () -> clicks[0]++);

        input.move(10, 10);
        input.beginDrag(drag, 0);
        input.up(11, 10, 0);
        assertEquals(1, clicks[0]);
        assertTrue(dropped.isEmpty());

        input.beginDrag(drag, 0);
        input.move(70, 70);
        input.up(70, 70, 0);
        assertEquals(List.of("block"), dropped);
        assertEquals(1, clicks[0]);
    }

    private static final class Probe extends Widget {

        int downs;
        int lastX;
        int releases;
        int cancels;

        Probe(Rect bounds) {
            this.bounds = bounds;
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            downs++;
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            lastX = x;
        }

        @Override
        protected void up(Input input, int x, int y) {
            releases++;
        }

        @Override
        protected void cancelCapture() {
            cancels++;
        }
    }
}
