package com.worive.forma.client.ui.widget;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;

public final class Theme {

    public static final int CHROME = 0xFF1B1B1C;
    public static final int PANEL = 0xFF212122;
    public static final int WELL = 0xFF151516;
    public static final int CONTROL = 0xFF303032;
    public static final int HOVER = 0xFF3B3B3E;
    public static final int PRESSED = 0xFF47474B;
    public static int LINE = 0xFF4B4B4F;
    public static boolean highContrast;

    public static final int WORLD = 0xFFC0AAFF;
    public static final int SECTION = 0xFF29292B;

    /** Opaque tool background, one part category color to five parts panel. */
    public static int tint(int color) {
        int red = ((color >> 16 & 255) + 5 * (PANEL >> 16 & 255)) / 6;
        int green = ((color >> 8 & 255) + 5 * (PANEL >> 8 & 255)) / 6;
        int blue = ((color & 255) + 5 * (PANEL & 255)) / 6;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    public static void contrast(boolean high) {
        highContrast = high;
        LINE = high ? 0xFFABABAF : 0xFF4B4B4F;
        MUTED = high ? 0xFFE4E4E6 : 0xFFBABABD;
        TEXT = high ? 0xFFFFFFFF : 0xFFEDEDEF;
        FOCUS = high ? 0xFFFFDB66 : ACCENT;
    }

    public static final int OUTLINE = 0xFF808084;
    public static int TEXT = 0xFFEDEDEF;
    public static int MUTED = 0xFFBABABD;
    public static final int DISABLED = 0xFFA3A3A8;
    public static final int ACCENT = 0xFF89B7FF;
    public static final int PRIMARY = 0xFF315FA6;
    public static final int ON_ACCENT = 0xFFFFFFFF;
    public static final int ACCENT_HOVER = 0xFF3869B5;
    public static final int ACCENT_PRESSED = 0xFF264E8D;
    public static final int ACTIVE = 0xFF2A374B;
    public static final int DANGER = 0xFF7F1D1D;
    public static final int DANGER_HOVER = 0xFF991B1B;
    public static final int DANGER_BORDER = 0xFFDC2626;
    public static final int PROGRESS_BORDER = 0xFF355585;
    public static final int INVALID = 0xFFFF887F;
    public static final int PREVIEW = 0xFFFFB866;
    public static final int READY = 0xFF64E1B7;
    public static final int ACTIVE_BORDER = ACCENT;
    public static int FOCUS = ACCENT;
    public static final int CORNER = 2;
    public static final int ISLAND_CORNER = 4;

    public static final int CONTROL_HEIGHT = 28;
    public static final int ACTION_HEIGHT = 32;
    public static final int INSET = 12;
    public static final int GAP = 4;

    public static void row(Button[] buttons, Rect area, int y, int label, boolean visible) {
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].visible = visible;
            buttons[i].bounds = property(area, y, label, i, buttons.length);
        }
    }

    public static Rect property(Rect area, int y, int label, int column, int count) {
        return cell(area.x + label, y, area.width - label, CONTROL_HEIGHT, GAP, column, count);
    }

    /** Distribute rounding across the row so the final cell ends at the right edge. */
    public static Rect cell(int x, int y, int width, int height, int gap, int column, int count) {
        int span = width + gap;
        int left = span * column / count;
        return new Rect(x + left, y, span * (column + 1) / count - left - gap, height);
    }

    public static void focus(Paint paint, Rect bounds) {
        focus(paint, bounds, CORNER, FOCUS);
    }

    public static void focus(Paint paint, Rect bounds, int radius, int color) {
        paint.roundedStroke(
            new Rect(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2),
            radius - 1,
            color);
    }

    public static void surface(Paint paint, Rect bounds, int color, int edge) {
        surface(paint, bounds, CORNER, color, edge);
    }

    public static void surface(Paint paint, Rect bounds, int radius, int color, int edge) {
        paint.roundedFill(bounds, radius, edge);
        paint.roundedFill(new Rect(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2), radius - 1, color);
    }

    public static void island(Paint paint, Rect bounds, int radius) {
        surface(paint, bounds, radius, PANEL, LINE);
    }

    private Theme() {}
}
