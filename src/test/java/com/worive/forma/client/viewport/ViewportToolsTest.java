package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.function.Consumer;

import org.junit.Before;
import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class ViewportToolsTest {

    private static final BlockPos PIN = new BlockPos(4, 5, 6);
    private static final BlockTransform TURN = BlockTransform.NONE.rotated(1, 1)
        .mirrored(2);

    private final EditorState state = new EditorState();
    private final Backend backend = new Backend();
    private final BuildActions builds = new BuildActions(state, backend, () -> 256);
    private final ViewportTools tools = new ViewportTools(null, state, null, builds);

    private static BlockClipboard clipboard() {
        BlockPos origin = new BlockPos(0, 0, 0);
        return new BlockClipboard(
            origin,
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))),
            List.of(new Cuboid(origin, origin)));
    }

    @Before
    public void start() {
        builds.loadClipboard(clipboard());
        assertTrue(tools.beginPlacement());
        state.pasteAnchor = PIN;
        state.pasteTransform = TURN;
    }

    private GroundStamp terrain(int floor, boolean device, boolean loaded, boolean air) {
        return new GroundStamp(
            state,
            256,
            (x, y, z) -> y <= floor,
            block -> device,
            pos -> loaded,
            pos -> air,
            (mask, pos) -> false);
    }

    @Test
    public void repeatPasteUndoRestoresThePoseOnlyAfterWorldUndoSucceeds() {
        state.tool(Tool.CLIPBOARD);
        state.keepPlacing = true;
        tools.confirm();
        backend.finish(Outcome.COMPLETED, 1);
        assertTrue(builds.canRestorePaste());
        builds.undo();
        assertNull(state.pasteAnchor);
        backend.finish(Outcome.COMPLETED, 0);
        assertTrue(tools.pastePinned());
        assertEquals(PIN, state.pasteAnchor);
        assertEquals(TURN, state.pasteTransform);
    }

    @Test
    public void lateWorldUndoCannotReopenAPasteOverANewerPlacement() {
        state.tool(Tool.CLIPBOARD);
        tools.confirm();
        backend.finish(Outcome.COMPLETED, 1);
        assertTrue(builds.canRestorePaste());
        builds.undo();
        tools.cancelPlacement();
        backend.finish(Outcome.COMPLETED, 0);
        assertFalse(tools.placing());
        assertNull(state.pasteAnchor);
    }

    @Test
    public void groundStampUsesPreviewAndTurnsOnlyAfterSuccess() {
        state.pasteAnchor = null;
        state.groundMode(true);
        state.cycleTurn = true;
        GroundStamp ground = terrain(2, false, true, true);
        BlockPos preview = ground.land(builds.clipboard(), PIN)
            .anchor();
        assertEquals(new BlockPos(4, 3, 6), preview);
        assertNull(state.pasteAnchor);
        tools.targetPaste(PIN, ground);
        BuildRequest.Paste paste = (BuildRequest.Paste) backend.last;
        assertTrue(paste.emptyOnly());
        assertEquals(preview, paste.anchor());
        assertEquals(TURN, paste.transform());
        backend.finish(Outcome.BLOCKED);
        assertEquals(TURN, state.pasteTransform);
        tools.targetPaste(PIN, ground);
        backend.finish(Outcome.COMPLETED);
        assertNull(state.pasteAnchor);
        assertEquals(TURN.rotated(1, 1), state.pasteTransform);
        assertTrue(state.stamping());
        assertTrue(tools.cancelPlacement());
        assertFalse(state.followGround);
        assertFalse(state.cycleTurn);
        assertFalse(state.repeatPaste());
    }

    @Test
    public void pausedGroundStampResumesAtNextTurnOnlyAfterSuccess() {
        state.pasteAnchor = null;
        state.groundMode(true);
        state.cycleTurn = true;
        tools.targetPaste(PIN, terrain(8, false, true, true));
        assertEquals(new BlockPos(4, 9, 6), state.pasteAnchor);
        state.pausePaste(builds.clipboard());
        tools.cancelPlacement();
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.beginPlacement());
        state.resumePaste(builds.clipboard());
        assertTrue(state.followGround);
        assertTrue(state.cycleTurn);
        assertNull(state.pasteAnchor);
        assertEquals(TURN.rotated(1, 1), state.pasteTransform);
    }

    @Test
    public void invalidGroundNeverPinsOrSubmits() {
        state.pasteAnchor = null;
        state.groundMode(true);
        GroundStamp.Target blocked = terrain(2, false, true, false).land(builds.clipboard(), PIN);
        assertEquals("Destination occupied", blocked.problem());
        assertEquals(
            terrain(2, false, true, true).land(builds.clipboard(), PIN)
                .anchor(),
            blocked.anchor());
        for (GroundStamp terrain : List.of(
            terrain(-1, false, true, true),
            terrain(255, false, true, true),
            terrain(2, true, true, true),
            terrain(2, false, false, true),
            terrain(2, false, true, false))) {
            tools.targetPaste(PIN, terrain);
            assertTrue(
                tools.placementStatus()
                    .contains("Skipped"));
            assertNull(state.pasteAnchor);
            tools.confirm();
        }
        state.globalMask.solid = true;
        tools.targetPaste(PIN, terrain(2, false, true, true));
        assertTrue(
            tools.placementStatus()
                .contains("Mask"));
        state.pasteAir = true;
        tools.targetPaste(PIN, terrain(2, false, true, true));
        assertTrue(
            tools.placementStatus()
                .contains("regular Paste"));
        assertEquals(0, backend.submissions);
    }

    @Test
    public void groundModePreservesRepeatPreferenceAndNeverCyclesTiltedBuilds() {
        state.keepPlacing = true;
        state.groundMode(true);
        state.cycleTurn = true;
        BlockTransform tilt = TURN.rotated(0, 1);
        assertEquals(tilt, EditorState.nextTurn(tilt, true));
        state.stampMode(true);
        assertFalse(state.followGround);
        assertFalse(state.cycleTurn);
        tools.cancelPlacement();
        assertTrue(state.keepPlacing);
    }

    @Test
    public void confirmationNeverPinsAFloatingClipboard() {
        state.pasteAnchor = null;
        tools.confirm();
        assertNull(state.pasteAnchor);
        assertTrue(tools.placing());
        assertEquals(0, backend.submissions);
    }

    @Test
    public void catalogMirrorCarriesIntoPreviewAndCancelClearsIt() {
        assertTrue(tools.cancelPlacement());
        state.pasteTransform = BlockTransform.NONE.mirrored(0);
        assertTrue(tools.beginPlacement());
        assertEquals(BlockTransform.NONE.mirrored(0), state.pasteTransform);
        state.pasteAnchor = PIN;
        assertTrue(tools.cancelPlacement());
        assertTrue(state.pasteTransform.identity());
    }

    @Test
    public void leavingClipboardBeforePreviewClearsPendingCatalogMirror() {
        tools.cancelPlacement();
        state.pasteTransform = TURN;
        assertFalse(tools.cancelPlacement());
        assertTrue(state.pasteTransform.identity());
        state.pasteTransform = TURN;
        tools.leaveWorkspace();
        assertTrue(tools.beginPlacement());
        assertTrue(state.pasteTransform.identity());
    }

    @Test
    public void closingTheWorkspaceEndsThePreviewAndKeepsTheClipboard() {
        BlockClipboard source = builds.clipboard();
        state.keepPlacing = true;
        tools.leaveWorkspace();

        assertFalse(tools.placing());
        assertNull(state.pasteAnchor);
        assertTrue(state.pasteTransform.identity());
        assertSame(source, builds.clipboard());
        assertTrue(builds.canPaste());
        assertEquals(0, backend.submissions);
        assertFalse(new ViewportTools(null, state, null, builds).placing());
    }

    @Test
    public void stampGridStartsOnSuccessAndSnapsByTurnedFootprintAtTheAimedHeight() {
        var origin = new BlockPos(0, 0, 0);
        var clipboard = new BlockClipboard(
            new BlockPos(2, 0, 1),
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))));
        builds.loadClipboard(clipboard);
        state.stampMode(true);
        state.pasteAnchor = state.pasteAnchorAt(clipboard, PIN);
        tools.confirm();
        backend.finish(Outcome.BLOCKED);
        assertNull(state.stampOrigin);
        tools.confirm();
        backend.finish(Outcome.COMPLETED);
        assertTrue(state.stamping());
        assertEquals(PIN, state.stampOrigin);
        BlockPos anchor = state.pasteAnchorAt(clipboard, new BlockPos(1, 21, 10));
        Cuboid span = clipboard.span(anchor);
        assertEquals(new BlockPos(0, 21, 9), TURN.apply(span, span).min);
        assertTrue(tools.cancelPlacement());
        assertNull(state.stampOrigin);
        assertFalse(state.stampGrid);
        assertFalse(state.keepPlacing);
    }

    @Test
    public void stampGridRequiresConfirmationForDataEntitiesAndAir() {
        var block = new BlockClipboard.Cell(PIN, new BlockVariant("minecraft:chest", 0), new byte[] { 1 });
        var entity = new BlockClipboard.Entity(0, 0, 0, new byte[] { 1 });
        var source = BlockClipboard.imported(PIN, List.of(block), java.util.Set.of(), List.of(entity));
        builds.loadClipboard(source);
        state.stampMode(true);
        tools.confirm();
        backend.finish(Outcome.COMPLETED);
        assertFalse(state.stamping());
        state.blockEntities = BuildRequest.BlockEntities.SKIP;
        assertTrue(state.stamping());
        state.entities = BuildRequest.Entities.INCLUDE;
        assertFalse(state.stamping());
        state.entities = BuildRequest.Entities.SKIP;
        state.pasteAir = true;
        assertFalse(state.stamping());
        builds.loadClipboard(clipboard());
        assertFalse(state.stampGrid);
        assertNull(state.stampOrigin);
    }

    @Test
    public void singleWaitsForSuccessAndCanRetryARefusal() {
        assertFalse(state.keepPlacing);
        tools.confirm();
        tools.confirm();
        assertEquals(1, backend.submissions);
        assertTrue(tools.pastePinned());
        backend.finish(Outcome.BLOCKED);
        assertSame(PIN, state.pasteAnchor);
        assertSame(TURN, state.pasteTransform);
        tools.confirm();
        backend.finish(Outcome.COMPLETED);
        assertFalse(tools.placing());
        assertNull(state.pasteAnchor);
        assertTrue(state.pasteTransform.identity());
    }

    @Test
    public void repeatKeepsThePinForEveryIncompleteResult() {
        state.keepPlacing = true;
        for (Outcome outcome : List.of(Outcome.UNCHANGED, Outcome.BLOCKED, Outcome.STOPPED, Outcome.PARTIAL)) {
            tools.confirm();
            backend.finish(outcome);
            assertTrue(tools.pastePinned());
            assertSame(PIN, state.pasteAnchor);
            assertSame(TURN, state.pasteTransform);
        }
    }

    @Test
    public void repeatResumesAimingAndRespectsNewerSelections() {
        state.keepPlacing = state.pasteSelectResult = state.pasteAir = true;
        Material material = new Material("Dirt", "minecraft:dirt", 0, null);
        state.material = material;
        state.globalMask.blocks.add(new EditorState.MatchEntry(material));
        tools.confirm();
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.placing());
        assertNull(state.pasteAnchor);
        assertSame(TURN, state.pasteTransform);
        assertSame(material, state.material);
        assertTrue(state.pasteAir);
        assertEquals(1, state.globalMask.blocks.size());
        assertEquals(PIN, state.selection.activeBox().min);
        tools.confirm();
        assertEquals(1, backend.submissions);
        state.pasteAnchor = new BlockPos(10, 5, 6);
        tools.confirm();
        state.selection.clear();
        backend.finish(Outcome.COMPLETED);
        assertEquals(0, state.selection.count());
        assertNull(state.pasteAnchor);
        assertTrue(tools.placing());
        assertTrue(tools.cancelPlacement());
        assertFalse(tools.placing());
    }

    @Test
    public void undoBackToTheSubmittedPoseStillProtectsTheNewerDraft() {
        tools.confirm();
        assertTrue(tools.transform.rotateMove());
        state.pasteHistory.navigate(true);
        assertSame(PIN, state.pasteAnchor);
        assertSame(TURN, state.pasteTransform);
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.pastePinned());
        assertTrue(state.pasteHistory.canNavigate(false));
        tools.cancelPlacement();
        assertFalse(state.pasteHistory.canNavigate(false));
    }

    @Test
    public void successfulSubmissionRetiresOnlyItsOwnPausedDraft() {
        tools.confirm();
        state.pausePaste(builds.clipboard());
        tools.cancelPlacement();
        backend.finish(Outcome.COMPLETED);
        assertFalse(state.hasPasteDraft(builds.clipboard()));

        start();
        tools.confirm();
        tools.transform.rotateMove();
        state.pausePaste(builds.clipboard());
        tools.cancelPlacement();
        backend.finish(Outcome.COMPLETED);
        assertTrue(state.hasPasteDraft(builds.clipboard()));
        assertTrue(tools.beginPlacement());
        state.resumePaste(builds.clipboard());
        assertTrue(state.pasteHistory.canNavigate(true));
        state.pasteHistory.navigate(true);
        assertSame(TURN, state.pasteTransform);
    }

    @Test
    public void repeatStartsFreshOnlyOnSuccess() {
        state.keepPlacing = true;
        state.pasteHistory.move(new BlockPos(8, 9, 10));
        tools.confirm();
        backend.finish(Outcome.BLOCKED);
        assertTrue(state.pasteHistory.canNavigate(true));
        tools.confirm();
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.placing());
        assertFalse(state.pasteHistory.canNavigate(true));
        assertNull(state.pasteAnchor);
        state.pasteHistory.move(PIN);
        state.pasteHistory.navigate(true);
        assertNull(state.pasteAnchor);
        assertSame(TURN, state.pasteTransform);
    }

    @Test
    public void lateSuccessCannotDiscardANewerPinOrTurn() {
        tools.confirm();
        state.pasteAnchor = new BlockPos(4, 5, 6);
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.pastePinned());
        tools.confirm();
        state.pasteTransform = BlockTransform.NONE;
        backend.finish(Outcome.COMPLETED);
        assertTrue(tools.pastePinned());
    }

    @Test
    public void lateSuccessCannotResumeCancelledPlacementOrDiscardReplacedClipboard() {
        state.keepPlacing = true;
        tools.confirm();
        assertTrue(tools.cancelPlacement());
        backend.finish(Outcome.COMPLETED);
        assertFalse(tools.placing());
        assertNull(state.pasteAnchor);
        start();
        tools.confirm();
        builds.loadClipboard(clipboard());
        backend.finish(Outcome.COMPLETED);
        assertSame(PIN, state.pasteAnchor);
        assertSame(TURN, state.pasteTransform);
    }

    private static final class Backend implements BuildBackend {

        BuildRequest last;
        int submissions;
        Consumer<BuildResult> complete;

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public boolean busy() {
            return complete != null;
        }

        @Override
        public boolean submit(BuildRequest request, Consumer<BuildResult> callback, Runnable failed) {
            last = request;
            submissions++;
            complete = callback;
            return true;
        }

        void finish(Outcome outcome) {
            finish(outcome, -1);
        }

        void finish(Outcome outcome, int position) {
            BuildTimeline timeline = position < 0 ? BuildTimeline.EMPTY
                : new BuildTimeline(List.of(new BuildTimeline.Entry("Paste", 1)), position, -1);
            Consumer<BuildResult> callback = complete;
            complete = null;
            callback.accept(new BuildResult("", timeline, null, outcome == Outcome.COMPLETED, outcome));
        }
    }
}
