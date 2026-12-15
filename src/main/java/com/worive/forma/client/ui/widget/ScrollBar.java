package com.worive.forma.client.ui.widget;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;

/** Draggable vertical thumb for a list whose owner keeps the scroll offset and overflow. */
public final class ScrollBar extends Widget {

    private final IntSupplier scroll;
    private final IntSupplier overflow;
    private final IntConsumer scrollTo;
    private final int thumbInset;
    private final int thumbWidth;
    private final boolean track;
    private int dragOffset;
    /** Lists with their own arrow navigation leave this at zero. */
    public int keyboardStep;

    public ScrollBar(IntSupplier scroll, IntSupplier overflow, IntConsumer scrollTo, int thumbInset, int thumbWidth,
        boolean track) {
        this.scroll = scroll;
        this.overflow = overflow;
        this.scrollTo = scrollTo;
        this.thumbInset = thumbInset;
        this.thumbWidth = thumbWidth;
        this.track = track;
    }

    private Rect thumb() {
        int hidden = overflow.getAsInt();
        int size = Math.min(bounds.height, Math.max(20, bounds.height * bounds.height / (bounds.height + hidden)));
        int top = (bounds.height - size) * scroll.getAsInt() / Math.max(1, hidden);
        return new Rect(bounds.x + thumbInset, bounds.y + top, thumbWidth, size);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (track) paint.fill(bounds, Theme.WELL);
        boolean focused = input.focusVisible(this);
        paint.roundedFill(thumb(), 2, focused ? Theme.FOCUS : input.hovered(this) ? Theme.ACCENT : Theme.OUTLINE);
        if (focused) Theme.focus(paint, bounds);
    }

    @Override
    protected boolean focusable() {
        return keyboardStep > 0;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        switch (key) {
            case HOME -> scrollTo.accept(0);
            case END -> scrollTo.accept(overflow.getAsInt());
            case UP -> scrollTo.accept(scroll.getAsInt() - keyboardStep);
            case DOWN -> scrollTo.accept(scroll.getAsInt() + keyboardStep);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0) return false;
        Rect handle = thumb();
        dragOffset = handle.contains(x, y) ? y - handle.y : handle.height / 2;
        move(input, x, y);
        return true;
    }

    @Override
    protected void move(Input input, int x, int y) {
        scrollTo
            .accept((y - bounds.y - dragOffset) * overflow.getAsInt() / Math.max(1, bounds.height - thumb().height));
    }
}
