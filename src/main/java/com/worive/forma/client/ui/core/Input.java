package com.worive.forma.client.ui.core;

import java.util.ArrayList;
import java.util.List;

public final class Input {

    private static final int DRAG_DISTANCE = 4;

    private final Widget root;
    public final TextEdit.Clipboard clipboard;

    private Widget popup;
    private Widget focus;
    private Widget beforePopup;
    private Widget focusAtPress;
    private Widget capture;
    private int captureButton;
    private int x = -1;
    private int y = -1;
    private boolean controlClick;
    private boolean keyboard;
    private int pressX;
    private int pressY;
    private Drag drag;
    private int dragButton;
    private boolean dragged;

    public Input(Widget root) {
        this(root, null);
    }

    public Input(Widget root, TextEdit.Clipboard clipboard) {
        this.root = root;
        this.clipboard = clipboard;
    }

    public Widget focusedWidget() {
        return focus;
    }

    public boolean focused(Widget widget) {
        return focus == widget;
    }

    /** Like CSS :focus-visible: a ring only after keyboard input, not after a click. */
    public boolean focusVisible(Widget widget) {
        return keyboard && focus == widget;
    }

    public boolean hasFocus() {
        return focus != null;
    }

    public boolean hovered(Widget widget) {
        return hit(x, y) == widget;
    }

    public boolean hovered(Widget widget, Rect area) {
        return area.contains(x, y) && hovered(widget);
    }

    public boolean hasCapture() {
        return capture != null;
    }

    public Rect screen() {
        return root.bounds;
    }

    public Widget clickable() {
        return popup != null ? popup : root;
    }

    public boolean popupOpen() {
        return popup != null;
    }

    public boolean popupOpen(Widget widget) {
        return popup == widget;
    }

    public void focus(Widget widget) {
        if (focus == widget) return;
        if (focus != null) focus.lostFocus();
        focus = widget;
    }

    public void openPopup(Widget widget) {
        // Replacing a menu must not leave keyboard focus inside the dismissed menu.
        if (popup == null) beforePopup = focus;
        popup = widget;
        tab(false);
    }

    public boolean closePopup() {
        if (popup == null) return false;
        popup = null;
        focus(beforePopup != null && root.contains(beforePopup, root.bounds) ? beforePopup : null);
        beforePopup = null;
        return true;
    }

    private Widget hit(int atX, int atY) {
        return clickable().hit(root.bounds, atX, atY);
    }

    /** True only while dispatching the press that moved focus away from this widget. */
    public boolean blurredByPress(Widget widget) {
        return widget != null && focusAtPress == widget && focus != widget;
    }

    public boolean down(int atX, int atY, int button) {
        return down(atX, atY, button, false);
    }

    public boolean down(int atX, int atY, int button, boolean control) {
        move(atX, atY);
        keyboard = false;
        if (capture != null) return true;
        Widget target = hit(x, y);
        if (target == null && closePopup()) return true;
        focusAtPress = focus;
        try {
            if (button == 0) focus(target != null && target.focusable() ? target : null);
            if (target == null) return false;
            pressX = x;
            pressY = y;
            controlClick = control;
            if (target.down(this, x, y, button)) {
                capture = target;
                captureButton = button;
            }
        } finally {
            controlClick = false;
            focusAtPress = null;
        }
        return true;
    }

    /** The drag that has left its press point, or null. */
    public Drag dragging() {
        return dragged ? drag : null;
    }

    /** Starts a drag that does not come from a widget, such as one that starts in the world. */
    public void beginDrag(Drag started, int button) {
        drag = started;
        dragButton = button;
        dragged = false;
        pressX = x;
        pressY = y;
    }

    public boolean cancelDrag() {
        boolean was = drag != null;
        drag = null;
        dragged = false;
        return was;
    }

    /** The visible areas of the widgets that accept the drag in progress. */
    public List<Rect> dropAreas() {
        List<Rect> areas = new ArrayList<>();
        if (dragged) clickable().dropAreas(areas, root.bounds, drag);
        return areas;
    }

    private boolean pastPress() {
        return Math.abs(x - pressX) >= DRAG_DISTANCE || Math.abs(y - pressY) >= DRAG_DISTANCE;
    }

    /** A drag that starts inside a popup closes it, so what lies under the popup can take the drop. */
    private boolean startDrag() {
        Drag started = capture.dragFrom(pressX, pressY);
        if (started == null) return false;
        capture.cancelCapture();
        capture = null;
        drag = started;
        dragButton = 0;
        dragged = true;
        closePopup();
        return true;
    }

