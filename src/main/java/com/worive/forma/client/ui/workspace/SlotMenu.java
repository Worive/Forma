package com.worive.forma.client.ui.workspace;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;

/** Reusable fixed slots for recalling tool settings. */
final class SlotMenu extends Widget {

    private final String title;
    private Widget footer;

    void footer(Widget extra) {
        footer = add(extra);
    }

    private final IntFunction<String> label;
    private final Button[] saves;
    private final Button[] loads;
    private final Button close;

    SlotMenu(String title, String saveHelp, String loadText, int slots, Input input, IntFunction<String> label,
        IntConsumer save, IntConsumer load, BooleanSupplier canSave) {
        this.title = title;
        this.label = label;
        saves = new Button[slots];
        loads = new Button[slots];
        close = add(new Button("", Icon.CLOSE, input::closePopup));
        close.help = "Close " + title.toLowerCase(java.util.Locale.ROOT);
        close.quiet = true;
        for (int i = 0; i < slots; i++) {
            int slot = i;
            saves[i] = add(new Button("", null, () -> save.accept(slot)));
            saves[i].label = () -> label.apply(slot)
                .isEmpty() ? "Save" : "Replace";
            saves[i].enabled = canSave;
            saves[i].centerLabel = true;
            saves[i].help = saveHelp + " in slot " + (slot + 1);
            loads[i] = add(new Button(loadText, null, () -> {
                load.accept(slot);
                input.closePopup();
            }));
            loads[i].enabled = () -> !label.apply(slot)
                .isEmpty();
            loads[i].centerLabel = true;
        }
    }

    void layout(int width, int height) {
        int menuWidth = Math.min(350, width - 12);
        int extra = footer != null && footer.visible ? 34 : 0;
        int menuHeight = 46 + saves.length * 31 + extra;
        bounds = new Rect((width - menuWidth) / 2, (height - menuHeight) / 2, menuWidth, menuHeight);
        if (extra > 0) footer.bounds = new Rect(bounds.x + 10, bounds.bottom() - 36, menuWidth - 20, 26);
        close.bounds = new Rect(bounds.right() - 34, bounds.y + 6, 26, 24);
        for (int i = 0; i < saves.length; i++) {
            int top = bounds.y + 38 + i * 31;
            saves[i].bounds = new Rect(bounds.right() - 140, top, 62, 25);
            loads[i].bounds = new Rect(bounds.right() - 72, top, 60, 25);
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        paint.text(title, bounds.x + 12, bounds.y + 12, Theme.TEXT, true);
        for (int i = 0; i < saves.length; i++) {
            Rect save = saves[i].bounds;
            String item = label.apply(i);
            paint.label(
                (i + 1) + " · " + (item.isEmpty() ? "Empty" : item),
                new Rect(bounds.x + 12, save.y, save.x - bounds.x - 20, save.height),
                item.isEmpty() ? Theme.MUTED : Theme.TEXT,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
        }
    }
}
