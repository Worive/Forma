package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.Cuboid;

final class SelectionList extends Widget {

    static final int ROW = 28;
    private static final int MENU_WIDTH = 200;
    private final EditorState state;
    private final NumberFormat numbers;
    private final Widget menu = Workspace.popup();
    private Input menuInput;
    private int menuRow;
    private int first;
    private int focusedRow;
    private int pressedRow = -1;
    private boolean pressedRemove;
    private int previousActive = -1;

    SelectionList(EditorState state, NumberFormat numbers, Workspace.Host host, Toasts toasts) {
        this.state = state;
        this.numbers = numbers;
        menuItem("Frame", Icon.FRAME, () -> host.frameBox(menuBox()));
        menuItem("Duplicate", Icon.COPY, () -> {
            if (!state.selection.duplicate(menuRow)) {
                toasts.push(
                    Toasts.Kind.WARNING,
                    "Cannot duplicate here. Another selection occupies that space.",
                    null,
                    null);
            }
        });
        menu.add(new Widget() {

            @Override
            protected void draw(Paint paint, Input input) {
                paint.fill(new Rect(bounds.x + 4, bounds.y + bounds.height / 2, bounds.width - 8, 1), Theme.LINE);
            }
        });
        menuItem("Remove part", Icon.CLOSE, () -> state.selection.remove(menuRow)).danger = true;
    }

    private Button menuItem(String label, Icon icon, Runnable run) {
        Button item = menu.add(new Button(label, icon, () -> {
            menuInput.closePopup();
            run.run();
        }));
        item.quiet = true;
        item.iconPixels = 20;
        return item;
    }

    private Cuboid menuBox() {
        return state.selection.partBounds(menuRow);
    }

    private void openMenu(Input input, int row, int x, int y) {
        menuInput = input;
        menuRow = row;
        int height = 8;
        for (Widget item : menu.childrenView()) height += item instanceof Button ? 27 : 9;
        Rect area = input.screen();
        int left = Math.max(area.x, Math.min(x, area.right() - MENU_WIDTH));
        int top = Math.max(area.y, Math.min(y, area.bottom() - height));
        menu.bounds = new Rect(left, top, MENU_WIDTH, height);
        int itemY = top + 4;
        for (Widget item : menu.childrenView()) {
            int itemHeight = item instanceof Button ? 27 : 9;
            item.bounds = new Rect(left + 4, itemY, MENU_WIDTH - 8, itemHeight);
            itemY += itemHeight;
        }
        input.openPopup(menu);
    }

    void layout(Rect area) {
        int previousRows = visibleRows();
        int rows = Math.min(count(), area.height / ROW);
        bounds = new Rect(area.x, area.y, area.width, rows * ROW);
        int active = state.selection.activeIndex();
        if (active != previousActive) focusedRow = Math.max(0, active);
        if (active != previousActive || rows != previousRows) reveal(focusedRow);
        previousActive = active;
        focusedRow = Math.min(focusedRow, Math.max(0, count() - 1));
        scrollTo(first);
    }

    private int count() {
        return state.selection.parts()
            .size();
    }

    private int visibleRows() {
        return bounds.height / ROW;
    }

    private int scrollLimit() {
        return Math.max(0, count() - visibleRows());
    }

    private void scrollTo(int row) {
        first = Math.max(0, Math.min(scrollLimit(), row));
    }

    private void reveal(int row) {
        scrollTo(Math.min(row, Math.max(first, row - visibleRows() + 1)));
    }

    private Rect rowArea(int row) {
        return new Rect(bounds.x, bounds.y + (row - first) * ROW, bounds.width - (scrollLimit() > 0 ? 8 : 0), ROW - 2);
    }

    private Rect removeArea(Rect row) {
        return new Rect(row.right() - 22, row.y + 2, 20, 22);
    }

