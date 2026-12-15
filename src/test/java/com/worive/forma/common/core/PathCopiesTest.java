package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import org.junit.Test;

public class PathCopiesTest {

    private static final BlockVariant BRICK = new BlockVariant("minecraft:stonebrick", 2);
    private static final BlockVariant WOOD = new BlockVariant("minecraft:planks", 1);
    private static final BlockPos ZERO = new BlockPos(0, 0, 0);

    private static List<BlockPath.Point> line(BlockPos... pins) {
        return new BlockPath(0, false, false).centerline(
            Arrays.stream(pins)
                .map(BlockPath.Pin::new)
                .toList());
    }

    @Test
    public void arrayCarriesSpacingAroundBendsAndPreservesTheOriginalOrientation() {
        var line = line(ZERO, new BlockPos(5, 0, 0), new BlockPos(5, 0, 4));
        BlockPos top = new BlockPos(2, 1, 0);
        BlockClipboard source = new BlockClipboard(
            top,
            List.of(new BlockClipboard.Cell(ZERO, BRICK), new BlockClipboard.Cell(top, WOOD)));
        var blocks = PathCopies.array(line, source, 3);
        assertEquals(8, blocks.size());
        assertEquals(BRICK, blocks.get(new BlockPos(-1, 0, 0)));
        assertEquals(WOOD, blocks.get(new BlockPos(4, 1, 0)));
        assertEquals(BRICK, blocks.get(new BlockPos(4, 0, 1)));
        assertEquals(WOOD, blocks.get(new BlockPos(6, 1, 4)));
    }

    @Test
    public void profilePreservesHolesAndFollowsTheLocalNormalAcrossBothAxes() {
        BlockPos corner = new BlockPos(0, 1, 2);
        BlockClipboard source = new BlockClipboard(
            corner,
            List.of(new BlockClipboard.Cell(ZERO, BRICK), new BlockClipboard.Cell(corner, WOOD)));
        var across = PathCopies.profile(line(ZERO, new BlockPos(4, 0, 0)), source);
        assertEquals(10, across.size());
        assertEquals(BRICK, across.get(new BlockPos(4, 0, -1)));
        assertEquals(WOOD, across.get(new BlockPos(2, 1, 1)));
        assertFalse(across.containsKey(ZERO));
        var along = PathCopies.profile(line(ZERO, new BlockPos(0, 0, 4)), source);
        assertEquals(10, along.size());
        assertEquals(BRICK, along.get(new BlockPos(1, 0, 4)));
        assertEquals(WOOD, along.get(new BlockPos(-1, 1, 2)));
        assertTrue(
            PathCopies.profile(line(ZERO, new BlockPos(0, 4, 0)), source)
                .isEmpty());
    }

    @Test
    public void refusesTileDataThickSectionsAndExcessiveCopies() {
        var tile = new BlockClipboard(ZERO, List.of(new BlockClipboard.Cell(ZERO, WOOD, new byte[] { 1 })));
        assertFalse(
            PathCopies.problem(tile, false)
                .isEmpty());
        List<BlockClipboard.Cell> cells = new java.util.ArrayList<>();
        for (int x = 0; x < 12; x++)
            for (int z = 0; z < 12; z++) cells.add(new BlockClipboard.Cell(new BlockPos(x, 0, z), BRICK));
        var source = new BlockClipboard(new BlockPos(11, 0, 11), cells);
        assertFalse(
            PathCopies.problem(source, true)
                .isEmpty());
        assertNull(PathCopies.array(line(ZERO, new BlockPos(1024, 0, 0)), source, 1));
    }

    @Test
    public void piersFillClearSpaceAboveGroundButLeaveUnfoundedSpansAlone() {
        var line = line(new BlockPos(0, 75, 0), new BlockPos(8, 75, 0));
        var deck = new LinkedHashMap<BlockPos, BlockVariant>();
        for (int x = 0; x <= 8; x++) deck.put(new BlockPos(x, 75, 0), BRICK);
        new PathDeck(1, false, 4).addPiers(line, deck, new Selection(), p -> p.x == 4 || p.y > 72);
        assertEquals(13, deck.size());
        assertEquals(BRICK, deck.get(new BlockPos(0, 73, 0)));
        assertEquals(BRICK, deck.get(new BlockPos(8, 74, 0)));
        assertFalse(deck.containsKey(new BlockPos(8, 72, 0)));
        assertFalse(deck.containsKey(new BlockPos(4, 74, 0)));
    }
}
