package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.Cutaway;
import com.worive.forma.client.viewport.IsolatedSelection.Section;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class IsolationSectionTest {

    @Test
    public void oneLayerRebuildsOneSliceOfTwoMillionCells() {
        Cuboid box = new Cuboid(new BlockPos(-64, 0, -32), new BlockPos(63, 255, 31));
        Cutaway cut = new Cutaway();
        cut.reset(box);
        int rebuilt = 0;
        for (int x = -64; x < 64; x += 16) for (int z = -32; z < 32; z += 16) for (int y = 0; y < 256; y += 16) {
            Section s = new Section(new BlockPos(x, y, z));
            s.include(box);
            cut.layers(0);
            assertTrue(s.update(cut));
            s.compiled = s.visible;
            cut.layers(1);
            if (s.update(cut)) {
                assertEquals(240, y);
                assertFalse(s.contains(x, 255, z));
                assertTrue(s.contains(x, 254, z));
                rebuilt++;
            }
            // Reversing an unfinished drag should drop obsolete work.
            cut.layers(0);
            assertFalse(s.update(cut));
            assertTrue(s.contains(x, y + 15, z));
        }
        assertEquals(32, rebuilt);
    }

    @Test
    public void crossingASectionBoundaryExposesNeighborAndRetainsHiddenMesh() {
        Cuboid box = new Cuboid(new BlockPos(-16, 0, -16), new BlockPos(15, 31, 15));
        Cutaway cut = new Cutaway();
        cut.reset(box);
        Section lower = new Section(box.min);
        Section upper = new Section(new BlockPos(-16, 16, -16));
        for (Section s : new Section[] { lower, upper }) {
            s.include(box);
            assertTrue(s.update(cut));
            s.compiled = s.visible;
        }
        cut.layers(15);
        assertFalse(lower.update(cut));
        assertTrue(upper.update(cut));
        cut.layers(16);
        assertTrue(lower.update(cut));
        assertFalse(upper.update(cut));
        assertNull(upper.visible);
        assertFalse(upper.contains(-1, 16, -1));
        cut.flip();
        assertFalse(lower.update(cut));
        assertNull(lower.visible);
        assertTrue(upper.update(cut));
        cut.layers(0);
        assertFalse(upper.update(cut));
        assertFalse(lower.update(cut));
        assertTrue(upper.contains(-1, 16, -1));
    }
}