    public boolean controlClick() {
        return controlClick;
    }

    public void move(int atX, int atY) {
        x = atX;
        y = atY;
        if (drag != null && !dragged && pastPress()) dragged = true;
        if (capture != null) {
            if (captureButton == 0 && pastPress() && startDrag()) return;
            capture.move(this, x, y);
        }
    }

    private boolean shiftClick;

    public boolean shiftClick() {
        return shiftClick;
    }

    public void up(int atX, int atY, int button, boolean shift) {
        shiftClick = shift;
        try {
            up(atX, atY, button);
        } finally {
            shiftClick = false;
        }
    }

    public void up(int atX, int atY, int button) {
        move(atX, atY);
        if (drag != null) {
            if (button != dragButton) return;
            Drag finished = drag;
            boolean moved = dragged;
            cancelDrag();
            if (!moved) {
                if (finished.click() != null) finished.click()
                    .run();
                return;
            }
            Widget target = clickable().dropTarget(root.bounds, x, y, finished);
            if (target != null) target.dropped.accept(finished);
            return;
        }
        if (capture == null || captureButton != button) return;
        Widget target = capture;
        capture = null;
        target.up(this, x, y);
    }

    public boolean wheel(int atX, int atY, int steps) {
        move(atX, atY);
        Widget target = hit(x, y);
        return target != null && capture == null && target.wheel(x, y, steps);
    }

    public boolean key(UiKey key, char character, boolean shift, boolean control) {
        keyboard = true;
        if (key == UiKey.TAB) {
            tab(shift);
            return true;
        }
        return focus != null && focus.key(key, character, shift, control);
    }

    private void tab(boolean previous) {
        List<Widget> order = new ArrayList<>();
        Widget layer = clickable();
        layer.focusOrder(order, root.bounds);
        if (order.isEmpty()) {
            focus(null);
            return;
        }
        int position = order.indexOf(focus);
        int next = position < 0 ? (previous ? order.size() - 1 : 0)
            : Math.floorMod(position + (previous ? -1 : 1), order.size());
        Widget target = order.get(next);
        focus(target);
        layer.revealTabFocus(target, root.bounds);
    }

    public void reconcileLayout() {
        if (popup != null && !popup.contains(popup, root.bounds)) closePopup();
        Widget layer = popup != null ? popup : root;
        if (focus != null && !layer.contains(focus, root.bounds)) focus(null);
        if (capture != null && !layer.contains(capture, root.bounds)) {
            capture.cancelCapture();
            capture = null;
        }
    }

    public void reset() {
        releasePointer();
        closePopup();
        focus(null);
    }

    /** Losing OS focus ends gestures but keeps the modal and its text editing context. */
    public void releasePointer() {
        if (capture != null) capture.cancelCapture();
        capture = null;
        cancelDrag();
        x = -1;
        y = -1;
    }

    public String tooltip() {
        Widget target = hit(x, y);
        return target != null && capture == null && drag == null ? target.tooltip(x, y) : "";
    }

    /** On-demand failure context for tests and development. Paths use child indices in the retained tree. */
    public String inspect() {
        StringBuilder out = new StringBuilder();
        Widget hover = hit(x, y);
        inspect(out, "root", root, root.bounds, hover);
        if (popup != null) inspect(out, "popup", popup, root.bounds, hover);
        return out.toString();
    }

    private void inspect(StringBuilder out, String path, Widget widget, Rect clip, Widget hover) {
        if (!widget.visible) return;
        Rect area = clip.intersect(widget.bounds);
        out.append(path)
            .append(' ')
            .append(
                widget.getClass()
                    .getSimpleName());
        out.append(" bounds=")
            .append(box(widget.bounds))
            .append(" clip=")
            .append(box(area));
        if (widget == focus) out.append(" focus");
        if (widget == hover) out.append(" hover");
        if (widget == capture) out.append(" capture");
        out.append('\n');
        for (int i = 0; i < widget.children.size(); i++)
            inspect(out, path + "/" + i, widget.children.get(i), area, hover);
    }

    private static String box(Rect area) {
        return area.x + "," + area.y + " " + area.width + "x" + area.height;
    }

    public void draw(Paint paint) {
        root.paint(paint, this, root.bounds);
        if (popup != null) popup.paint(paint, this, root.bounds);
    }
}
