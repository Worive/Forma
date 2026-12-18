package com.worive.forma.client.ui.widget;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;

public class Button extends Widget {

    private static final int ICON_GAP = 6;

    private final Runnable action;
    public Supplier<String> label;
    public Supplier<Object> image = () -> null;
    public Supplier<String> keycap = () -> "";
    public BooleanSupplier active = () -> false;
    public BooleanSupplier enabled = () -> true;
    public Icon icon;
    public boolean arrow;
    public boolean checkbox;
    public boolean quiet;
    public boolean centerLabel;
    public boolean tool;
    public Face face = Face.BODY;
    public boolean primary;
    public BooleanSupplier invalid = () -> false;
    public boolean danger;
    public int markerColor;
    public int iconColor;
    public int iconPixels;
    public int selectedColor = Theme.ACCENT;
    public int padding = 9;
    public String help = "";
    /** Explains why a disabled button cannot run; shown instead of the help text. */
    public Supplier<String> disabledHelp = () -> "";
    private boolean pressed;
    private String clippedLabel = "";

    public Button(String label, Icon icon, Runnable action) {
        this.label = () -> label;
        this.icon = icon;
        this.action = action;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        boolean hovered = input.hovered(this);
        boolean selected = active.getAsBoolean();
        boolean usable = enabled.getAsBoolean();
        boolean focused = input.focusVisible(this);
        clippedLabel = "";
        String key = keycap.get();
        int keyWidth = key.isEmpty() ? 0 : paint.measure(key, Face.KEYCAP) + 10;
        if (keyWidth + 18 > bounds.width) keyWidth = 0;
        int keyX = bounds.right() - keyWidth - 6;
        if (checkbox) {
            int color = usable ? Theme.TEXT : Theme.DISABLED;
            drawCheckbox(paint, hovered && usable, selected, focused, color, keyWidth);
            if (keyWidth > 0) drawKeycap(paint, key, keyX, keyWidth, color, false);
            return;
        }
        boolean solid = usable && primary;
        int radius = Theme.CORNER;
        int background = usable && pressed ? Theme.PRESSED : usable && hovered ? Theme.HOVER : Theme.CONTROL;
        boolean blocked = !usable && invalid.getAsBoolean();
        if (blocked) {
            Theme.surface(paint, bounds, Theme.DANGER, Theme.DANGER_BORDER);
        } else if (solid) {
            paint.roundedFill(
                bounds,
                radius,
                pressed ? Theme.ACCENT_PRESSED : hovered ? Theme.ACCENT_HOVER : Theme.PRIMARY);
        } else if (danger && usable) {
            Theme.surface(paint, bounds, pressed || hovered ? Theme.DANGER_HOVER : Theme.DANGER, Theme.DANGER_BORDER);
        } else if (selected && usable) {
            int fill = pressed || hovered ? background : Theme.tint(selectedColor);
            if (tool) {
                paint.roundedFill(bounds, radius, fill);
                paint.fill(new Rect(bounds.x, bounds.y + 2, 3, bounds.height - 4), selectedColor);
            } else {
                Theme.surface(paint, bounds, fill, selectedColor);
            }
        } else if (arrow && !hovered && !pressed) {
            Theme.surface(paint, bounds, radius, Theme.WELL, Theme.LINE);
        } else if (selected || !quiet || usable && hovered) {
            paint.roundedFill(bounds, radius, background);
        }
        if (focused) Theme.focus(paint, bounds, radius, solid ? Theme.ON_ACCENT : Theme.FOCUS);
        if (markerColor != 0) {
            paint.roundedFill(new Rect(bounds.x + 10, bounds.y + (bounds.height - 8) / 2, 8, 8), 4, markerColor);
        }

        int color = blocked ? Theme.INVALID
            : !usable ? Theme.DISABLED
                : solid ? Theme.ON_ACCENT : selected || !tool || hovered ? Theme.TEXT : Theme.MUTED;
        String caption = label.get();
        Object imageHandle = image.get();
        int iconSize = imageHandle != null ? 20 : icon == null ? 0 : iconPixels > 0 ? iconPixels : icon.size();
        boolean inlineKey = keyWidth > 0 && centerLabel && iconSize == 0 && !arrow && !caption.isEmpty();
        int centerInset = arrow ? Math.max(padding, 22) : Math.min(padding, 6);
        int right = (centerLabel ? centerInset : arrow ? 22 : Math.min(padding, 6)) + (keyWidth > 0 ? keyWidth + 5 : 0);
        int iconX = bounds.x + (imageHandle != null ? 7 : Math.min(padding, 8));
        if (caption.isEmpty()) {
            iconX = bounds.x + (bounds.width - iconSize) / 2;
        } else if (centerLabel && iconSize > 0) {
            int space = Math.max(0, bounds.width - 6 - right);
            int groupWidth = Math.min(space, iconSize + ICON_GAP + paint.measure(caption, primary ? Face.TITLE : face));
            iconX = bounds.x + 6 + (space - groupWidth) / 2;
        }
        int iconY = bounds.y + (bounds.height - iconSize) / 2;
        if (tool && !caption.isEmpty()) iconY--;
        if (imageHandle != null) {
            paint.image(imageHandle, new Rect(iconX, iconY, iconSize, iconSize));
        } else if (icon != null) {
            // The glyph is centered on its slot, so labels line up across mixed icon sizes. A padded 20px asset
            // overhangs a 15px slot equally on both sides, leaving its visible 15px glyph in the slot.
            int inset = (iconSize - icon.size()) / 2;
            icon.draw(
                paint,
                iconX + inset,
                iconY + inset,
                solid ? Theme.ON_ACCENT : selected && usable ? selectedColor : iconColor == 0 ? color : iconColor);
        }
        if (!caption.isEmpty()) {
            int left = iconSize > 0 ? iconX - bounds.x + iconSize + ICON_GAP : centerLabel ? centerInset : padding;
            if (inlineKey) {
                int captionWidth = Math
                    .min(bounds.width - keyWidth - 17, paint.measure(caption, primary ? Face.TITLE : face));
                left = (bounds.width - captionWidth - keyWidth - 5) / 2;
                keyX = bounds.x + left + captionWidth + 5;
                right = bounds.width - left - captionWidth;
            }
            drawLabel(paint, caption, left, right, color, centerLabel && iconSize == 0 ? Align.CENTER : Align.LEFT);
        }
        if (arrow) Icon.CHEVRON
            .draw(paint, bounds.right() - 17, bounds.y + (bounds.height - Icon.CHEVRON.size()) / 2, Theme.MUTED);
        if (keyWidth > 0) drawKeycap(paint, key, keyX, keyWidth, color, solid && !inlineKey);
    }

