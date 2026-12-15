package com.worive.forma.client.editor;

import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.worive.forma.client.editor.GroupPattern.Direction;
import com.worive.forma.client.editor.GroupPattern.Extent;
import com.worive.forma.client.editor.GroupPattern.Stop;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

public class GroupPatternTest {

    private final BlockVariant stone = new BlockVariant("minecraft:stone", 0);
    private final BlockVariant dark = new BlockVariant("minecraft:wool", 15);
    private final BlockVariant light = new BlockVariant("minecraft:wool", 0);
    private final GroupPattern pattern = new GroupPattern(
        List.of(new Stop(dark, 1), new Stop(light, 3)),
        Direction.Y,
        false,
        21);
    private final RecolorSession draft = new RecolorSession();
    private final Selection selection = new Selection();

    private Material resolve(BlockVariant b) {
        return new Material("Test", b.registry(), b.metadata(), null);
    }

    private void wall(int y, int height) {
        selection.commit(new Cuboid(new BlockPos(-4, y, 3), new BlockPos(3, y + height - 1, 3)), false);
        draft.tick(selection, p -> stone, b -> "Wall");
    }

    @Test
    public void savedCoursesRefitTheGroupAndRestoreTheDraft() {
        wall(40, 8);
        draft.pattern(pattern, 1);
        var original = draft.request(selection, null);
        assertEquals(
            2,
            original.rows()
                .size());
        for (var row : original.rows()) {
            assertEquals(
                row.target()
                    .equals(dark) ? 16 : 48,
                row.positions()
                    .size());
            for (var p : row.positions()) assertEquals(p.y < 42 ? dark : light, row.target());
        }
        assertEquals(
            1,
            draft.request(selection, resolve(dark))
                .rows()
                .size());
        assertSame(original, draft.request(selection, null));
        var lines = new AtomicReference<String[]>();
        var library = new RecolorLibrary(new String[0], lines::set);
        library.save(RecolorLibrary.capture("Citadel", draft));
        var loaded = new RecolorLibrary(lines.get(), lines::set).list()
            .get(0);
        wall(6, 16);
        draft.set(light);
        draft.audition(loaded, this::resolve);
        assertEquals(
            pattern,
            draft.active()
                .pattern());
        for (var row : draft.request(selection, null)
            .rows()) for (var p : row.positions()) assertEquals(p.y < 10 ? dark : light, row.target());
        draft.restoreDraft();
        assertNull(
            draft.active()
                .pattern());
        assertEquals(
            light,
            draft.active()
                .output());
        draft.pattern(pattern, 1);
        draft.audition(loaded, this::resolve);
        draft.restoreDraft();
        assertEquals(
            pattern,
            draft.active()
                .pattern());
        assertEquals(
            1,
            draft.active()
                .focused());
        draft.audition(loaded, b -> b.equals(dark) ? null : resolve(b));
        assertNull(draft.request(selection, null));
    }

    @Test
    public void addModePreviewsTheExactMixAndPreservesEarlierEntries() {
        wall(1, 15);
        draft.appendMode(true);
        var hover = draft.request(selection, resolve(light));
        assertNull(draft.request(selection, null));
        draft.append(light);
        assertEquals(hover, draft.request(selection, null));
        assertTrue(draft.appending());
        draft.append(dark);
        assertEquals(
            3,
            draft.active()
                .size());
        draft.focusMaterial(1);
        assertFalse(draft.appending());
        draft.set(stone);
        assertEquals(
            dark,
            draft.active()
                .material(2));
        draft.useMapped();
        assertNull(draft.request(selection, null));
        assertEquals(
            3,
            draft.lastPattern()
                .stops()
                .size());
    }

    @Test
    public void mixesStayStableAndCourseEdgesOnlyUseNeighbors() {
        var stops = List.of(new Stop(dark, 1), new Stop(stone, 1), new Stop(light, 1));
        var bounds = new Extent(-7, 7);
        var stagger = new GroupPattern(stops, Direction.Y, true, 5).sampler(bounds);
        var straight = new GroupPattern(stops, Direction.Y, false, 5).sampler(bounds);
        var mix = new GroupPattern(pattern.stops(), Direction.MIX, true, 7).sampler(bounds);
        int changes = 0, lights = 0;
        for (int x = -200; x < 200; x++) for (int y = -7; y <= 7; y++) {
            BlockPos p = new BlockPos(x, y, -4);
            int i = stagger.applyAsInt(p);
            if (i != straight.applyAsInt(p)) changes++;
            assertTrue(Math.abs(i - straight.applyAsInt(p)) <= 1);
            if (y == -7 || y == 7) assertEquals(y == -7 ? 0 : 2, i);
            lights += mix.applyAsInt(p);
            assertEquals(mix.applyAsInt(p), mix.applyAsInt(new BlockPos(x ^ 1, y, -4)));
        }
        assertTrue(changes > 0);
        assertTrue(lights > 4000 && lights < 5000);
    }

