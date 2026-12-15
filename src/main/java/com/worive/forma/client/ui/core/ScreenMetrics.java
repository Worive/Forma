package com.worive.forma.client.ui.core;

/** Converts the top-left logical layout and the bottom-left framebuffer to each other. */
public final class ScreenMetrics {

    public final int pixelsWide;
    public final int pixelsHigh;
    public final int width;
    public final int height;

    public ScreenMetrics(int pixelsWide, int pixelsHigh, double scale) {
        this.pixelsWide = Math.max(1, pixelsWide);
        this.pixelsHigh = Math.max(1, pixelsHigh);
        width = Math.max(1, (int) (pixelsWide / scale));
        height = Math.max(1, (int) (pixelsHigh / scale));
    }

    public int logicalX(int pixelX) {
        return (int) Math.floor((pixelX + 0.5) * width / pixelsWide);
    }

    public int logicalY(int pixelY) {
        return (int) Math.floor((pixelsHigh - pixelY - 0.5) * height / pixelsHigh);
    }

    public Rect framebuffer(Rect ui) {
        int left = pixelEdge(ui.x, pixelsWide, width);
        int right = pixelEdge(ui.right(), pixelsWide, width);
        int bottom = pixelsHigh - pixelEdge(ui.bottom(), pixelsHigh, height);
        int top = pixelsHigh - pixelEdge(ui.y, pixelsHigh, height);
        return new Rect(left, bottom, right - left, top - bottom);
    }

    private static int pixelEdge(int edge, int pixels, int units) {
        return (int) Math.ceil((double) edge * pixels / units - 0.5);
    }
}
