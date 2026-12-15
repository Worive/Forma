package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;

import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;

import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets.Entry;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

public class SelectionBlocksTest {

    private final Material bricks = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
    private final Material mossy = new Material("Mossy stone bricks", "minecraft:stonebrick", 1, null);
    private final Selection selection = new Selection();
    private final AtomicBoolean loaded = new AtomicBoolean(true);
    private final SelectionBlocks blocks = new SelectionBlocks(
        selection,
        pos -> loaded.get() ? (pos.x == 0 ? mossy : bricks).block() : null,
        Arrays.asList(bricks, mossy),
        NumberFormat.getIntegerInstance(Locale.ROOT));

    @Test
    public void countsOverlappingRegionsOnceAndMatchesExactMetadata() {
        selection.commit(box(0, 1), false);
        selection.commit(box(1, 2), true);
        blocks.tick(true);

        assertEquals("2 types", blocks.types());
        assertEquals(2, matches(bricks));
        assertEquals(1, matches(mossy));
        assertEquals("minecraft:stonebrick · Metadata 0", blocks.tooltip(0));
        assertEquals("minecraft:stonebrick · Metadata 1", blocks.tooltip(26));

        selection.commit(box(0, 0), false);
        assertEquals(-1, matches(bricks));
        blocks.tick(true);
        assertEquals(0, matches(bricks));
        assertEquals("1 type", blocks.types());
    }

    @Test
    public void refreshesWorldReadsAndDoesNotCountUnloadedCellsAsKept() {
        selection.commit(box(0, 1), false);
        blocks.tick(true);
        loaded.set(false);
        for (int tick = 0; tick <= 20; tick++) blocks.tick(true);

        assertEquals(-1, matches(bricks));
        assertEquals("Selection includes unloaded blocks", blocks.status());

        loaded.set(true);
        for (int tick = 0; tick <= 20; tick++) blocks.tick(true);
        assertEquals(1, matches(bricks));
    }

    @Test
    public void sampleKeepsMetadataReducesWeightsAndSkipsAir() {
        var air = new BlockVariant("minecraft:air", 0);
        SelectionBlocks mix = new SelectionBlocks(
            selection,
            pos -> pos.x < 6 ? bricks.block() : pos.x < 8 ? mossy.block() : air,
            List.of(bricks, mossy),
            NumberFormat.getIntegerInstance());
        selection.commit(box(0, 15), false);
        mix.tick(true);
        assertEquals(List.of(new Entry(bricks.block(), 3), new Entry(mossy.block(), 1)), mix.sample());
        selection.commit(box(9, 15), false);
        assertEquals(List.of(), mix.sample());
        mix.tick(true);
        assertEquals("Selection contains only air", mix.sampleProblem());
        assertEquals(List.of(), mix.sample());
    }

    @Test
    public void sampleWaitsForEveryCellAndScalesCoprimeCounts() {
        selection.commit(box(0, 8192), false);
        blocks.tick(true);
        assertEquals(List.of(), blocks.sample());
        blocks.tick(true);
        assertEquals(List.of(new Entry(bricks.block(), 999), new Entry(mossy.block(), 1)), blocks.sample());
        blocks.tick(false);
        loaded.set(false);
        blocks.tick(true);
        assertEquals("Selection includes unloaded blocks", blocks.sampleProblem());
        assertEquals(List.of(), blocks.sample());
    }

    @Test
    public void oversizedPaletteDoesNotSilentlyTruncateTheMix() {
        SelectionBlocks mix = new SelectionBlocks(
            selection,
            pos -> new BlockVariant("test:stone" + pos.x, 0),
            List.of(),
            NumberFormat.getIntegerInstance());
        selection.commit(box(0, 32), false);
        mix.tick(true);
        assertEquals("Select at most 32 non-air variants", mix.sampleProblem());
        assertEquals(List.of(), mix.sample());
    }

    private long matches(Material block) {
        return blocks.matches(List.of(new BlockMask.Entry(block.block(), false)));
    }

    private static Cuboid box(int from, int to) {
        return new Cuboid(new BlockPos(from, 64, 0), new BlockPos(to, 64, 0));
    }
}
