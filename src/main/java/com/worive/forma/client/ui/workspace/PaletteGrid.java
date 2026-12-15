package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.worive.forma.client.editor.Material;
import com.worive.forma.client.ui.core.Drag;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Theme;

final class PaletteGrid extends Widget {

    private static final int CELL = 46;
    private static final int GAP = 4;
    private final List<Material> all;
    private final Supplier<Material> current;
    private final Consumer<Material> onSelect;
    Predicate<Material> available = material -> true;
    /** A fully legible detail row makes the tooltip redundant. */
    Material detailed;
    boolean colorTiles;
    boolean previewKeyboard = true;
    private List<Material> results;
    private int scroll;
    private int keyboardIndex;

    Material candidate() {
        return results.isEmpty() ? null : results.get(keyboardIndex);
    }

    Material at(int x, int y) {
        int index = indexAt(x, y);
        return index < 0 || dragOffset >= 0 ? null : results.get(index);
    }

    private int dragOffset = -1;
    private int pressed = -1;

    PaletteGrid(List<Material> all, Supplier<Material> current, Consumer<Material> onSelect) {
        this.all = all;
        this.current = current;
        this.onSelect = onSelect;
        results = all;
    }

    void filter(String query) {
        String[] words = query.toLowerCase(Locale.ROOT)
            .trim()
            .split("\\s+");
        results = new ArrayList<>();
        for (Material material : all) {
            if (available.test(material) && material.matches(words)) results.add(material);
        }
        scroll = 0;
        keyboardIndex = 0;
    }

    void ranked(List<Material> matches) {
        if (results.equals(matches)) return;
        results = matches;
        scroll = keyboardIndex = 0;
    }

    int count() {
        return results.size();
    }

    private int columns() {
        return Math.max(1, (bounds.width - 9 + GAP) / CELL);
    }

    private int contentHeight() {
        return ((results.size() + columns() - 1) / columns()) * CELL;
    }

    private int scrollLimit() {
        return Math.max(0, contentHeight() - bounds.height);
    }

    private void scrollTo(int value) {
        scroll = Math.max(0, Math.min(scrollLimit(), value));
    }

    private Rect cell(int index) {
        return new Rect(
            bounds.x + index % columns() * CELL,
            bounds.y + index / columns() * CELL - scroll,
            CELL - GAP,
            CELL - GAP);
    }

    private Rect thumb() {
        int length = Math.max(20, bounds.height * bounds.height / Math.max(1, contentHeight()));
        int top = scrollLimit() == 0 ? 0 : (bounds.height - length) * scroll / scrollLimit();
        return new Rect(bounds.right() - 5, bounds.y + top, 4, Math.min(bounds.height, length));
    }

    private int indexAt(int x, int y) {
        if (!bounds.contains(x, y) || x >= bounds.x + columns() * CELL) return -1;
        int index = (y - bounds.y + scroll) / CELL * columns() + (x - bounds.x) / CELL;
        return index < results.size() && cell(index).contains(x, y) ? index : -1;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        scrollTo(scroll);
        if (results.isEmpty()) {
            paint.fit(
                "No matching blocks",
                new Rect(bounds.x + 2, bounds.y + 12, bounds.width - 4, 18),
                Theme.MUTED,
                false);
            return;
        }
        int first = scroll / CELL * columns();
        int last = Math.min(results.size(), first + (bounds.height / CELL + 2) * columns());
        for (int index = first; index < last; index++) {
            Rect tile = cell(index);
            Material material = results.get(index);
            boolean selected = current.get() != null && material.block()
                .equals(
                    current.get()
                        .block());
            boolean focused = input.focused(this) && keyboardIndex == index;
            int fill = input.hovered(this, tile) ? Theme.HOVER : Theme.WELL;
            Theme.surface(paint, tile, fill, focused ? Theme.ACCENT : Theme.LINE);
            if (colorTiles) {
                int size = Math.min(tile.width - 4, tile.height - 10);
                paint.image(material.icon, new Rect(tile.x + (tile.width - size) / 2, tile.y + 1, size, size));
                if (material.sample != null) paint.fill(
                    new Rect(tile.x + 2, tile.bottom() - 8, tile.width - 4, 6),
                    0xff000000 | material.sample.rgb());
            } else paint.image(material.icon, new Rect(tile.x + 3, tile.y + 3, 36, 36));
            if (focused) Theme.focus(paint, tile);
            if (selected) {
                paint.fill(new Rect(tile.right() - 16, tile.y + 2, 14, 14), Theme.PRIMARY);
                com.worive.forma.client.ui.widget.Icon.CHECK
                    .draw(paint, tile.right() - 16, tile.y + 2, 14, Theme.ON_ACCENT);
            }
        }
        if (scrollLimit() > 0) {
            paint.fill(new Rect(bounds.right() - 5, bounds.y, 4, bounds.height), Theme.WELL);
            paint.roundedFill(thumb(), 2, Theme.DISABLED);
        }
    }

    @Override
    protected boolean focusable() {
        return !results.isEmpty();
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0) return false;
        if (x >= bounds.right() - 8 && scrollLimit() > 0) {
            Rect thumb = thumb();
            dragOffset = thumb.contains(x, y) ? y - thumb.y : thumb.height / 2;
            move(input, x, y);
            return true;
        }
        pressed = indexAt(x, y);
        return pressed >= 0;
    }

    @Override
    protected Drag dragFrom(int x, int y) {
        int index = indexAt(x, y);
        return dragOffset < 0 && index >= 0 && available.test(results.get(index))
            ? MaterialPalette.chip(results.get(index))
            : null;
    }

    @Override
    protected void move(Input input, int x, int y) {
        if (dragOffset < 0) return;
        scrollTo((y - bounds.y - dragOffset) * scrollLimit() / Math.max(1, bounds.height - thumb().height));
    }

    @Override
    protected void up(Input input, int x, int y) {
        int index = indexAt(x, y);
        if (dragOffset < 0 && index >= 0 && index == pressed) {
            keyboardIndex = index;
            onSelect.accept(results.get(index));
        }
        cancelCapture();
    }

    @Override
    protected void cancelCapture() {
        dragOffset = -1;
        pressed = -1;
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        scrollTo(scroll - steps * CELL);
        return true;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        if (results.isEmpty()) return false;
        switch (key) {
            case LEFT -> keyboardIndex--;
            case RIGHT -> keyboardIndex++;
            case UP -> keyboardIndex -= columns();
            case DOWN -> keyboardIndex += columns();
            case HOME -> keyboardIndex = 0;
            case END -> keyboardIndex = results.size() - 1;
            case ENTER, SPACE -> {
                onSelect.accept(results.get(keyboardIndex));
                return true;
            }
            default -> {
                return false;
            }
        }
        keyboardIndex = Math.max(0, Math.min(keyboardIndex, results.size() - 1));
        previewKeyboard = true;
        int row = keyboardIndex / columns() * CELL;
        if (row < scroll) scrollTo(row);
        if (row + CELL > scroll + bounds.height) scrollTo(row + CELL - bounds.height);
        return true;
    }

    @Override
    public String tooltip(int x, int y) {
        Material material = at(x, y);
        if (material == null || material == detailed) return "";
        return material.name + "  ·  " + material.identity();
    }
}
