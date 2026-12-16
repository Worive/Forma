package com.worive.forma.client.ui.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class Widget {

    final List<Widget> children = new ArrayList<>();
    public Rect bounds = Rect.EMPTY;
    public boolean visible = true;
    /** Makes the widget a drag source: the drag it starts when the pointer moves away from a press on it. */
    public Supplier<Drag> dragSource;
    /** Makes the widget a drop target for the drags it accepts. */
    public Predicate<Drag> dropAccepts;
    public Consumer<Drag> dropped;

    public <T extends Widget> T add(T child) {
        children.add(child);
        return child;
    }

    protected void remove(Widget child) {
        children.remove(child);
    }

    public List<Widget> childrenView() {
        return Collections.unmodifiableList(children);
    }

    protected void draw(Paint paint, Input input) {}

    protected boolean focusable() {
        return false;
    }

    protected boolean down(Input input, int x, int y, int button) {
        return false;
    }

    protected Drag dragFrom(int x, int y) {
        return dragSource == null ? null : dragSource.get();
    }

    protected void move(Input input, int x, int y) {}

    protected void up(Input input, int x, int y) {}

    protected void cancelCapture() {}

    protected boolean wheel(int x, int y, int steps) {
        return false;
    }

    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        return false;
    }

    protected void lostFocus() {}

    public String tooltip(int x, int y) {
        return "";
    }

    final Widget hit(Rect clip, int x, int y) {
        if (!visible) return null;
        Rect area = clip.intersect(bounds);
        if (!area.contains(x, y)) return null;
        for (int i = children.size() - 1; i >= 0; i--) {
            Widget hit = children.get(i)
                .hit(area, x, y);
            if (hit != null) return hit;
        }
        return this;
    }

    final Widget dropTarget(Rect clip, int x, int y, Drag drag) {
        if (!visible) return null;
        Rect area = clip.intersect(bounds);
        if (!area.contains(x, y)) return null;
        for (int i = children.size() - 1; i >= 0; i--) {
            Widget target = children.get(i)
                .dropTarget(area, x, y, drag);
            if (target != null) return target;
        }
        return dropAccepts != null && dropAccepts.test(drag) ? this : null;
    }

    final void dropAreas(List<Rect> areas, Rect clip, Drag drag) {
        if (!visible) return;
        Rect area = clip.intersect(bounds);
        if (area.width == 0 || area.height == 0) return;
        if (dropAccepts != null && dropAccepts.test(drag)) areas.add(area);
        for (Widget child : children) child.dropAreas(areas, area, drag);
    }

    final void paint(Paint paint, Input input, Rect clip) {
        if (!visible) return;
        Rect area = clip.intersect(bounds);
        if (area.width == 0 || area.height == 0) return;
        paint.pushClip(area);
        draw(paint, input);
        for (Widget child : children) child.paint(paint, input, area);
        paint.popClip();
    }

    final boolean contains(Widget target, Rect clip) {
        if (!visible) return false;
        Rect area = clip.intersect(bounds);
        if (area.width == 0 || area.height == 0) return false;
        if (this == target) return true;
        for (Widget child : children) {
            if (child.contains(target, area)) return true;
        }
        return false;
    }

    /** Returns the actual vertical scroll applied to bring a tabbed descendant into view. */
    protected int scrollForFocus(int delta) {
        return 0;
    }

    /** Adjust inner viewports first so outer ones see the target's position after the next layout. */
    final Rect revealTabFocus(Widget target, Rect clip) {
        if (!visible) return null;
        Rect area = clip.intersect(bounds);
        if (area.width == 0 || area.height == 0) return null;
        if (this == target) return bounds;
        for (Widget child : children) {
            Rect field = child.revealTabFocus(target, area);
            if (field == null) continue;
            if (field.height > bounds.height) return field;
            int delta = field.y < bounds.y ? field.y - bounds.y : Math.max(0, field.bottom() - bounds.bottom());
            int moved = delta == 0 ? 0 : scrollForFocus(delta);
            return moved == 0 ? field : new Rect(field.x, field.y - moved, field.width, field.height);
        }
        return null;
    }

    final void focusOrder(List<Widget> order, Rect clip) {
        if (!visible) return;
        Rect area = clip.intersect(bounds);
        if (area.width == 0 || area.height == 0) return;
        if (focusable()) order.add(this);
        for (Widget child : children) child.focusOrder(order, area);
    }
}
