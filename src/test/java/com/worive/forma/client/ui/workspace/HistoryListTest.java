package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.function.Consumer;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class HistoryListTest {

    @Test
    public void historyIconsDistinguishRemovalMoveAndRecolor() {
        assertSame(Icon.ERASE, HistoryList.toolIcon("Remove floating trees"));
        assertSame(Icon.ERASE, HistoryList.toolIcon("Remove unsupported blocks"));
        assertSame(Icon.TRANSFORM, HistoryList.toolIcon("Move"));
        assertSame(Icon.RECOLOR, HistoryList.toolIcon("Recolor"));
    }

    private static final Cuboid BOX = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 0, 1));
    private static final List<BuildTimeline.Entry> ENTRIES = List.of(
        new BuildTimeline.Entry("Fill", 6, 0, BOX),
        new BuildTimeline.Entry("Cleanup", 0, 1),
        new BuildTimeline.Entry("Paste", 3));

    @Test
    public void jumpShowsHowManyEditsWouldReplayInEachDirection() {
        BuildTimeline timeline = new BuildTimeline(ENTRIES, 2, -1);
        assertEquals("Undo 2 edits", HistoryList.jumpLabel(timeline, 0));
        assertEquals("Undo 1 edit", HistoryList.jumpLabel(timeline, 1));
        assertEquals("", HistoryList.jumpLabel(timeline, 2));
        assertEquals("Redo 1 edit", HistoryList.jumpLabel(timeline, 3));
    }

    @Test
    public void reversingAPartialEditCountsItEvenWhenTheCursorDoesNotMove() {
        BuildTimeline redo = new BuildTimeline(ENTRIES, 1, 1);
        assertEquals("Undo 2 edits", HistoryList.jumpLabel(redo, 0));
        assertEquals("Undo partial edit", HistoryList.jumpLabel(redo, 1));
        assertEquals("Redo 2 edits", HistoryList.jumpLabel(redo, 3));

        BuildTimeline undo = new BuildTimeline(ENTRIES, 2, 1);
        assertEquals("Undo 2 edits", HistoryList.jumpLabel(undo, 0));
        assertEquals("Redo partial edit", HistoryList.jumpLabel(undo, 2));
        assertEquals("Redo 2 edits", HistoryList.jumpLabel(undo, 3));
    }

    @Test
    public void keyboardReviewFramesTheFocusedEntryWithoutReplayingIt() {
        EditorState state = new EditorState();
        state.selection.commit(BOX, false);
        Backend backend = new Backend();
        BuildActions builds = new BuildActions(state, backend, () -> 256);
        builds.copy();
        HistoryList list = new HistoryList(builds, box -> framed = box);
        list.bounds = new Rect(0, 0, 300, 2 * HistoryList.ROW);
        Input input = new Input(list);
        list.focusCurrent(input);

        assertTrue(input.key(UiKey.RIGHT, '\0', false, false));
        assertNull(framed);
        assertEquals("Cleanup\n1 entity", list.tooltip(20, HistoryList.ROW + 5));
        input.key(UiKey.HOME, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertNull(framed);
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertSame(BOX, framed);
        assertEquals("Fill\n6 blocks  ·  3 × 1 × 2", list.tooltip(20, HistoryList.ROW + 5));
        assertNull(backend.navigation);
        input.focus(null);
        list.focusCurrent(input);
        assertEquals("Cleanup\n1 entity", list.tooltip(20, HistoryList.ROW + 5));
        assertNull(backend.navigation);
        input.key(UiKey.UP, '\0', false, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(new BuildRequest.Navigate(1), backend.navigation);
    }

    private Cuboid framed;

    private static final class Backend implements BuildBackend {

        BuildRequest navigation;

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public boolean busy() {
            return false;
        }

        @Override
        public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
            if (request instanceof BuildRequest.Copy) {
                complete.accept(new BuildResult("Copied", new BuildTimeline(ENTRIES, 2, -1), null));
            } else navigation = request;
            return true;
        }
    }
}
