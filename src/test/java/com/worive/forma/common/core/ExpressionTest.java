package com.worive.forma.common.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import com.worive.forma.common.core.Expression.Coordinates;
import com.worive.forma.common.core.Expression.Frame;

public class ExpressionTest {

    private static double eval(String source) {
        return Expression.compile(source)
            .evaluate(new double[] { 2, 3, 4 });
    }

    @Test
    public void operatorsFollowPrecedence() {
        assertEquals(14, eval("2 + 3 * 4"), 0);
        assertEquals(20, eval("(2 + 3) * 4"), 0);
        assertEquals(-4, eval("-2^2"), 0);
        assertEquals(512, eval("2^3^2"), 0);
        assertEquals(0.5, eval("2^-1"), 0);
        assertEquals(1, eval("7 % 3"), 0);
        assertEquals(1, eval("x + 1 < y * 2 && !(z == 3)"), 0);
        assertEquals(0, eval("x > 2 || y != 3"), 0);
        assertEquals(1, eval("x >= 2 && y <= 3"), 0);
    }

    @Test
    public void functionsAndConstants() {
        assertEquals(1, eval("sin(pi / 2)"), 1e-12);
        assertEquals(5, eval("sqrt(y^2 + z^2)"), 0);
        assertEquals(1, eval("min(z, 1, y)"), 0);
        assertEquals(Math.atan2(2, 3), eval("atan2(x, y)"), 0);
        assertEquals(-3, eval("floor(-2.5)"), 0);
        assertEquals(1, eval("log(e)"), 1e-12);
    }

    @Test
    public void assignmentsUpdateCoordinatesAndDeclareLocals() {
        double[] xyz = { 2, 3, 4 };
        double result = Expression.compile("r = x * 2; y -= 1; z *= r; x = r + y;")
            .evaluate(xyz);
        assertArrayEquals(new double[] { 6, 2, 16 }, xyz, 0);
        assertEquals(6, result, 0);
    }

    @Test
    public void errorsReportTheirColumn() {
        assertError("y > sin(", "Expected a value at column 9");
        assertError("(x + 1", "Expected ) at column 7");
        assertError("x + q", "Unknown variable q at column 5");
        assertError("foo(1)", "Unknown function foo at column 1");
        assertError("pow(1)", "pow takes 2 arguments at column 1");
        assertError("x > 1 $", "Unexpected $ at column 7");
        assertError("pi = 3", "Cannot assign to pi at column 1");
        assertError("r += 1", "Unknown variable r at column 1");
        assertError("", "Expected a value at column 1");
    }

    private static void assertError(String source, String message) {
        try {
            Expression.compile(source);
            fail(source);
        } catch (Expression.SyntaxError error) {
            assertEquals(message, error.getMessage());
        }
    }

    @Test
    public void generateMapsTheSelectionToNormalizedCoordinatesAndHollowsTheShell() {
        Cuboid bounds = new Cuboid(new BlockPos(10, 60, 10), new BlockPos(14, 64, 14));
        Frame frame = new Frame(Coordinates.NORMALIZED, bounds);
        Expression sphere = Expression.compile("x^2 + y^2 + z^2 <= 1");
        assertTrue(sphere.generates(frame, new BlockPos(12, 62, 12), false));
        assertTrue(sphere.generates(frame, new BlockPos(14, 62, 12), false));
        assertFalse(sphere.generates(frame, new BlockPos(14, 64, 14), false));
        assertFalse(sphere.generates(frame, new BlockPos(12, 62, 12), true));
        assertTrue(sphere.generates(frame, new BlockPos(14, 62, 12), true));

        Expression plane = Expression.compile("y < 62");
        assertTrue(plane.generates(new Frame(Coordinates.WORLD, bounds), new BlockPos(0, 61, 0), false));
        Expression below = Expression.compile("y < 0");
        assertTrue(below.generates(new Frame(Coordinates.CENTER, bounds), new BlockPos(0, 61, 0), false));
        assertFalse(below.generates(new Frame(Coordinates.CENTER, bounds), new BlockPos(0, 62, 0), false));
    }

