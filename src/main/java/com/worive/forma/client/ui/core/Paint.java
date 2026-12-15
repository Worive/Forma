package com.worive.forma.client.ui.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Ordered drawing commands. Image handles are opaque to the toolkit. */
public interface Paint {

    int LABEL_HEIGHT = 18;

    enum Face {
        BODY,
        TITLE,
        TOOL_TITLE,
        DIALOG_TITLE,
        SMALL,
        MONO,
        BRAND,
        KEYCAP
    }

    enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    void fill(Rect bounds, int color);

    void text(String text, int x, int y, int color, boolean strong);

    int width(String text, boolean strong);

    /** Draws a compact label. */
    default void smallText(String text, int x, int y, int color) {
        text(text, x, y, color, false);
    }

    /** Measures text drawn by smallText in logical pixels. */
    default int smallWidth(String text) {
        return width(text, false);
    }

    default void monoText(String text, int x, int y, int color) {
        smallText(text, x, y, color);
    }

    default int monoWidth(String text) {
        return smallWidth(text);
    }

    default int measure(String value, Face face) {
        return switch (face) {
            case BODY -> width(value, false);
            case TITLE, TOOL_TITLE, DIALOG_TITLE, BRAND -> width(value, true);
            case SMALL -> smallWidth(value);
            case MONO, KEYCAP -> monoWidth(value);
        };
    }

    /** Fits a single line within its content box and reports whether the full label fit. */
    default boolean label(String value, Rect bounds, int color, Face face, Align align) {
        String shown = ellipsize(value, bounds.width, text -> measure(text, face));
        if (!shown.isEmpty() && bounds.height > 0) {
            pushClip(bounds);
            drawLabelIn(shown, bounds, color, face, align);
            popClip();
        }
        return shown.equals(value);
    }

    default void drawLabelIn(String value, Rect bounds, int color, Face face, Align align) {
        int width = measure(value, face);
        int x = switch (align) {
            case LEFT -> bounds.x;
            case CENTER -> bounds.x + (bounds.width - width) / 2;
            case RIGHT -> bounds.right() - width;
        };
        int y = bounds.y + (bounds.height - LABEL_HEIGHT) / 2;
        switch (face) {
            case BODY -> text(value, x, y, color, false);
            case TITLE, TOOL_TITLE, DIALOG_TITLE, BRAND -> text(value, x, y, color, true);
            case SMALL -> smallText(value, x, y + 2, color);
            case MONO, KEYCAP -> monoText(value, x, y + 2, color);
        }
    }

    /** Full-color, nearest-neighbor artwork from the bundled icon directory. */
    record PixelArt(String asset) {}

    void image(Object handle, Rect bounds);

    /** Representative color of the material's top face, or neutral gray for an unknown material. */
    default int materialColor(Object handle) {
        return 0xFF808084;
    }

    default void materialFace(Object handle, Rect bounds) {
        fill(bounds, materialColor(handle));
    }

    /** Draws reusable line art defined on a 16-unit coordinate grid. */
    void icon(int[][] paths, Rect bounds, int color);

    /** Draws a bundled, tintable icon at logical coordinates. */
    void icon(String asset, Rect bounds, int color);

    void line(int x0, int y0, int x1, int y1, int color);

    void triangle(int x0, int y0, int x1, int y1, int x2, int y2, int color);

    void pushClip(Rect bounds);

    void popClip();

    default void roundedFill(Rect bounds, int radius, int color) {
        if (bounds.width <= 0 || bounds.height <= 0) return;
        int corner = Math.min(radius, Math.min(bounds.width, bounds.height) / 2);
        fill(new Rect(bounds.x, bounds.y + corner, bounds.width, bounds.height - 2 * corner), color);
        for (int row = 0; row < corner; row++) {
            double distance = corner - row - 0.5;
            int inset = (int) Math.round(corner - Math.sqrt(corner * corner - distance * distance));
            fill(new Rect(bounds.x + inset, bounds.y + row, bounds.width - 2 * inset, 1), color);
            fill(new Rect(bounds.x + inset, bounds.bottom() - row - 1, bounds.width - 2 * inset, 1), color);
        }
    }

    default void border(Rect bounds, int color) {
        fill(new Rect(bounds.x, bounds.y, bounds.width, 1), color);
        fill(new Rect(bounds.x, bounds.bottom() - 1, bounds.width, 1), color);
        fill(new Rect(bounds.x, bounds.y, 1, bounds.height), color);
        fill(new Rect(bounds.right() - 1, bounds.y, 1, bounds.height), color);
    }

    default void roundedStroke(Rect bounds, int radius, int color) {
        border(bounds, color);
    }

    static String ellipsize(String value, int maxWidth, ToIntFunction<String> measure) {
        if (maxWidth <= 0 || value.isEmpty()) return "";
        if (measure.applyAsInt(value) <= maxWidth) return value;
        if (measure.applyAsInt("…") > maxWidth) return "";
        int end = value.length();
        while (end > 0) {
            end = value.offsetByCodePoints(end, -1);
            String shortened = value.substring(0, end) + "…";
            if (measure.applyAsInt(shortened) <= maxWidth) return shortened;
        }
        return "…";
    }

    /** Breaks text at spaces into at most {@code maxLines} lines; the last line is ellipsized if text remains. */
    static List<String> wrap(String value, int maxWidth, int maxLines, ToIntFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        String rest = value.strip();
        while (!rest.isEmpty() && lines.size() < maxLines) {
            if (lines.size() == maxLines - 1 || measure.applyAsInt(rest) <= maxWidth) {
                lines.add(ellipsize(rest, maxWidth, measure));
                break;
            }
            int end = rest.indexOf(' ');
            if (end < 0) end = rest.length();
            for (int next; (next = rest.indexOf(' ', end + 1)) > 0
                && measure.applyAsInt(rest.substring(0, next)) <= maxWidth;) end = next;
            lines.add(ellipsize(rest.substring(0, end), maxWidth, measure));
            rest = rest.substring(end)
                .strip();
        }
        return lines;
    }

    default void fit(String value, Rect bounds, int color, boolean strong) {
        if (bounds.width <= 0 || bounds.height <= 0) return;
        pushClip(bounds);
        String shown = ellipsize(value, bounds.width, text -> width(text, strong));
        text(shown, bounds.x, bounds.y, color, strong);
        popClip();
    }

    default void fitMono(String value, Rect bounds, int color) {
        if (bounds.width <= 0 || bounds.height <= 0) return;
        pushClip(bounds);
        monoText(ellipsize(value, bounds.width, this::monoWidth), bounds.x, bounds.y + 2, color);
        popClip();
    }
}
