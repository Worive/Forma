package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;

public class ViewportProjectionTest {

    @Test
    public void panelPreservesVanillaPixelScaleOnBothAxes() {
        ScreenMetrics screen = new ScreenMetrics(1440, 810, 1);
        Rect original = screen.framebuffer(new Rect(352, 66, 826, 715));
        Rect widened = screen.framebuffer(new Rect(110, 66, 1068, 715));
        assertEquals(29, original.y);
        assertEquals(352, original.x);
        assertEquals(826, original.width);
        assertEquals(original.height, widened.height);
        assertTrue(
            ViewportProjection.horizontalScale(screen, original) > ViewportProjection.horizontalScale(screen, widened));
        for (Rect panel : new Rect[] { original, widened, screen.framebuffer(new Rect(352, 66, 826, 600)) }) {
            assertEquals(screen.pixelsWide, ViewportProjection.horizontalScale(screen, panel) * panel.width, 1e-9);
            assertEquals(screen.pixelsHigh, ViewportProjection.verticalScale(screen, panel) * panel.height, 1e-9);
        }
    }

    @Test
    public void offCenterPanelKeepsWindowCoordinatesAndClampsHiddenReticle() {
        int panelStart = 352;
        int panelWidth = 826;
        double anchor = ViewportProjection.anchor(1440, panelStart, panelWidth);
        assertEquals(720, anchor, 0);
        float ndc = ViewportProjection.offset(anchor, panelStart, panelWidth);
        assertEquals(720, panelStart + (ndc + 1.0) * panelWidth / 2, 1e-5);
        assertEquals(494, ViewportProjection.anchor(1440, 210, 300), 0);
    }

    @Test
    public void fractionalScaleAgreesWithScissorAtEveryAdjacentPixel() {
        ScreenMetrics screen = new ScreenMetrics(857, 517, 1.15);
        Rect ui = new Rect(183, 64, 358, 326);
        Rect pixel = screen.framebuffer(ui);
        assertEquals(ui.x, screen.logicalX(pixel.x));
        assertTrue(ui.contains(screen.logicalX(pixel.right() - 1), screen.logicalY(pixel.y)));
        assertFalse(ui.contains(screen.logicalX(pixel.x - 1), screen.logicalY(pixel.y)));
        assertFalse(ui.contains(screen.logicalX(pixel.right()), screen.logicalY(pixel.y)));
        assertFalse(ui.contains(screen.logicalX(pixel.x), screen.logicalY(pixel.bottom())));
        assertFalse(ui.contains(screen.logicalX(pixel.x), screen.logicalY(pixel.y - 1)));
    }

    @Test
    public void framingFitsTheSelectionInTheNarrowestPanelDimension() {
        double radius = 12;
        double focalPixels = 550;
        Rect wide = new Rect(120, 40, 850, 700);
        Rect narrow = new Rect(120, 40, 300, 700);
        double distance = ViewportProjection.frameDistance(radius, narrow, focalPixels);
        double projectedRadius = focalPixels * radius / Math.sqrt(distance * distance - radius * radius);
        assertEquals(narrow.width * 0.4, projectedRadius, 1e-9);
        assertTrue(distance > ViewportProjection.frameDistance(radius, wide, focalPixels));
    }
}
