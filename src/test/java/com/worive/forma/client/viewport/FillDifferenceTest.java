package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.client.viewport.FillDifference.Mark;
import com.worive.forma.client.viewport.TargetPreview.Changes;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class FillDifferenceTest {

    private static final BlockVariant STONE = new BlockVariant("minecraft:stone", 0);
    private static final BlockPos FIRST = new BlockPos(-1, 64, 0);

    private static Map<Mark, Integer> surface(Changes changes) {
        Map<Mark, Integer> counts = new EnumMap<>(Mark.class);
        FillDifference.surface(changes, (pos, side, mark, rim, symbol) -> counts.merge(mark, 1, Integer::sum));
        return counts;
    }

    @Test
    public void multipartFillStopsWhenTheCombinedVolumeExceedsThePreviewBudget() {
        List<Cuboid> mine = new ArrayList<>();
        for (int x = 0; x < 160; x += 10) for (int z = 0; z < 160; z += 10) {
            BlockPos start = FIRST.add(new BlockPos(x, 0, z));
            mine.add(new Cuboid(start, start.add(new BlockPos(9, 79, 9))));
        }
        BuildRequest.Fill fill = new BuildRequest.Fill(mine, new BuildRequest.Material(STONE, "Stone"));
        TargetPreview preview = new TargetPreview(null, null, true);
        assertSame(Changes.EMPTY, preview.read(fill));
        assertTrue(preview.limited);
        assertEquals(0, preview.matched);
    }

    @Test
    public void sharedFacesDisappearEvenWhereTheKindOfChangeDiffers() {
        BlockPos second = new BlockPos(0, 64, 0);
        BlockPos third = new BlockPos(1, 64, 0);
        Changes changes = new Changes(Map.of(FIRST, STONE, second, STONE), Set.of(third), Set.of(second));
        assertEquals(3, changes.size());
        assertEquals(Map.of(Mark.ADD, 5, Mark.REPLACE, 4, Mark.REMOVE, 5), surface(changes));
    }

    @Test
    public void evenPatchSharesOneCenteredSymbolAndHasNoInternalGrid() {
        Map<BlockPos, BlockVariant> cells = new HashMap<>();
        for (BlockPos pos : new Cuboid(FIRST, FIRST.add(new BlockPos(1, 0, 1)))) cells.put(pos, STONE);
        Map<BlockPos, Integer> edges = new HashMap<>(), symbols = new HashMap<>();
        FillDifference.surface(new Changes(cells, Set.of(), cells.keySet()), (pos, side, mark, rim, symbol) -> {
            if (side == 1) {
                edges.put(pos, rim);
                symbols.put(pos, symbol);
            }
        });
        BlockPos east = new BlockPos(0, 64, 0);
        BlockPos south = new BlockPos(-1, 64, 1);
        BlockPos last = new BlockPos(0, 64, 1);
        assertEquals(Map.of(FIRST, 5, east, 6, south, 9, last, 10), edges);
        assertEquals(Map.of(FIRST, 9, east, 7, south, 3, last, 1), symbols);
    }

    @Test
    public void centeredRemovalSymbolLeavesRoomForThePinWithoutSplittingThePatch() {
        BlockPos pin = FIRST.add(new BlockPos(1, 0, 0));
        Changes changes = new Changes(Map.of(), Set.of(FIRST, pin, pin.add(new BlockPos(1, 0, 0))), Set.of());
        Map<BlockPos, Integer> symbols = new HashMap<>();
        FillDifference.Face top = (pos, side, mark, rim, symbol) -> {
            if (side == 1 && symbol != 0) symbols.put(pos, symbol);
        };
        FillDifference.surface(changes, pin, top);
        assertEquals(Map.of(pin, 10), symbols);
        symbols.clear();
        FillDifference.surface(changes, top);
        assertEquals(Map.of(pin, 5), symbols);
    }

    @Test
    public void holesKeepAnOutlineAndNeverClipTheSymbol() {
        Map<BlockPos, BlockVariant> cells = new HashMap<>();
        for (BlockPos pos : new Cuboid(FIRST, FIRST.add(new BlockPos(2, 0, 2)))) cells.put(pos, STONE);
        BlockPos hole = new BlockPos(0, 64, 1);
        cells.remove(hole);
        Map<BlockPos, Integer> symbols = new HashMap<>();
        FillDifference.surface(new Changes(cells, Set.of(), Set.of()), (pos, side, mark, rim, symbol) -> {
            if (side != 1) return;
            assertNotEquals(hole, pos);
            assertEquals(2, Integer.bitCount(rim));
            if (symbol != 0) symbols.put(pos, symbol);
        });
        assertEquals(List.of(5), List.copyOf(symbols.values()));
    }

    @Test
    public void identicalOutputOverNewlyEmptySpaceInvalidatesTheCachedDifference() {
        Changes occupied = new Changes(Map.of(FIRST, STONE), Set.of(), Set.of(FIRST));
        Changes empty = new Changes(Map.of(FIRST, STONE), Set.of(), Set.of());
        assertNotEquals(occupied, empty);
        assertEquals(Map.of(Mark.REPLACE, 6), surface(occupied));
        assertEquals(Map.of(Mark.ADD, 6), surface(empty));
    }

    @Test
    public void sparsePartsNeverTraverseTheSpaceBetweenThem() {
        BlockPos far = new BlockPos(29_999_999, 64, 29_999_999);
        Changes changes = new Changes(Map.of(FIRST, STONE), Set.of(far), Set.of());
        assertEquals(Map.of(Mark.ADD, 6, Mark.REMOVE, 6), surface(changes));
        assertEquals(Map.of(Mark.REMOVE, 6), surface(new Changes(Map.of(), Set.of(far), Set.of())));
    }

    @Test
    public void compactFillKeepsAllChangesAndOnlyModelsTheShell() {
        BlockPos last = FIRST.add(new BlockPos(41, 51, 53));
        var fill = new TargetPreview.SolidFill(FIRST, last, STONE);
        Changes changes = new Changes(Map.of(), Set.of(), Set.of(), List.of(), Set.of(), fill);
        assertEquals(117936, changes.size());
        assertEquals(FIRST, changes.first());
        assertEquals(
            List.of(Map.entry(STONE, 117936)),
            changes.incomingCounts(true)
                .rows());
        assertEquals(Map.of(Mark.ADD, 2 * (42 * 52 + 52 * 54 + 54 * 42)), surface(changes));

        List<BlockPos> shell = new ArrayList<>();
        PlacementPreview.shell(shell, 42, 52, 54);
        assertEquals(117936 - 40 * 50 * 52, shell.size());
        for (int depth = 1; depth <= 4; depth++) {
            shell.clear();
            PlacementPreview.shell(shell, 3, 3, depth);
            List<BlockPos> expected = new ArrayList<>();
            for (BlockPos p : new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, depth - 1))) {
                if (p.x != 1 || p.y != 1 || p.z == 0 || p.z == depth - 1) expected.add(p);
            }
            assertEquals(expected, shell);
        }
    }

    @Test
    public void modelBudgetCompilesOnlyTheOutsideAndLargerRegionsNeverReadTheWorld() {
        Cuboid box = new Cuboid(FIRST, FIRST.add(new BlockPos(63, 63, 63)));
        Map<BlockPos, BlockVariant> cells = new HashMap<>();
        for (BlockPos pos : box) cells.put(pos, STONE);
        assertEquals(WorldViewport.MAX_MODELED_CLIPBOARD_CELLS, cells.size());
        assertEquals(Map.of(Mark.ADD, 6 * 64 * 64), surface(new Changes(cells, Set.of(), Set.of())));

        TargetPreview preview = new TargetPreview(null, null, true);
        Cuboid larger = new Cuboid(FIRST, FIRST.add(new BlockPos(63, 64, 63)));
        BuildRequest.Fill fill = new BuildRequest.Fill(List.of(larger), new BuildRequest.Material(STONE, "Stone"));
        assertSame(Changes.EMPTY, preview.read(fill));
        assertTrue(preview.limited);
        assertTrue(surface(Changes.EMPTY).isEmpty());
    }
}
