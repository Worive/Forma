package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Terrain;

public class SculptTerrainTest {

    @Test
    public void movingOneBlockReusesNineRowsUnlessTheVerticalWindowChanges() {
        List<BlockPos> dabs = List.of(new BlockPos(-5, 65, 8));
        Terrain.Area area = Terrain.area(dabs, 10, Brush.Footprint.CUBE);
        var previous = new TargetPreview.SculptTerrain(
            null,
            dabs,
            10,
            Brush.Footprint.CUBE,
            true,
            area,
            new int[area.columns()]);
        Terrain.Area moved = Terrain.area(List.of(new BlockPos(-4, 65, 8)), 10, Brush.Footprint.CUBE);
        Terrain.Area raised = Terrain.area(List.of(new BlockPos(-4, 66, 8)), 10, Brush.Footprint.CUBE);
        for (int i = 0; i < moved.columns(); i++) {
            assertEquals(i % 10 == 9 ? -1 : i + 1, previous.matchingColumn(moved, i));
            assertEquals(-1, previous.matchingColumn(raised, i));
        }
    }
}
