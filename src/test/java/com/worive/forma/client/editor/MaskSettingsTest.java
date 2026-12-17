package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.common.core.BlockMask;

public class MaskSettingsTest {

    @Test
    public void nearbyRulesSnapshotVariantsAndClearAlongWithSlope() {
        MaskSettings settings = new MaskSettings();
        assertNull(settings.mask());
        var brick = new EditorState.MatchEntry(new Material("Brick", "minecraft:stonebrick", 2, null));
        settings.nearby.add(brick);
        BlockMask protectedMask = settings.mask();
        assertTrue(
            protectedMask.proximity()
                .avoid());
        assertEquals(
            2,
            protectedMask.proximity()
                .radius());
        assertEquals("Avoid (2) Brick", settings.label());
        brick.anyMetadata = true;
        settings.avoid = false;
        settings.radius = 3;
        settings.slope = BlockMask.Slope.FLAT;
        assertFalse(
            protectedMask.proximity()
                .entries()
                .get(0)
                .anyMetadata());
        assertTrue(
            settings.mask()
                .proximity()
                .entries()
                .get(0)
                .anyMetadata());
        assertEquals("Flat · Near (3) Brick", settings.label());
        settings.nearby.clear();
        assertEquals(
            BlockMask.Slope.FLAT,
            settings.mask()
                .slope());
        settings.clear();
        assertNull(settings.mask());
        assertTrue(settings.avoid);
        assertEquals(2, settings.radius);
    }
}
