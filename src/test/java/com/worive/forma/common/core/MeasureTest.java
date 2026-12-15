package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;

import org.junit.Test;

public class MeasureTest {

    @Test
    public void measuresSegmentsTotalAndBox() {
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(3, 68, 0);
        BlockPos c = new BlockPos(3, 68, -12);
        List<BlockPos> pins = List.of(a, b, c);
        assertEquals(5.0, Measure.distance(a, b), 1e-9);
        assertEquals(12.0, Measure.distance(b, c), 1e-9);
        assertEquals(17.0, Measure.length(pins), 1e-9);
        Cuboid box = Measure.bounds(pins);
        assertEquals("4 × 5 × 13", box.dimensions());
        assertEquals(260, box.volume());
        assertEquals("1.4", Measure.blocks(Measure.distance(a, new BlockPos(1, 65, 0))));
    }

    @Test
    public void onePinIsOneBlockAndNoPinsHasNoBox() {
        BlockPos a = new BlockPos(-5, 0, 7);
        assertEquals(0.0, Measure.length(List.of(a)), 0);
        assertEquals(
            1,
            Measure.bounds(List.of(a))
                .volume());
        assertNull(Measure.bounds(List.of()));
    }
}
