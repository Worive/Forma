package com.worive.forma.client.viewport;

import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;

public final class ViewportProjection {

    private ViewportProjection() {}

    /** Keep the vanilla pixel focal length as side panels crop the view. */
    public static double horizontalScale(ScreenMetrics screen, Rect framebufferPanel) {
        return (double) screen.pixelsWide / framebufferPanel.width;
    }

    /** Preserve the vanilla optical center until a resized panel would hide it. */
    public static double anchor(int windowExtent, int panelStart, int panelExtent) {
        double inset = Math.min(16, panelExtent / 4.0);
        return Math.max(panelStart + inset, Math.min(panelStart + panelExtent - inset, windowExtent / 2.0));
    }

    public static float offset(double anchor, int panelStart, int panelExtent) {
        return (float) (2 * (anchor - panelStart) / panelExtent - 1);
    }

    public static double verticalScale(ScreenMetrics screen, Rect framebufferPanel) {
        return (double) screen.pixelsHigh / framebufferPanel.height;
    }

    /** Distance that keeps a sphere inside the centered panel with a margin on all sides. */
    public static double frameDistance(double radius, Rect framebufferPanel, double focalPixels) {
        double halfExtent = 0.4 * Math.min(framebufferPanel.width, framebufferPanel.height);
        return radius * Math.hypot(halfExtent, focalPixels) / halfExtent;
    }
}
