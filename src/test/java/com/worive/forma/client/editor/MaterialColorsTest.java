package com.worive.forma.client.editor;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

import com.worive.forma.client.editor.MaterialColors.Filters;
import com.worive.forma.client.editor.MaterialColors.Pattern;
import com.worive.forma.client.editor.MaterialColors.Property;
import com.worive.forma.client.editor.MaterialColors.Rule;

public class MaterialColorsTest {

    static Material block(int rgb) {
        Material m = new Material("Test", "test:" + rgb, 0, null);
        m.sample = new MaterialColors.Sample(
            rgb,
            ColorMath.lab(rgb),
            "cube",
            "Smooth",
            true,
            true,
            true,
            true,
            false,
            t -> 0);
        return m;
    }

    @Test
    public void gradientChipsUseTheRankingColorSpace() {
        int start = 0x9f542a, end = 0x3e68ba;
        assertEquals(start, MaterialColors.shade(start, end, 0));
        assertEquals(end, MaterialColors.shade(start, end, 8));
        assertEquals(MaterialColors.shade(start, end, 3), MaterialColors.shade(end, start, 5));
        assertEquals(0x636363, MaterialColors.shade(0, 0xffffff, 4));
    }

    @Test
    public void searchRanksActualVariantsAndRespectsFilters() {
        assertEquals(Integer.valueOf(0xff0000), MaterialColors.parse("hsb 0 100 100"));
        assertEquals(MaterialColors.parse("#0056FF"), MaterialColors.parse("0,86,255"));
        assertNull(MaterialColors.parse("999 0 0"));
        var dark = block(0);
        var light = block(0xffffff);
        var all = List.of(light, dark);
        var filters = new Filters();
        filters.set(Property.FULL, Rule.ONLY);
        filters.colorMatch = 99;
        assertEquals(List.of(dark), MaterialColors.search(all, m -> true, dark.sample, 0xffffff, 0, filters));
        filters.colorMatch = 0;
        filters.pattern = Pattern.SMOOTH;
        assertEquals(
            light,
            MaterialColors.search(all, m -> true, dark.sample, 0xffffff, 8, filters)
                .get(0));
        filters.pattern = Pattern.OUTLINED;
        assertTrue(
            MaterialColors.search(all, m -> true, dark.sample, 0xffffff, 8, filters)
                .isEmpty());
    }

    @Test
    public void rulesIntersectWithPatternAndColorAndClearIndependently() {
        var glass = block(0x993388);
        glass.sample = new MaterialColors.Sample(
            0x993388,
            ColorMath.lab(0x993388),
            "cube",
            "Outlined",
            false,
            true,
            false,
            true,
            false,
            t -> .3);
        glass.hasRecipe = true;
        var stone = block(0x993388);
        var chest = block(0x993388);
        chest.blockEntity = true;
        var all = List.of(stone, glass, chest);
        var f = new Filters();
        f.set(Property.FULL, Rule.ONLY);
        f.set(Property.COLLIDABLE, Rule.ONLY);
        f.set(Property.TRANSPARENT, Rule.ONLY);
        f.set(Property.FALLING, Rule.EXCLUDE);
        f.set(Property.RECIPE, Rule.ONLY);
        f.pattern = Pattern.OUTLINED;
        f.patternMatch = 70;
        assertEquals(5, f.count());
        assertEquals(List.of(glass), MaterialColors.search(all, m -> true, glass.sample, 0, 8, f));
        f.patternMatch = 71;
        assertTrue(
            MaterialColors.search(all, m -> true, glass.sample, 0, 8, f)
                .isEmpty());
        f.set(Property.RECIPE, Rule.ANY);
        assertEquals(4, f.count());
        f.clear();
        assertEquals(0, f.count());
        f.set(Property.TRANSPARENT, Rule.EXCLUDE);
        f.set(Property.TILE_ENTITY, Rule.ONLY);
        assertEquals(List.of(chest), MaterialColors.search(all, m -> true, glass.sample, 0, 8, f));
        assertTrue(
            MaterialColors.search(all, m -> !m.blockEntity, glass.sample, 0, 8, f)
                .isEmpty());
    }
}