    private int rowAt(int x, int y) {
        if (!bounds.contains(x, y)) return -1;
        int row = first + (y - bounds.y) / ROW;
        return row < count() && row < first + visibleRows() && rowArea(row).contains(x, y) ? row : -1;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        for (int row = first; row < count() && row < first + visibleRows(); row++) {
            Rect area = rowArea(row);
            Rect remove = removeArea(area);
            boolean active = row == state.selection.activeIndex();
            boolean focused = row == focusedRow && input.focused(this);
            boolean hovered = input.hovered(this, area);
            boolean removeHovered = input.hovered(this, remove);
            if (active || hovered && !removeHovered) {
                paint.roundedFill(area, Theme.CORNER, active ? Theme.ACTIVE : Theme.HOVER);
            }
            if (focused) Theme.focus(paint, area);
            Cuboid box = state.selection.partBounds(row);
            if (active) Icon.CHECK.draw(paint, area.x + 6, area.y + 6, 14, Theme.ACCENT);
            else paint.fill(new Rect(area.x + 11, area.y + 12, 4, 2), Theme.MUTED);
            String dimensions = box.dimensions();
            int dimensionsWidth = Math.min(paint.monoWidth(dimensions), Math.max(0, remove.x - area.x - 92));
            int dimensionsX = remove.x - dimensionsWidth - 6;
            paint.label(
                "Region " + (row + 1),
                new Rect(area.x + 26, area.y, dimensionsX - area.x - 31, area.height),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            paint.label(
                dimensions,
                new Rect(dimensionsX, area.y, dimensionsWidth, area.height),
                Theme.MUTED,
                Face.MONO,
                Align.RIGHT);
            if (removeHovered) paint.roundedFill(remove, Theme.CORNER, Theme.HOVER);
            Icon.CLOSE.draw(paint, remove.x + 2, remove.y + 3, removeHovered ? Theme.TEXT : Theme.MUTED);
        }
        if (scrollLimit() > 0) {
            int track = Math.min(bounds.height, visibleRows() * ROW - 2);
            int thumb = Math.max(8, track * visibleRows() / count());
            int x = bounds.right() - 4;
            paint.fill(new Rect(x, bounds.y, 4, track), Theme.WELL);
            paint.fill(new Rect(x, bounds.y + (track - thumb) * first / scrollLimit(), 4, thumb), Theme.MUTED);
        }
    }

    private String blockCount(int row) {
        long volume = state.selection.parts()
            .get(row)
            .stream()
            .mapToLong(Cuboid::volume)
            .sum();
        return numbers.format(volume) + (volume == 1 ? " block" : " blocks");
    }

    @Override
    protected boolean focusable() {
        return count() > 0;
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button == 1) {
            int row = rowAt(x, y);
            if (row < 0) return false;
            focusedRow = row;
            openMenu(input, row, x, y);
            return true;
        }
        if (button != 0) return false;
        pressedRow = rowAt(x, y);
        if (pressedRow < 0) return false;
        focusedRow = pressedRow;
        pressedRemove = removeArea(rowArea(pressedRow)).contains(x, y);
        return true;
    }

    @Override
    protected void up(Input input, int x, int y) {
        int row = rowAt(x, y);
        if (row >= 0 && row == pressedRow && pressedRemove == removeArea(rowArea(row)).contains(x, y)) {
            if (pressedRemove) state.selection.remove(row);
            else {
                activate(row);
                input.focus(null);
            }
        }
        cancelCapture();
    }

    @Override
    protected void cancelCapture() {
        pressedRow = -1;
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        int previous = first;
        scrollTo(first - steps);
        return first != previous;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        if (count() == 0) return false;
        switch (key) {
            case UP -> focusedRow = Math.max(0, focusedRow - 1);
            case DOWN -> focusedRow = Math.min(count() - 1, focusedRow + 1);
            case HOME -> focusedRow = 0;
            case END -> focusedRow = count() - 1;
            case ENTER, SPACE -> activate(focusedRow);
            case DELETE -> {
                state.selection.remove(focusedRow);
                focusedRow = Math.min(focusedRow, count() - 1);
            }
            default -> {
                return false;
            }
        }
        reveal(Math.max(0, focusedRow));
        return true;
    }

    private void activate(int row) {
        state.cancelCorner();
        state.selection.activate(row);
    }

    @Override
    public String tooltip(int x, int y) {
        int row = rowAt(x, y);
        if (row < 0) return "";
        Cuboid box = state.selection.partBounds(row);
        String action = removeArea(rowArea(row)).contains(x, y) ? "Remove selection" : "Edit selection";
        return action + " · " + box.dimensions() + " · " + blockCount(row) + " · A " + box.min + " · B " + box.max;
    }
}
