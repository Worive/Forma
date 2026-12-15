package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.viewport.TargetPreview.Changes;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class PreviewMaterialsTest {

    @Test
    public void uniformFillCountsEqualVariantsOncePerDestination() {
        BlockPos first = new BlockPos(-1, 64, 0), second = new BlockPos(0, 64, 0);
        BlockVariant block = new BlockVariant("minecraft:wool", 4);
        Changes fill = new Changes(
            Map.of(first, block, second, new BlockVariant("minecraft:wool", 4)),
            Set.of(),
            Set.of(second));
        assertEquals(new BlockCounts(2, List.of(Map.entry(block, 2))), fill.incomingCounts(true));
        assertNull(fill.incomingCounts(false));
    }

    @Test
    public void onlyExactIncomingChangesCountAndEachReplacementCountsOnce() {
        BlockPos first = new BlockPos(0, 64, 0);
        BlockPos second = new BlockPos(1, 64, 0);
        BlockPos third = new BlockPos(2, 64, 0);
        BlockPos removed = new BlockPos(3, 64, 0);
        BlockVariant north = new BlockVariant("test:stairs", 2);
        BlockVariant south = new BlockVariant("test:stairs", 3);
        Changes changes = new Changes(
            Map.of(first, south, second, north, third, south),
            Set.of(removed),
            Set.of(first, third));
        BlockCounts counts = changes.incomingCounts(true);
        assertEquals(4, changes.size());
        assertEquals(3, counts.total());
        assertEquals(List.of(Map.entry(south, 2), Map.entry(north, 1)), counts.rows());
        assertNull(changes.incomingCounts(false));
        assertNull(new Changes(Map.of(), Set.of(removed), Set.of()).incomingCounts(true));
        assertNull(Changes.EMPTY.incomingCounts(true));
    }
}
