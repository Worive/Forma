package com.worive.forma.common.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class PathSurfaceTest {

    private final BlockPath path = new BlockPath(0, false, false).withSurface(new PathSurface(2, 1));

    @Test
    public void diagonalRailsNeedFaceBridgesButFlatSheetsDoNot() {
        var pins = BlockPath
            .pins(List.of(new BlockPos(0, 0, 0), new BlockPos(8, 8, 0), new BlockPos(0, 0, 3), new BlockPos(8, 8, 3)));
        var mesh = path.surfaceMesh(pins, null, 0);
        assertEquals(0, mesh.gapPin());
        assertEquals(
            17 * 4,
            mesh.cells()
                .size());
        assertConnected(
            mesh.cells()
                .keySet());
        var clipped = path.cells(pins, new Selection(), 4);
        var expected = new HashSet<>(
            mesh.cells()
                .keySet());
        expected.removeIf(pos -> pos.y >= 4);
        assertEquals(expected, clipped.keySet());
        var flat = BlockPath
            .pins(List.of(new BlockPos(0, 0, 0), new BlockPos(8, 0, 0), new BlockPos(0, 0, 3), new BlockPos(8, 0, 3)));
        assertEquals(
            -1,
            path.surfaceMesh(flat, null, 0)
                .gapPin());
    }

    @Test
    public void oneBlockRailCanFanOutToHundredsOfDiagonalBlocks() {
        var pins = BlockPath.pins(
            List.of(new BlockPos(0, 8, 0), new BlockPos(1, 8, 0), new BlockPos(0, 8, 4), new BlockPos(240, 248, 4)));
        var mesh = path.surfaceMesh(pins, null, 0);
        assertTrue(mesh.gapPin() >= 0);
        for (var pin : pins) assertTrue(
            mesh.cells()
                .containsKey(pin.pos()));
        assertConnected(
            mesh.cells()
                .keySet());
        assertEquals(mesh.cells(), path.cells(pins, null, 0));
    }

    private static void assertConnected(Set<BlockPos> cells) {
        var pending = new ArrayDeque<BlockPos>();
        var remaining = new HashSet<>(cells);
        pending.add(
            cells.iterator()
                .next());
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            if (!remaining.remove(pos)) continue;
            for (int d : new int[] { -1, 1 }) {
                pending.add(new BlockPos(pos.x + d, pos.y, pos.z));
                pending.add(new BlockPos(pos.x, pos.y + d, pos.z));
                pending.add(new BlockPos(pos.x, pos.y, pos.z + d));
            }
        }
        assertTrue(remaining.isEmpty());
    }
}
