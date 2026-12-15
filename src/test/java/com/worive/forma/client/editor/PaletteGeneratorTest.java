package com.worive.forma.client.editor;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

public class PaletteGeneratorTest {

    private final Material dark = MaterialColorsTest.block(0x171717);
    private final Material light = MaterialColorsTest.block(0xfafafa);
    private final Material red = MaterialColorsTest.block(0xbb3333);
    private final Material blue = MaterialColorsTest.block(0x3344dd);
    private final RecolorSession draft = new RecolorSession();
    private final Selection selection = new Selection();
    private final PaletteGenerator generator = new PaletteGenerator(
        List.of(dark, light, red, blue),
        Map.of(dark.block(), dark, light.block(), light, red.block(), red, blue.block(), blue)::get);

    @Test
    public void stableTransformAndLocks() {
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(5, 0, 0)), false);
        draft.tick(selection, p -> p.x == 0 ? dark.block() : red.block(), Object::toString);
        var other = draft.roles()
            .get(1);
        other.locked = true;
        var settings = new PaletteGenerator.Settings(PaletteGenerator.Mode.RANDOM, 0, 0, 100, 0, 0, 1234);
        assertEquals(0, generator.generate(draft, settings));
        var request = draft.request(selection, null);
        assertNotNull(request);
        assertEquals(
            1,
            request.rows()
                .size());
        assertEquals(dark.block(), other.output());
        generator.generate(draft, settings);
        assertEquals(request, draft.request(selection, null));
    }

    @Test
    public void generatedWallIsAnEditableRamp() {
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(0, 14, 0)), false);
        draft.tick(selection, p -> red.block(), Object::toString);
        assertTrue(generator.gradient(draft, dark, light, PaletteGenerator.Axis.Y));
        assertEquals(
            GroupPattern.Direction.Y,
            draft.active()
                .pattern()
                .direction());
        assertEquals(
            dark.block(),
            draft.active()
                .material(0));
        assertEquals(
            light.block(),
            draft.active()
                .material(
                    draft.active()
                        .size() - 1));
    }

    @Test
    public void gradientPreservesShadePositionsOrUsesAnAxis() {
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 0)), false);
        draft.tick(selection, p -> p.x % 2 == 0 ? light.block() : dark.block(), Object::toString);
        assertTrue(
            draft.merge(
                draft.roles()
                    .get(1)));
        assertTrue(generator.gradient(draft, red, blue, PaletteGenerator.Axis.SHADES));
        var first = draft.request(selection, null)
            .rows()
            .get(0);
        assertEquals(blue.block(), first.target());
        assertEquals(List.of(new BlockPos(0, 0, 0), new BlockPos(2, 0, 0)), first.positions());
        assertTrue(generator.gradient(draft, blue, red, PaletteGenerator.Axis.X));
        for (var row : draft.request(selection, null)
            .rows()) {
            if (row.positions()
                .contains(new BlockPos(0, 0, 0))) assertEquals(blue.block(), row.target());
            if (row.positions()
                .contains(new BlockPos(3, 0, 0))) assertEquals(red.block(), row.target());
        }
        assertEquals(
            4,
            draft.active()
                .count());
    }
}
