package com.worive.forma.client.ui.workspace;

import java.util.HashMap;
import java.util.Map;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;

/** Record label commands before font measurement and ellipsis. */
final class LabelPaint implements Paint {

    final Map<String, Rect> labels = new HashMap<>();

    @Override
    public boolean label(String text, Rect bounds, int color, Face face, Align align) {
        labels.put(text, bounds);
        return true;
    }

    public int width(String text, boolean strong) {
        return text.length() * 6;
    }

    public void fill(Rect area, int color) {}

    public void text(String text, int x, int y, int color, boolean strong) {}

    public void image(Object handle, Rect area) {}

    public void icon(int[][] paths, Rect area, int color) {}

    public void icon(String asset, Rect area, int color) {}

    public void line(int x0, int y0, int x1, int y1, int color) {}

    public void triangle(int x0, int y0, int x1, int y1, int x2, int y2, int color) {}

    public void pushClip(Rect area) {}

    public void popClip() {}
}
