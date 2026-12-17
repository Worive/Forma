package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

import com.worive.forma.client.viewport.WorldViewport.VegetationScan;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class VegetationScanTest {

    @Test
    public void refreshWaitsForCompletionAndPublishesOnlyOnce() {
        VegetationScan scan = new VegetationScan("scatter");
        int[] steps = { 0 };
        scan.steps.until(() -> ++steps[0] == 4097);
        assertFalse(scan.advance(0));
        assertTrue(steps[0] > 0 && steps[0] <= 4096);
        assertFalse(scan.refreshDue(100));
        while (!scan.advance(100)) assertFalse(scan.refreshDue(100));
        assertEquals(4097, steps[0]);
        assertFalse(scan.advance(101));
        assertFalse(scan.refreshDue(109));
        assertTrue(scan.refreshDue(110));
    }

    @Test
    public void maskedTopRejectsWholePlantWithoutReservingItsBase() {
        VegetationScan scan = new VegetationScan("plants");
        BlockPos base = new BlockPos(0, 64, 0), top = new BlockPos(0, 65, 0);
        Map<BlockPos, BlockVariant> plant = new LinkedHashMap<>();
        plant.put(base, new BlockVariant("minecraft:double_plant", 2));
        plant.put(top, new BlockVariant("minecraft:double_plant", 8));
        scan.plant(plant, pos -> !pos.equals(top));
        assertTrue(scan.cells.isEmpty());
        scan.plant(plant, pos -> true);
        assertEquals(plant, scan.cells);
    }
}
