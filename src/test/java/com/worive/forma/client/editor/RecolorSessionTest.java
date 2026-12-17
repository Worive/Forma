package com.worive.forma.client.editor;

import static org.junit.Assert.*;

import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

public class RecolorSessionTest {

    private final RecolorSession draft = new RecolorSession();
    private final Selection selection = Selection.withHistory(8);
    private final BlockVariant stone = new BlockVariant("minecraft:stone", 0);
    private final BlockVariant red = new BlockVariant("minecraft:wool", 14);
    private final BlockVariant blue = new BlockVariant("minecraft:wool", 11);
    private final Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 0));

    @Test
    public void lockingDuringPaletteCyclingKeepsTheCursorAndOriginalDraft() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? red : stone, BlockVariant::registry);
        var original = RecolorLibrary.capture("Original", draft);
        draft.set(blue);
        draft.pick(box.min);
        draft.set(stone);
        var first = RecolorLibrary.capture("First", draft);
        draft.set(blue);
        var expected = draft.request(selection, null);
        draft.pick(box.max);
        draft.set(red);
        java.util.function.Function<BlockVariant, Material> resolve = b -> new Material(
            "x",
            b.registry(),
            b.metadata(),
            null);

        draft.audition(first, resolve);
        draft.toggleLock();
        assertSame(first, draft.currentPalette());
        draft.audition(original, resolve);
        assertEquals(
            blue,
            draft.active()
                .output());
        draft.restoreDraft();
        assertEquals(expected, draft.request(selection, null));
        assertTrue(draft.active().locked);
    }

    @Test
    public void lockedPatternSurvivesHoverReplacementResetAndSingleStepPaletteUndo() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? red : stone, BlockVariant::registry);
        draft.pick(box.min);
        draft.set(stone);
        var palette = RecolorLibrary.capture("Stone", draft);
        draft.set(blue);
        draft.pick(box.max);
        draft.set(red);
        draft.append(blue);
        var pattern = draft.active()
            .pattern();
        var expected = draft.request(selection, null);
        var candidate = new Material("Stone", stone.registry(), stone.metadata(), null);
        draft.request(selection, candidate);
        draft.toggleLock();
        draft.set(stone);
        draft.append(stone);
        assertEquals(expected, draft.request(selection, candidate));
        draft.audition(palette, b -> new Material("x", b.registry(), b.metadata(), null));
        assertNotEquals(expected, draft.request(selection, null));
        draft.navigateColor(true);
        assertEquals(expected, draft.request(selection, null));
        draft.reset();
        assertSame(
            pattern,
            draft.active()
                .pattern());
        assertEquals(draft.request(selection, null), draft.request(selection, candidate));
        draft.toggleLock();
        draft.reset();
        assertNull(draft.request(selection, null));
    }

    @Test
    public void colorUndoRestoresAllResetGroupsAndKeepsSubsequentChangesIndependent() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? stone : red, BlockVariant::registry);
        assertFalse(draft.canUndoColor());
        draft.set(blue);
        draft.pick(box.min);
        draft.set(red);
        var request = draft.request(selection, null);
        draft.reset();
        assertNull(draft.request(selection, null));
        draft.navigateColor(true);
        assertEquals(request, draft.request(selection, null));
        draft.navigateColor(false);
        assertNull(draft.request(selection, null));
        draft.navigateColor(true);
        draft.navigateColor(true);
        assertEquals(
            1,
            draft.request(selection, null)
                .rows()
                .size());
        assertEquals(
            stone,
            draft.active()
                .output());
        draft.set(blue);
        assertFalse(draft.canRedoColor());
        draft.navigateColor(true);
        assertEquals(
            stone,
            draft.active()
                .output());
    }

    @Test
    public void selectionUndoRescansBeforeReusingDraftAndItsHistory() {
        selection.commit(box, false);
        draft.tick(selection, p -> red, BlockVariant::registry);
        draft.append(blue);
        var mix = draft.active()
            .pattern();
        selection.clear();
        draft.tick(selection, p -> red, BlockVariant::registry);
        selection.undo();
        draft.tick(selection, p -> red, BlockVariant::registry);
        assertEquals(
            mix,
            draft.active()
                .pattern());
        draft.navigateColor(true);
        assertNull(
            draft.active()
                .pattern());
        draft.navigateColor(false);
        assertEquals(
            mix,
            draft.active()
                .pattern());
    }

    @Test
    public void changedWorldRequiresExplicitRecoveryAndLeavesNewMaterialsAlone() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? stone : red, BlockVariant::registry);
        draft.set(blue);
        draft.pick(box.min);
        draft.set(red);
        selection.clear();
        selection.undo();
        draft.tick(selection, p -> p.x == 0 ? blue : red, BlockVariant::registry);
        assertNull(draft.request(selection, null));
        assertTrue(draft.canRestoreColors());
        assertTrue(draft.restoreMatchingColors());
        assertEquals(
            1,
            draft.request(selection, null)
                .rows()
                .size());
        draft.pick(box.min);
        assertEquals(
            blue,
            draft.active()
                .output());
        assertFalse(draft.canRestoreColors());
        draft.navigateColor(true);
        assertNull(draft.request(selection, null));
    }

    @Test
    public void rescanOffersManualRecoveryAndKeepsSplitGroupsIntact() {
        selection.commit(box, false);
        draft.tick(selection, p -> red, BlockVariant::registry);
        draft.begin(RecolorSession.Task.SPLIT, selection);
        selection.commit(new Cuboid(box.min, box.min), false);
        assertTrue(draft.split(selection));
        draft.set(blue);
        var edit = draft.request(selection, null);
        draft.rescan();
        draft.tick(selection, p -> red, BlockVariant::registry);
        assertEquals(
            1,
            draft.roles()
                .size());
        assertNull(draft.request(selection, null));
        assertTrue(draft.restoreMatchingColors());
        assertEquals(
            2,
            draft.roles()
                .size());
        assertEquals(edit, draft.request(selection, null));
        draft.navigateColor(true);
        assertEquals(
            1,
            draft.roles()
                .size());
        assertNull(draft.request(selection, null));
    }

    @Test
    public void stableMembershipAndTemporaryPreview() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? stone : red, BlockVariant::registry);
        assertEquals(
            2,
            draft.roles()
                .size());
        draft.set(stone);
        var request = draft.request(selection, null);
        assertEquals(
            3,
            request.rows()
                .get(0)
                .positions()
                .size());
        assertEquals(
            blue,
            draft.request(selection, new Material("Blue", blue.registry(), 11, null))
                .rows()
                .get(0)
                .target());
        assertEquals(request, draft.request(selection, null));
        draft.pick(box.min);
        draft.set(red);
        assertEquals(
            2,
            draft.request(selection, null)
                .rows()
                .size());
        selection.clear();
        assertNull(draft.request(selection, null));
    }

    @Test
    public void protectingBannerRedPreservesTheGradientAndOtherPartsInItsCells() {
        selection.commit(box, false);
        draft.tick(selection, p -> stone, BlockVariant::registry, p -> p.x == 0 ? Set.of(red, stone) : Set.of(red));
        GroupPattern gradient = new GroupPattern(
            java.util.List.of(new GroupPattern.Stop(blue, 1), new GroupPattern.Stop(stone, 1)),
            GroupPattern.Direction.X,
            true,
            3);
        draft.pattern(gradient, 1);
        var original = draft.active();
        draft.begin(RecolorSession.Task.SPLIT, selection);
        assertFalse(draft.split(selection, RecolorSession.Area.PROTECT_INSIDE));
        selection.commit(new Cuboid(box.min, box.min), false);
        assertTrue(draft.split(selection, RecolorSession.Area.PROTECT_INSIDE));
        assertSame(original, draft.active());
        assertSame(gradient, original.pattern());
        assertEquals(3, original.count());
        assertTrue(
            draft.roles()
                .get(1).excluded);
        draft.select(
            draft.roles()
                .get(2));
        draft.set(blue);
        var saved = RecolorLibrary.capture("Arch", draft);
        draft.audition(saved, b -> new Material("Test", b.registry(), b.metadata(), null));
        var request = draft.request(selection, null);
        int matches = 0;
        for (var row : request.rows()) for (var p : row.positions()) {
            assertEquals(p.x == 0 ? stone : red, row.source());
            matches++;
        }
        assertEquals(4, matches);
    }

    @Test
    public void temporaryAreaKeepsTheBuildingRegionsAndRedoStack() {
        Selection building = Selection.withHistory(8);
        building.commit(box, false);
        Cuboid second = new Cuboid(new BlockPos(6, 2, 0), new BlockPos(6, 1, 0));
        building.commit(second, true);
        building.activate(0);
        building.clear();
        building.undo();
        draft.tick(building, p -> red, BlockVariant::registry);
        draft.begin(RecolorSession.Task.SPLIT, building);
        assertFalse(building.canUndo());
        assertFalse(building.canRedo());
        building.commit(new Cuboid(box.min, box.min), false);
        assertTrue(draft.split(building, RecolorSession.Area.PROTECT_INSIDE));
        assertEquals(
            2,
            building.parts()
                .size());
        assertEquals(0, building.activeIndex());
        assertEquals(box, building.activeBox());
        assertEquals(
            second.cornerA,
            building.parts()
                .get(1)
                .get(0).cornerA);
        building.redo();
        assertEquals(0, building.count());
    }

    @Test
    public void previewResamplesOnlyTheEditableGradientAndMatchesTheConfirmedDraft() {
        selection.commit(box, false);
        draft.tick(selection, p -> red, BlockVariant::registry);
        draft.pattern(
            new GroupPattern(
                java.util.List.of(new GroupPattern.Stop(blue, 1), new GroupPattern.Stop(stone, 1)),
                GroupPattern.Direction.X,
                false,
                0),
            0);
        draft.begin(RecolorSession.Task.SPLIT, selection);
        selection.commit(new Cuboid(box.min, new BlockPos(1, 0, 0)), false);
        var preview = draft.areaPreview(selection);
        assertEquals(2, draft.inside(selection));
        assertSame(preview, draft.areaPreview(selection));
        assertEquals(
            2,
            preview.rows()
                .size());
        assertNull(draft.request(selection, null));
        assertTrue(draft.split(selection, draft.area()));
        assertEquals(preview, draft.request(selection, null));
    }

    @Test
    public void splitAndMergePreserveIndependentAssignments() {
        selection.commit(box, false);
        draft.tick(selection, p -> stone, BlockVariant::registry);
        draft.set(red);
        draft.begin(RecolorSession.Task.SPLIT, selection);
        selection.commit(new Cuboid(box.min, box.min), false);
        draft.tick(selection, p -> red, BlockVariant::registry);
        assertNull(draft.request(selection, null));
        assertTrue(draft.split(selection));
        assertEquals(4, selection.count());
        draft.set(blue);
        assertEquals(
            2,
            draft.request(selection, null)
                .rows()
                .size());
        var first = draft.roles()
            .get(0);
        first.locked = true;
        assertFalse(draft.merge(first));
        first.locked = false;
        assertTrue(draft.merge(first));
        assertEquals(
            4,
            draft.active()
                .count());
        assertEquals(
            2,
            draft.request(selection, null)
                .rows()
                .size());
        draft.begin(RecolorSession.Task.ISOLATE, selection);
        draft.restore(selection);
        assertEquals(
            2,
            draft.request(selection, null)
                .rows()
                .size());
    }

    @Test
    public void paletteRoundTripAndReferenceAreIndependentOfCoordinates() {
        var lines = new java.util.concurrent.atomic.AtomicReference<String[]>();
        var library = new RecolorLibrary(new String[] { "v1:bad|!" }, lines::set);
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? red : stone, BlockVariant::registry);
        draft.active().name = "Wall | 南";
        draft.set(blue);
        var palette = RecolorLibrary.capture("Blue:1", draft);
        assertTrue(library.save(palette));
        var loaded = new RecolorLibrary(lines.get(), lines::set);
        assertEquals(
            palette,
            loaded.list()
                .get(0));
        draft.reset();
        draft.active().locked = true;
        RecolorLibrary.apply(palette, draft, b -> new Material("x", b.registry(), b.metadata(), null));
        assertNull(draft.request(selection, null));
        draft.active().locked = false;
        assertEquals(
            1,
            RecolorLibrary.apply(
                palette,
                draft,
                b -> b.equals(blue) ? null : new Material("x", b.registry(), b.metadata(), null)));
        draft.begin(RecolorSession.Task.REFERENCE, selection);
        selection.commit(new Cuboid(box.min, box.min), false);
        draft.reference()
            .tick(selection, p -> blue, b -> "Blue wool");
        var sample = RecolorLibrary.capture("Reference", draft.reference());
        draft.restore(selection);
        RecolorLibrary.apply(sample, draft, b -> new Material("x", b.registry(), b.metadata(), null));
        assertEquals(
            3,
            draft.request(selection, null)
                .rows()
                .get(0)
                .positions()
                .size());
        loaded.delete(palette);
        assertEquals(0, lines.get().length);
    }

    @Test
    public void cyclingKeepsExactUnsavedBandsAndRestoresWithoutUndo() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 0 ? red : stone, b -> "Same");
        var first = RecolorLibrary.capture("Start", draft);
        draft.set(blue);
        var second = RecolorLibrary.capture("Blue", draft);
        draft.pick(box.min);
        draft.set(stone);
        var unsaved = draft.request(selection, null);
        java.util.function.Function<BlockVariant, Material> resolve = b -> new Material(
            "x",
            b.registry(),
            b.metadata(),
            null);
        draft.audition(first, resolve);
        assertNull(draft.request(selection, null));
        draft.pick(box.max);
        draft.audition(second, resolve);
        assertTrue(draft.hasDraft());
        assertEquals(
            blue,
            draft.active()
                .output());
        draft.restoreDraft();
        assertEquals(unsaved, draft.request(selection, null));
        assertFalse(draft.hasDraft());
        draft.audition(first, resolve);
        draft.set(red);
        draft.audition(second, resolve);
        draft.restoreDraft();
        assertEquals(
            red,
            draft.active()
                .output());
        draft.clear();
        assertFalse(draft.hasDraft());
    }

    @Test
    public void restoringSavedMappingsKeepsTheirNameAndPausedMixUntilEdited() {
        selection.commit(box, false);
        draft.tick(selection, p -> stone, BlockVariant::registry);
        var original = RecolorLibrary.capture("Original", draft);
        draft.append(red);
        var pattern = draft.active()
            .pattern();
        draft.useMapped();
        draft.set(blue);
        var mapped = RecolorLibrary.capture("Mapped", draft);
        draft.library.save(mapped);
        draft.saved(mapped);
        draft.audition(original, b -> new Material("Stone", b.registry(), b.metadata(), null));
        draft.restoreDraft();
        assertSame(mapped, draft.currentPalette());
        assertEquals(
            blue,
            draft.active()
                .output());
        assertEquals(pattern, draft.lastPattern());
        draft.audition(original, b -> new Material("Stone", b.registry(), b.metadata(), null));
        draft.deletePalette(mapped);
        draft.restoreDraft();
        assertNull(draft.currentPalette());
        assertEquals(
            blue,
            draft.active()
                .output());
    }

    @Test
    public void incompleteScanNeverProducesAnEdit() {
        selection.commit(box, false);
        draft.tick(selection, p -> p.x == 3 ? null : stone, BlockVariant::registry);
        assertTrue(
            draft.roles()
                .isEmpty());
        assertNull(draft.request(selection, null));
    }

    @Test
    public void sharedCellsAreGroupedWithOrdinaryBlocksAndRemainIndependent() {
        var shared = new BlockPos(1, 0, 0);
        selection.commit(box, false);
        draft.tick(selection, p -> red, BlockVariant::registry, p -> p.equals(shared) ? Set.of(red, stone) : null);
        assertEquals(5, draft.total());
        assertEquals(
            4,
            draft.active()
                .count());
        draft.set(blue);
        draft.pick(shared);
        assertEquals(
            stone,
            draft.active()
                .source());
        draft.set(red);
        var rows = draft.request(selection, null)
            .rows();
        assertEquals(3, rows.size());
        assertFalse(
            rows.get(0)
                .parts());
        assertEquals(
            3,
            rows.get(0)
                .positions()
                .size());
        for (int i = 1; i < 3; i++) {
            assertTrue(
                rows.get(i)
                    .parts());
            assertEquals(
                java.util.List.of(shared),
                rows.get(i)
                    .positions());
        }
        assertEquals(
            blue,
            rows.get(1)
                .target());
        assertEquals(
            red,
            rows.get(2)
                .target());
        draft.pick(shared);
        assertEquals(
            red,
            draft.active()
                .source());
        draft.clear();
        draft.tick(selection, p -> red, BlockVariant::registry);
        draft.set(blue);
        assertFalse(
            draft.request(selection, null)
                .rows()
                .get(0)
                .parts());
    }

    @Test
    public void rescanWaitsForUpdatedChunksAndHasABoundedDelay() {
        selection.commit(box, false);
        draft.refreshAfterEdit();
        for (int tick = 0; tick < 3; tick++) draft.tick(selection, p -> red, BlockVariant::registry);
        draft.chunkUpdated();
        for (int tick = 0; tick < 3; tick++) draft.tick(selection, p -> red, BlockVariant::registry);
        assertEquals(0, draft.total());
        draft.tick(selection, p -> blue, BlockVariant::registry);
        assertEquals(
            blue,
            draft.active()
                .source());
        draft.refreshAfterEdit();
        for (int tick = 0; tick < 20; tick++) {
            draft.chunkUpdated();
            draft.tick(selection, p -> stone, BlockVariant::registry);
        }
        assertEquals(
            stone,
            draft.active()
                .source());
    }
}
