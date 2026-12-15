package com.worive.forma.client.render;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FaceColorTest {

    @Test
    public void picksAnExistingShadeIgnoringCutouts() {
        int[] pixels = { 0xFF221100, 0xFFBB8855, 0xFFFFEE66, 0x00FFFFFF, 0x00FFFFFF };
        assertEquals(0xFFBB8855, FaceColor.sample(pixels, 0xFFFFFF, 0));
    }

    @Test
    public void appliesTheBlockTintAndFallsBackForEmptyFaces() {
        assertEquals(0xFF804020, FaceColor.sample(new int[] { 0xFF808080 }, 0xFF8040, 0));
        assertEquals(0xFF123456, FaceColor.sample(new int[] { 0x00FFFFFF }, 0xFFFFFF, 0xFF123456));
    }
}
