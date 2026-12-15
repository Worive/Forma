package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

import com.worive.forma.client.viewport.ReferenceMarkers.Kind;
import com.worive.forma.client.viewport.ReferenceMarkers.Pin;

public class ReferenceMarkersTest {

    @Test
    public void onlyTheClosestMarkerUnderThePointerHasAName() {
        List<Pin> gradient = List.of(new Pin(Kind.START, 100, 50), new Pin(Kind.END, 116, 50));
        assertEquals("", ReferenceMarkers.tooltip(gradient, 100, 61));
        assertEquals("Gradient start", ReferenceMarkers.tooltip(gradient, 107, 50));
        assertEquals("Gradient end", ReferenceMarkers.tooltip(gradient, 109, 50));
    }

    @Test
    public void sharedReferencesHaveOneTooltip() {
        List<Pin> shared = List.of(new Pin(Kind.MIRROR, 70, 50), new Pin(Kind.END, 70, 50));
        assertEquals("Mirror center · Gradient end", ReferenceMarkers.tooltip(shared, 70, 50));
        assertEquals("", ReferenceMarkers.tooltip(shared, 50, 50));
    }

    @Test
    public void pivotHoverDoesNotExtendAlongTransformArms() {
        List<Pin> axis = List.of(new Pin(Kind.AXIS, 80, 80));
        assertEquals("Rotation axis", ReferenceMarkers.tooltip(axis, 92, 80));
        assertEquals("", ReferenceMarkers.tooltip(axis, 110, 80));
    }
}