    private void drawKeycap(Paint paint, String key, int x, int width, int color, boolean solid) {
        Rect area = new Rect(x, bounds.y + (bounds.height - 17) / 2, width, 17);
        Theme.surface(paint, area, 4, solid ? Theme.ACCENT_HOVER : Theme.WELL, solid ? Theme.ACCENT_HOVER : Theme.LINE);
        paint.label(key, area, color, Face.KEYCAP, Align.CENTER);
    }

    private void drawLabel(Paint paint, String caption, int left, int right, int color, Align align) {
        Rect area = new Rect(bounds.x + left, bounds.y + 2, bounds.width - left - right, bounds.height - 4);
        if (!paint.label(caption, area, color, primary ? Face.TITLE : face, align)) clippedLabel = caption;
    }

    private void drawCheckbox(Paint paint, boolean hovered, boolean checked, boolean focused, int color, int keyWidth) {
        int size = 14;
        // Checkable menu items share the icon column and hover target of the other commands.
        boolean menu = iconPixels > 0;
        if (menu && hovered) paint.roundedFill(bounds, Theme.CORNER, pressed ? Theme.PRESSED : Theme.HOVER);
        int inset = menu ? 8 + (iconPixels - size) / 2 : 1;
        Rect box = new Rect(bounds.x + inset, bounds.y + (bounds.height - size) / 2, size, size);
        int background = checked ? Theme.ACCENT : !menu && (hovered || pressed) ? Theme.HOVER : Theme.WELL;
        int edge = checked ? Theme.ACTIVE_BORDER : menu && hovered ? Theme.MUTED : Theme.LINE;
        paint.roundedFill(box, 3, edge);
        paint.roundedFill(new Rect(box.x + 1, box.y + 1, size - 2, size - 2), 2, background);
        if (checked) Icon.CHECK.draw(paint, box.x + 1, box.y + 1, size - 2, Theme.WELL);
        if (focused) Theme.focus(paint, bounds);
        int left = menu ? 8 + iconPixels + ICON_GAP : size + 8;
        drawLabel(paint, label.get(), left, keyWidth > 0 ? keyWidth + 11 : 5, color, Align.LEFT);
    }

    @Override
    protected boolean focusable() {
        return enabled.getAsBoolean();
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        // A clicked button keeps no keyboard focus, so flight keys keep moving the camera after it runs.
        if (input.focused(this)) input.focus(null);
        pressed = button == 0 && enabled.getAsBoolean();
        return pressed;
    }

    @Override
    protected void up(Input input, int x, int y) {
        pressed = false;
        if (input.hovered(this) && enabled.getAsBoolean()) action.run();
    }

    @Override
    protected void cancelCapture() {
        pressed = false;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        return (key == UiKey.ENTER || key == UiKey.SPACE) && press();
    }

    /** Runs the action as a click would, and reports whether the button was enabled. */
    public boolean press() {
        if (!enabled.getAsBoolean()) return false;
        action.run();
        return true;
    }

    @Override
    public String tooltip(int x, int y) {
        if (!clippedLabel.isEmpty()) return clippedLabel;
        String reason = enabled.getAsBoolean() ? "" : disabledHelp.get();
        return reason.isEmpty() ? help : reason;
    }
}
