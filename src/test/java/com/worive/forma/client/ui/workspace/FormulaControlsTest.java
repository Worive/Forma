package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FormulaControlsTest {

    @Test
    public void replacingOneValuePreservesFormattingAndTracksChangingOffsets() {
        FormulaControls c = new FormulaControls();
        assertEquals(2, c.update("span = 8; step=2; x = span * step"));
        c.change(0, 120);
        assertEquals("span = 120; step=5; x = span * step", c.change(1, 5));
        assertEquals(0, c.update("type=4; data=0; 1"));
        assertEquals(0, c.update("width=2.5; 1"));
        assertEquals(0, c.update("x==0"));
        assertEquals(1, c.update("width=3; width=4; 1"));
    }
}