    @Test
    public void mappedSourcesRemainIndividuallyEditable() {
        selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 0, 0)), false);
        draft.tick(selection, p -> p.x == 2 ? dark : stone, b -> "Wall");
        draft.merge(
            draft.roles()
                .get(1));
        draft.focusMaterial(1);
        draft.set(light);
        assertEquals(
            stone,
            draft.active()
                .material(0));
        assertEquals(
            1,
            draft.request(selection, null)
                .rows()
                .get(0)
                .positions()
                .size());
        draft.pattern(new GroupPattern(pattern.stops(), Direction.X, false, 1), 0);
        draft.begin(RecolorSession.Task.SPLIT, selection);
        BlockPos first = new BlockPos(0, 0, 0);
        selection.commit(new Cuboid(first, first), false);
        assertTrue(draft.split(selection));
        assertEquals(
            dark,
            draft.active()
                .output());
        assertEquals(
            3,
            draft.request(selection, null)
                .rows()
                .stream()
                .mapToInt(
                    row -> row.positions()
                        .size())
                .sum());
    }

    @Test
    public void followBaseUsesEachColumnAcrossSourcesAndDoesNotRestartAboveWindows() {
        var air = new BlockVariant("minecraft:air", 0);
        selection.commit(new Cuboid(new BlockPos(-2, 3, -1), new BlockPos(2, 31, 0)), false);
        draft.tick(selection, p -> {
            int y = p.y - (10 + 3 * p.x + p.z);
            return y < 0 || y == 2 ? air : y == 0 ? dark : stone;
        }, BlockVariant::registry);
        assertTrue(
            draft.merge(
                draft.roles()
                    .get(1)));
        var fade = new GroupPattern(List.of(new Stop(dark, 1), new Stop(light, 1)), Direction.BASE, false, 19, 3, 8);
        draft.pattern(fade, 1);
        var sample = fade.sampler(draft.active());
        for (var band : draft.active().bands) for (var pos : band.cells) {
            int y = pos.y - (10 + 3 * pos.x + pos.z);
            assertEquals(y < 4 ? 0 : 1, sample.applyAsInt(pos));
        }
        var lines = new AtomicReference<String[]>();
        new RecolorLibrary(new String[0], lines::set).save(RecolorLibrary.capture("Moss", draft));
        var loaded = new RecolorLibrary(lines.get(), lines::set).list()
            .get(0);
        assertEquals(
            fade,
            loaded.slots()
                .get(0)
                .pattern());
        wall(50, 12);
        draft.audition(loaded, this::resolve);
        for (var row : draft.request(selection, null)
            .rows()) for (var pos : row.positions()) assertEquals(pos.y < 54 ? dark : light, row.target());
    }

    @Test
    public void staggerVariesInsidePairsAndKeepsTheFadeBounded() {
        var stops = List.of(new Stop(dark, 1), new Stop(light, 1));
        var sample = new GroupPattern(stops, Direction.BASE, true, 12, 4, 8).sampler(new Extent(0, 7));
        int brokenPairs = 0;
        for (int x = -120; x < 120; x += 2) {
            if (sample.applyAsInt(new BlockPos(x, 3, -2)) != sample.applyAsInt(new BlockPos(x + 1, 3, -2)))
                brokenPairs++;
            assertEquals(0, sample.applyAsInt(new BlockPos(x, 0, -2)));
            assertEquals(1, sample.applyAsInt(new BlockPos(x, 7, -2)));
            assertEquals(1, sample.applyAsInt(new BlockPos(x, 42, -2)));
        }
        assertTrue(brokenPairs > 15);
    }

    @Test
    public void spreadControlsTransitionWidthAndSurvivesSaving() {
        var stops = List.of(new Stop(dark, 1), new Stop(stone, 1), new Stop(light, 1));
        var bounds = new Extent(0, 29);
        var wide = new GroupPattern(stops, Direction.Y, true, 5, 6);
        var sample = wide.sampler(bounds);
        var narrow = new GroupPattern(stops, Direction.Y, true, 5).sampler(bounds);
        var zero = new GroupPattern(stops, Direction.Y, true, 5, 0).sampler(bounds);
        int changes = 0;
        for (int x = -100; x < 100; x++) for (int y = 0; y < 30; y++) {
            var p = new BlockPos(x, y, 0);
            assertEquals(y / 10, zero.applyAsInt(p));
            int result = sample.applyAsInt(p);
            assertEquals(result, sample.applyAsInt(p));
            assertTrue(Math.abs(result - y / 10) <= 1);
            if (y == 6) {
                assertEquals(0, narrow.applyAsInt(p));
                if (result != 0) changes++;
            }
        }
        assertTrue(changes > 0);
        wall(40, 30);
        draft.pattern(wide, 1);
        var lines = new AtomicReference<String[]>();
        new RecolorLibrary(new String[0], lines::set).save(RecolorLibrary.capture("Citadel", draft));
        var saved = new RecolorLibrary(lines.get(), lines::set).list()
            .get(0);
        assertEquals(
            wide,
            saved.slots()
                .get(0)
                .pattern());
        String old = lines.get()[0].replace("v3:", "v2:")
            .replace("~Y:1:5:6:", "~Y:1:5:");
        assertEquals(
            1,
            new RecolorLibrary(new String[] { old }, lines::set).list()
                .get(0)
                .slots()
                .get(0)
                .pattern()
                .spread());
    }
}