    @Test
    public void deformReturnsTheSampledSourcePosition() {
        Cuboid bounds = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(10, 10, 10));
        BlockPos cell = new BlockPos(3, 4, 5);
        assertEquals(
            new BlockPos(3, 3, 5),
            Expression.compile("y -= 1")
                .deform(new Frame(Coordinates.WORLD, bounds), cell));
        assertEquals(
            new BlockPos(3, 3, 5),
            Expression.compile("y -= 0.2")
                .deform(new Frame(Coordinates.NORMALIZED, bounds), cell));
        assertEquals(
            new BlockPos(7, 4, 5),
            Expression.compile("x = -x")
                .deform(new Frame(Coordinates.CENTER, bounds), cell));
        assertNull(
            Expression.compile("y = 0 / 0")
                .deform(new Frame(Coordinates.WORLD, bounds), cell));
    }

    @Test
    public void typeAndDataPickTheGeneratedLegacyBlock() {
        Frame frame = new Frame(Coordinates.WORLD, new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 4, 4)));
        BlockPos cell = new BlockPos(1, 2, 3);
        Expression layers = Expression.compile("type = (y < 3); data = x + 0.9; 1");
        assertTrue(layers.assignsBlock());
        assertArrayEquals(new int[] { 1, 1 }, layers.block(frame, cell, 35, 14));
        Expression dataOnly = Expression.compile("data = 5; x < 3");
        assertTrue(dataOnly.assignsBlock());
        // Type keeps the output's ID when only data is assigned, like WorldEdit's //generate.
        assertArrayEquals(new int[] { 35, 5 }, dataOnly.block(frame, cell, 35, 14));
        Expression plain = Expression.compile("r = 2; x < r");
        assertFalse(plain.assignsBlock());
        assertArrayEquals(new int[] { 35, 14 }, plain.block(frame, cell, 35, 14));
        assertEquals(
            35,
            Expression.compile("type")
                .evaluate(new double[] { 0, 0, 0, 35, 0 }),
            0);
    }

    @Test
    public void biomeFormulaSelectsColumnsAtTheMiddleHeight() {
        Cuboid bounds = new Cuboid(new BlockPos(0, 60, 0), new BlockPos(8, 70, 8));
        Frame frame = new Frame(Coordinates.NORMALIZED, bounds);
        Expression disc = Expression.compile("x^2 + z^2 < 0.5 && y == 0");
        assertTrue(disc.coversColumn(frame, 4, 4));
        assertTrue(disc.coversColumn(frame, 6, 4));
        assertFalse(disc.coversColumn(frame, 8, 4));
        assertFalse(disc.coversColumn(frame, 0, 0));
        Expression world = Expression.compile("y == 65 && x > 2");
        assertTrue(world.coversColumn(new Frame(Coordinates.WORLD, bounds), 3, 0));
        assertFalse(world.coversColumn(new Frame(Coordinates.WORLD, bounds), 2, 0));
    }

    @Test
    public void brushCellsReadNormalizedCoordinatesFromTheNearestDab() {
        Map<BlockPos, BlockPos> cells = new HashMap<>();
        BlockPos first = new BlockPos(0, 64, 0);
        BlockPos second = new BlockPos(4, 64, 0);
        Terrain.addNearest(cells, 5, Brush.Footprint.CUBE, first);
        Terrain.addNearest(cells, 5, Brush.Footprint.CUBE, second);
        assertEquals(5 * 5 * 9, cells.size());
        assertEquals(first, cells.get(new BlockPos(1, 64, 0)));
        assertEquals(second, cells.get(new BlockPos(3, 64, 0)));
        // A tie stays with the earlier dab.
        assertEquals(first, cells.get(new BlockPos(2, 64, 0)));
        Frame frame = new Frame(Coordinates.NORMALIZED, Brush.bounds(second, 5));
        Expression edge = Expression.compile("x == 1 && y == -1 && z == 0.5");
        assertTrue(edge.generates(frame, new BlockPos(6, 62, 1), false));
        assertFalse(edge.generates(frame, new BlockPos(5, 62, 1), false));
        assertEquals(
            new BlockPos(2, 64, 0),
            Expression.compile("x -= 1")
                .deform(frame, new BlockPos(4, 64, 0)));
    }
}
