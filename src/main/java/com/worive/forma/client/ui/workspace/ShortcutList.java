package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.client.ui.workspace.Workspace.Shortcut;

final class ShortcutList extends Widget {

    private static final int ROW = 27;
    private static final int INSET = 6;

    private final List<Shortcut> shortcuts;
    private int first;

    ShortcutList(List<Shortcut> shortcuts) {
        this.shortcuts = shortcuts;
    }

    void layout(Rect area) {
        bounds = area;
        scrollTo(first);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
        int right = bounds.right() - 14;
        int end = Math.min(shortcuts.size(), first + pageSize());
        for (int i = first; i < end; i++) {
            Shortcut shortcut = shortcuts.get(i);
            int y = bounds.y + INSET + (i - first) * ROW;
            int keyWidth = Math.min(paint.monoWidth(shortcut.keys()) + 12, (right - bounds.x - 12) / 2);
            int keyX = right - keyWidth;
            paint.label(
                shortcut.action(),
                new Rect(bounds.x + 10, y, keyX - bounds.x - 20, ROW),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            Theme.surface(paint, new Rect(keyX, y + 2, keyWidth, 21), 4, Theme.PANEL, Theme.LINE);
            paint.label(
                shortcut.keys(),
                new Rect(keyX + 6, y + 2, keyWidth - 12, 21),
                Theme.MUTED,
                Face.MONO,
                Align.CENTER);
        }
        if (scrollLimit() > 0) {
            int track = bounds.height - 8;
            int thumb = Math.max(12, track * pageSize() / shortcuts.size());
            int offset = (track - thumb) * first / scrollLimit();
            paint.roundedFill(new Rect(bounds.right() - 6, bounds.y + 4 + offset, 3, thumb), 1, Theme.OUTLINE);
        }
        if (input.focused(this)) Theme.focus(paint, bounds);
    }

    @Override
    protected boolean focusable() {
        return true;
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        scrollTo(first - steps * 3);
        return true;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        switch (key) {
            case UP -> scrollTo(first - 1);
            case DOWN -> scrollTo(first + 1);
            case HOME -> scrollTo(0);
            case END -> scrollTo(scrollLimit());
            default -> {
                return false;
            }
        }
        return true;
    }

    private int pageSize() {
        return Math.max(1, (bounds.height - 2 * INSET) / ROW);
    }

    private int scrollLimit() {
        return Math.max(0, shortcuts.size() - pageSize());
    }

    private void scrollTo(int row) {
        first = Math.max(0, Math.min(scrollLimit(), row));
    }

    @Override
    public String tooltip(int x, int y) {
        int offset = y - bounds.y - INSET;
        if (offset < 0 || offset / ROW >= pageSize()) return "";
        int row = first + offset / ROW;
        if (row >= shortcuts.size()) return "";
        Shortcut shortcut = shortcuts.get(row);
        return shortcut.action() + " · " + shortcut.keys();
    }
}
