package com.worive.forma.client.ui.workspace;

import static com.worive.forma.client.editor.ToolPreferences.Interface.DEFAULT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.GroupPattern;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialColors;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.RecolorLibrary;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.editor.ToolPreferences.ViewportPart;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.WorldControls;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.api.WorldProperties.Weather;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;
import com.worive.forma.common.core.Terrain;

public class WorkspaceTest {

    private final EditorState state = new EditorState();
    private final Material material = new Material("Stone", "minecraft:stone", 0, null);
    private final Material bricks = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
    private final Material mossy = new Material("Mossy stone bricks", "minecraft:stonebrick", 1, null);
    private final Backend backend = new Backend();
    private final BuildActions builds = new BuildActions(state, backend, () -> 256);
    private SchematicImport schematic;
    private int deletions;
    private int pasteStarts;
    private int completedEdits;
    private Cuboid framed;
    private String placement = "";
    private static final String VERSION = "1.0.0";
    private final WorldActions world = new WorldActions();
    private final ToolPreferences preferences = new ToolPreferences();
    private final Workspace workspace = new Workspace(
        new Host(),
        state,
        builds,
        world,
        Arrays.asList(material, bricks, mossy),
        preferences,
        Collections.emptyList(),
        null,
        VERSION);

    @Test
    public void shareSectionThroughMenusWithoutEditingTheWorld() {
        var clipboard = new TextEdit.Clipboard() {

            String text = "";

            public String read() {
                return text;
            }

            public void write(String value) {
                text = value;
            }
        };
        var ui = new Workspace(
            new Host(),
            state,
            builds,
            world,
            List.of(material, bricks),
            preferences,
            List.of(),
            clipboard,
            VERSION);
        BlockPos zero = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(zero, zero), false);
        var clip = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, material.block())));
        backend.result = new BuildResult("Copied", BuildTimeline.EMPTY, clip);
        builds.repeatSelection(List.of(material), () -> true, () -> ui.selectTool(Tool.SHAPE), bounds -> {});
        BuildRequest capture = backend.last;
        state.renameSectionRole(material.block(), "Frame");
        state.changeSectionMaterial(material.block(), bricks.block());
        ui.layout(1280, 720);
        clickControl(ui, label("Schematics"), 0);
        clickControl(ui, label("Copy section code"), 0);
        assertTrue(
            clipboard.read()
                .startsWith("Forma/S3:"));
        state.clearShape();
        ui.selectTool(Tool.BOX);
        state.selection.clear();
        BlockPos at = new BlockPos(24, 56, 35);
        state.selection.commit(new Cuboid(at, at), false);
        ui.layout(1280, 720);
        clickControl(ui, label("Schematics"), 0);
        clickControl(ui, label("Preview section code"), 0);
        assertTrue(state.editingSection());
        assertEquals(at, state.shapePin);
        assertEquals(
            "Frame",
            state.section()
                .roles()
                .get(material.block()));
        assertEquals(
            bricks.block(),
            state.section()
                .output(material.block()));
        assertSame(capture, backend.last);
    }

    @Test
    public void sectionRowsPageByOriginalVariantAndRemainAccessibleWhenMerged() {
        List<Material> wool = new ArrayList<>();
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Material m = new Material("Wool " + i, "minecraft:wool", i, null);
            wool.add(m);
            cells.add(new BlockClipboard.Cell(new BlockPos(0, i, 0), m.block()));
        }
        var ui = new Workspace(
            new Host(),
            state,
            builds,
            world,
            wool,
            preferences,
            Collections.emptyList(),
            null,
            VERSION);
        BlockPos top = new BlockPos(0, 6, 0);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), top), false);
        backend.result = new BuildResult("Copied", BuildTimeline.EMPTY, new BlockClipboard(top, cells));
        builds.repeatSelection(wool, () -> true, () -> ui.selectTool(Tool.SHAPE), bounds -> {});
        ui.layout(1920, 1080);
        assertEquals(1, controls(ui, label("Wool 0")).size());
        assertTrue(controls(ui, label("Wool 5")).isEmpty());
        clickControl(ui, help("Next section materials"), 0);
        ui.layout(1920, 1080);
        assertEquals(1, controls(ui, label("Wool 6")).size());
        state.changeSectionMaterial(
            wool.get(5)
                .block(),
            wool.get(6)
                .block());
        ui.layout(1920, 1080);
        assertEquals(2, controls(ui, label("Wool 6")).size());
        clickControl(ui, help("Restore Wool 5 in this group"), 0);
        ui.layout(1920, 1080);
        assertTrue(
            state.section()
                .substitutions()
                .isEmpty());
        clickControl(ui, help("Previous section materials"), 0);
        ui.layout(1920, 1080);
        assertTrue(controls(ui, label("Wool 5")).isEmpty());
    }

    @Test
    public void paletteHistoryStopsAtTheDraftEvenWithWorldHistoryAndClearsOnCancel() {
        BlockPos zero = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(zero, zero), false);
        var timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 2)), 1, -1);
        var clip = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, material.block())));
        backend.result = new BuildResult("Copied", timeline, clip);
        builds.repeatSelection(List.of(material), () -> true, () -> workspace.selectTool(Tool.SHAPE), bounds -> {});
        assertTrue(state.editingSection());
        BuildRequest copy = backend.last;
        state.changeSectionMaterial(material.block(), bricks.block());
        state.changeSectionMaterial(material.block(), bricks.block());
        workspace.selectTool(Tool.BOX);
        assertTrue(
            workspace.toastTexts()
                .contains("Section paused"));
        workspace.selectTool(Tool.SHAPE);
        assertFalse(
            workspace.toastTexts()
                .contains("Section paused"));
        workspace.undo();
        assertTrue(
            state.section()
                .substitutions()
                .isEmpty());
        workspace.undo();
        assertSame(copy, backend.last);
        workspace.redo();
        assertEquals(
            bricks.block(),
            state.section()
                .output(material.block()));
        workspace.undo();
        state.changeSectionMaterial(material.block(), mossy.block());
        assertFalse(state.canNavigateMaterials(false));
        workspace.redo();
        assertSame(copy, backend.last);
        state.clearShape();
        builds.repeatSelection(List.of(material), () -> true, () -> workspace.selectTool(Tool.SHAPE), bounds -> {});
        assertTrue(state.editingSection());
        assertFalse(state.canNavigateMaterials(true));
        assertFalse(state.canNavigateMaterials(false));
    }

    @Test
    public void rapidEditsKeepOnlyCurrentActionAndLeaveUnrelatedNoticesAlone() {
        Toasts notices = new Toasts();
        notices.push(Toasts.Kind.SUCCESS, "Saved schematic", null, null);
        notices.result(Toasts.Kind.WARNING, "Stopped", "Resume", () -> {});
        notices.result(Toasts.Kind.WARNING, "Stopped", "Resume", () -> {});
        notices.result(Toasts.Kind.SUCCESS, "Placed", "Undo", () -> {});
        notices.result(Toasts.Kind.INFO, "Copied", "Paste", () -> {});
        assertEquals(List.of("Saved schematic", "Stopped", "Copied"), notices.texts());
        assertEquals(
            4,
            notices.childrenView()
                .size());
        assertEquals(
            "Paste",
            ((Button) notices.childrenView()
                .get(3)).label.get());
    }

    @Test
    public void aHintDoesNotEvictUndoFromAFullStackOfNotices() {
        Toasts notices = new Toasts();
        notices.push(Toasts.Kind.WARNING, "Deleted layers", null, null);
        notices.push(Toasts.Kind.WARNING, "Deleted bricks", null, null);
        notices.result(Toasts.Kind.SUCCESS, "Recolored", "Undo world edit", () -> {});
        notices.push(Toasts.Kind.INFO, "No color changes left", null, null);
        assertEquals(List.of("Deleted bricks", "Recolored", "No color changes left"), notices.texts());
    }

    @Test
    public void roadPinsResumeWithTheirOwnUndoAndRedo() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        state.material = bricks;
        var filled = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 2)), 1, -1);
        backend.result = new BuildResult("Filled", filled, null, true);
        builds.fill();
        workspace.selectTool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.ROAD);
        for (int i = 0; i < 5; i++) state.addPathPoint(new BlockPos(i, 70, i));
        state.focusPathPin(2);
        state.setFocusedPinMaterial(mossy);
        state.setFocusedPinStrength(true, 132);
        var pins = state.pathPoints;
        workspace.selectTool(Tool.INSPECT);
        assertFalse(state.shapePinned());
        state.material = mossy;
        workspace.selectTool(Tool.BOX);
        workspace.selectTool(Tool.SHAPE);
        assertEquals(pins, state.pathPoints);
        assertEquals(2, state.focusedPin);
        assertSame(bricks, state.material);
        state.beginPinDrag();
        state.moveFocusedPin(new BlockPos(3, 70, 2));
        state.moveFocusedPin(new BlockPos(4, 70, 2));
        state.finishPinDrag(false);
        var moved = state.pathPoints;
        workspace.undo();
        assertEquals(pins, state.pathPoints);
        state.setPathMode(false);
        assertTrue(state.pausedPath());
        assertFalse(state.shapePinned());
        state.material = mossy;
        state.shapePin = new BlockPos(4, 70, 5);
        state.clearVisibleShape();
        workspace.selectTool(Tool.FILL);
        workspace.selectTool(Tool.SHAPE);
        assertFalse(state.pathMode);
        state.setPathMode(true);
        assertEquals(pins, state.pathPoints);
        assertEquals(2, state.focusedPin);
        assertSame(bricks, state.material);
        assertEquals(EditorState.PathStyle.ROAD, state.pathStyle());
        workspace.redo();
        assertEquals(moved, state.pathPoints);
        state.discardShapePreview();
        assertEquals(moved.size(), state.restorablePinCount());
        workspace.undo();
        assertEquals(moved, state.pathPoints);
        assertEquals(2, state.focusedPin);
        workspace.redo();
        assertTrue(state.pathPoints.isEmpty());
        workspace.selectTool(Tool.BOX);
        assertFalse(state.pausedPath());
        workspace.selectTool(Tool.SHAPE);
        workspace.undo();
        assertEquals(moved, state.pathPoints);
        assertTrue(backend.last instanceof BuildRequest.Fill);
        for (int i = 0; i < 12; i++) workspace.undo();
        assertTrue(state.pathPoints.isEmpty());
        assertTrue(backend.last instanceof BuildRequest.Fill);
        workspace.redo();
        assertEquals(1, state.pathPoints.size());
        state.clearShape();
        workspace.selectTool(Tool.INSPECT);
        workspace.selectTool(Tool.SHAPE);
        assertFalse(state.editingPins());
    }

    @Test
    public void showBlockFramesTheConflictWithoutChangingTheSelectionOrHistory() {
        var selection = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        var conflict = new BlockPos(1, 0, 0);
        state.selection.commit(selection, false);
        state.material = bricks;
        backend.result = new BuildResult(
            "Blocked",
            BuildTimeline.EMPTY,
            null,
            false,
            BuildResult.Outcome.BLOCKED,
            conflict);
        builds.fill();
        workspace.tick();
        workspace.layout(960, 540);
        assertTrue(framed == null);
        clickControl(workspace, label("Show block"), 0);
        assertEquals(conflict, framed.min);
        assertEquals(conflict, framed.max);
        assertEquals(2, state.selection.count());
        assertEquals(0, completedEdits);
        assertTrue(backend.last instanceof BuildRequest.Fill);
    }

    @Test
    public void editFeedbackFollowsCompletedWritesAndHistoryOnce() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        state.material = bricks;
        var entries = List.of(new BuildTimeline.Entry("Fill", 2));
        var filled = new BuildTimeline(entries, 1, -1);
        backend.result = new BuildResult("Filled", filled, null, true);
        builds.fill();
        workspace.tick();
        workspace.tick();
        assertEquals(1, completedEdits);
        backend.result = new BuildResult("Undid", new BuildTimeline(entries, 0, -1), null);
        builds.undo();
        workspace.tick();
        assertEquals(List.of("Undid"), workspace.toastTexts());
        backend.result = new BuildResult("Redid", filled, null);
        builds.redo();
        workspace.tick();
        backend.result = new BuildResult("Unchanged", filled, null, false, BuildResult.Outcome.UNCHANGED);
        builds.fill();
        workspace.tick();
        backend.result = null;
        builds.fill();
        workspace.tick();
        assertEquals(3, completedEdits);
        assertEquals(List.of("A world edit is already queued"), workspace.toastTexts());
    }

    @Test
    public void defaultBoxOffersGuideUntilDismissedAndHonorsHiddenHints() {
        assertEquals("Choose two corners", workspace.activeHint());
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, label("Guide first edit")).size());
        workspace
            .restoreInterface(new ToolPreferences.Interface(1, 356, 7, false, false, 75, 4, false, DEFAULT.viewport()));
        workspace.layout(680, 410);
        assertTrue(controls(workspace, label("Guide first edit")).isEmpty());
        workspace.restoreInterface(ToolPreferences.Interface.DEFAULT);
        workspace.layout(680, 410);
        clickControl(workspace, help("Dismiss hint"), 0);
        workspace.selectTool(Tool.BOX);
        workspace.layout(1920, 1080);
        assertEquals("", workspace.activeHint());
        assertTrue(controls(workspace, label("Guide first edit")).isEmpty());
    }

    @Test
    public void scaleReportsTheWindowLimitWithoutReplacingThePreferredSize() {
        workspace.scaleStep(3);
        assertEquals(0.85, workspace.scale(854, 480), 0.001);
        assertEquals(1.0, workspace.scale(1020, 615), 0.001);
        assertEquals(1.3, workspace.scale(1280, 720), 0.001);
        assertEquals("Using 130% to fit this window", workspace.scaleNotice());
        assertEquals(1.3, workspace.scale(1439, 900), 0.001);
        assertEquals(1.3, workspace.scale(1920, 809), 0.001);
        assertEquals(1.5, workspace.scale(1440, 810), 0.001);
        assertEquals(1.5, workspace.scale(1920, 1080), 0.001);
        assertEquals("", workspace.scaleNotice());
    }

    @Test
    public void emptySelectionGivesTheToolSpaceWithoutForgettingTheFoldState() {
        workspace.selectTool(Tool.SHAPE);
        workspace.layout(680, 410);
        Predicate<Widget> tool = help("Collapse Shape & Path");
        int top = controls(workspace, tool).get(0).y;
        assertEquals(workspace.viewport().y, top);
        Rect place = controls(workspace, label("Place shape")).get(0);
        Cuboid region = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        state.selection.commit(region, false);
        workspace.layout(680, 410);
        assertTrue(controls(workspace, tool).get(0).y > top);
        assertEquals(place.y, controls(workspace, label("Place shape")).get(0).y);
        clickControl(workspace, help("Collapse Selection"), 0);
        state.clearSelection();
        workspace.layout(680, 410);
        assertEquals(top, controls(workspace, tool).get(0).y);
        state.selection.commit(region, false);
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, help("Expand Selection")).size());
    }

    @Test
    public void shortStackInspectorShowsSkipAirAndScrollsFromTheGutter() {
        BlockPos origin = new BlockPos(0, 64, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        workspace.selectTool(Tool.STACK);
        state.stackMode = EditorState.StackMode.REVOLVE;
        workspace.layout(680, 410);
        Rect apply = controls(workspace, label("Revolve selection")).get(0);
        assertEquals(26, controls(workspace, label("Skip air")).get(0).height);
        assertTrue(controls(workspace, help("Expand History")).isEmpty());
        workspace.input.down(676, 42, 0);
        workspace.input.up(676, 310, 0);
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, help("Expand History")).size());
        assertEquals(apply.y, controls(workspace, label("Revolve selection")).get(0).y);
        assertTrue(workspace.input.key(UiKey.HOME, '\0', false, false));
        workspace.layout(680, 410);
        assertTrue(controls(workspace, help("Expand History")).isEmpty());
        assertTrue(workspace.input.key(UiKey.END, '\0', false, false));
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, help("Expand History")).size());
        clickControl(workspace, help("Expand History"), 0);
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, w -> w instanceof HistoryList).size());
        assertEquals(apply.y, controls(workspace, label("Revolve selection")).get(0).y);
    }

    @Test
    public void tabRevealsClippedShapeModeInTheSectionAndWheelCanScrollItAwayAgain() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.heights[1] = 100;
        Workspace editor = withLayout(saved);
        editor.selectTool(Tool.SHAPE);
        editor.layout(1280, 720);
        Predicate<Widget> mode = help("Pin a flat or 3D shape");
        Rect button = controls(editor, mode).get(0);
        editor.scroll(button.x, button.y, -1);
        editor.layout(1280, 720);
        int clipped = controls(editor, mode).get(0).height;
        assertTrue(clipped < button.height);

        tabTo(editor, mode, false);
        editor.layout(1280, 720);
        assertEquals(button.height, controls(editor, mode).get(0).height);
        editor.scroll(button.x, button.y, -1);
        editor.layout(1280, 720);
        editor.layout(1280, 720);
        assertTrue(controls(editor, mode).isEmpty());
    }

    @Test
    public void tabRevealsTheFirstClippedRowInTheScrolledInspector() {
        BlockPos origin = new BlockPos(0, 64, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        workspace.selectTool(Tool.SHAPE);
        workspace.layout(680, 410);
        Predicate<Widget> mode = help("Pin a flat or 3D shape");
        Rect button = controls(workspace, mode).get(0);
        workspace.scroll(button.x, button.y, -4);
        workspace.layout(680, 410);
        assertTrue(controls(workspace, mode).get(0).height < button.height);
        tabTo(workspace, mode, false);
        workspace.layout(680, 410);
        assertEquals(button.height, controls(workspace, mode).get(0).height);
    }

    @Test
    public void shiftTabRevealsTheBottomOfAClippedClipboardButton() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.visible.add(WorkspaceLayout.Resource.CLIPBOARD);
        saved.move(WorkspaceLayout.Resource.CLIPBOARD, WorkspaceLayout.Side.FLOAT, null);
        saved.floating = new Rect(0, 0, 300, 150);
        Workspace editor = withLayout(saved);
        editor.layout(1280, 720);
        Predicate<Widget> browse = label("Browse schematics…");
        assertEquals(16, controls(editor, browse).get(0).height);
        tabTo(editor, browse, true);
        editor.layout(1280, 720);
        assertEquals(26, controls(editor, browse).get(0).height);
    }

    private Workspace withLayout(WorkspaceLayout saved) {
        preferences.saveLayout(0, saved.encode());
        return new Workspace(
            new Host(),
            state,
            builds,
            world,
            Arrays.asList(material, bricks, mossy),
            preferences,
            Collections.emptyList(),
            null,
            VERSION);
    }

    private static void tabTo(Workspace editor, Predicate<Widget> target, boolean reverse) {
        editor.input.focus(null);
        int limit = controls(editor, widget -> true).size();
        for (int i = 0; i < limit; i++) {
            editor.input.key(UiKey.TAB, '\0', reverse, false);
            if (target.test(editor.input.focusedWidget())) return;
            Rect screen = editor.input.screen();
            editor.layout(screen.width, screen.height);
        }
        throw new AssertionError("Control missing from Tab order\n" + editor.input.inspect());
    }

    @Test
    public void shortInspectorScrollsThroughMaterialAndHistoryAboveThePinnedAction() {
        workspace.selectTool(Tool.SHAPE);
        workspace.layout(680, 410);
        Rect place = controls(workspace, label("Place shape")).get(0);
        assertTrue(controls(workspace, help("Expand History")).isEmpty());
        workspace.scroll(460, 160, -20);
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, help("Choose a block from the palette")).size());
        assertTrue(
            controls(workspace, help("Expand History")).get(0)
                .bottom() < place.y);
        assertEquals(place.y, controls(workspace, label("Place shape")).get(0).y);
    }

    @Test
    public void previewOpacityUsesTheVisibleComparisonButtonAndSavedRange() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        workspace.layout(1920, 1080);
        Rect compare = controls(workspace, label("Show original")).get(0);
        workspace.input.move(compare.x + 5, compare.y + 5);
        assertFalse(workspace.scrollPreviewOpacity(1));
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 2, true, false);
        assertFalse(workspace.scrollPreviewOpacity(1));
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 2, false, false);
        assertTrue(workspace.scrollPreviewOpacity(-1));
        assertEquals(70, state.previewOpacity);
        assertTrue(
            workspace.input.tooltip()
                .contains("70%"));
        assertTrue(workspace.scrollPreviewOpacity(-20));
        assertEquals(25, state.previewOpacity);
        assertTrue(workspace.scrollPreviewOpacity(20));
        assertEquals(100, state.previewOpacity);
        workspace.saveInterface();
        assertEquals(100, preferences.appearance.opacity());
        state.original = true;
        assertFalse(workspace.scrollPreviewOpacity(-1));
        state.original = false;
        workspace.toggleShortcuts();
        assertFalse(workspace.scrollPreviewOpacity(-1));
        workspace.toggleShortcuts();
        workspace.input.move(20, 20);
        assertFalse(workspace.scrollPreviewOpacity(-1));
        assertEquals(100, state.previewOpacity);
        assertTrue(backend.last == null);
    }

    @Test
    public void roadGuideLeavesUnfinishedEditsAndRoadPinsAlone() {
        workspace.layout(1280, 720);
        state.first = new BlockPos(2, 4, 6);
        clickControl(workspace, label("File"), 0);
        clickControl(workspace, label("Road guide"), 0);
        assertEquals(new BlockPos(2, 4, 6), state.first);
        assertEquals(Tool.BOX, state.tool);
        state.cancelCorner();
        clickControl(workspace, label("Road guide"), 0);
        assertEquals(Tool.SHAPE, state.tool);
        assertTrue(state.pathMode);
        assertEquals(EditorState.PathStyle.ROAD, state.pathStyle());
        state.material = bricks;
        state.addPathPoint(new BlockPos(0, 5, 0));
        state.addPathPoint(new BlockPos(5, 5, 0));
        workspace.layout(680, 410);
        Rect change = controls(workspace, label("Change block")).get(0);
        Rect end = controls(workspace, label("End guide")).get(0);
        assertTrue(change.right() <= end.x && end.right() <= 680);
        assertTrue(end.bottom() <= workspace.viewport().y);
        assertTrue(controls(workspace, label("Fill")).isEmpty());
        clickControl(workspace, label("End guide"), 0);
        workspace.layout(680, 410);
        assertTrue(controls(workspace, label("End guide")).isEmpty());
        assertTrue(state.shapeReady());
        assertTrue(backend.last == null);
    }

    @Test
    public void switchingAwayFromRoadEndsTheGuide() {
        workspace.layout(1280, 720);
        clickControl(workspace, label("File"), 0);
        clickControl(workspace, label("Road guide"), 0);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, label("End guide")).size());
        state.setPathStyle(EditorState.PathStyle.PATH);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, label("End guide")).isEmpty());
    }

    @Test
    public void completedGuideKeepsUndoAwayFromTheCommitTarget() {
        for (int width : new int[] { 680, 1920 }) {
            WorkspaceTest fixture = new WorkspaceTest();
            fixture.completeAndClickAgain(width, width == 680 ? 410 : 1080);
        }
    }

    private void completeAndClickAgain(int width, int height) {
        workspace.layout(width, height);
        clickControl(workspace, label("Guide first edit"), 0);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 2, false, false);
        backend.result = new BuildResult(
            "Filled 2 blocks",
            new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 2)), 1, -1),
            null,
            true);
        workspace.layout(width, height);
        Rect apply = controls(workspace, label("Fill 2")).get(0);
        clickControl(workspace, label("Fill 2"), 0);
        workspace.tick();
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 0, false, false);
        workspace.layout(width, height);
        Rect receipt = controls(workspace, label("Filled")).get(0);
        assertEquals(apply.x, receipt.x);
        assertEquals(apply.width, receipt.width);
        assertTrue(controls(workspace, label("Fill 0")).isEmpty());
        assertTrue(
            controls(workspace, label("Undo first edit")).get(0)
                .right() <= apply.x);
        backend.last = null;
        click(apply.x + apply.width / 2, apply.y + 8);
        workspace.applyRegionTool();
        assertNull(backend.last);
        if (width == 680) {
            clickControl(workspace, label("Undo first edit"), 0);
            assertTrue(backend.last instanceof BuildRequest.Navigate);
        } else {
            clickControl(workspace, label("Done"), 0);
            workspace.layout(width, height);
            assertEquals(Tool.BOX, state.tool);
            assertEquals(2, state.selection.count());
            assertEquals(1, controls(workspace, label("Select another area")).size());
            assertEquals(1, controls(workspace, label("Change block")).size());
            assertNull(backend.last);
        }
    }

    @Test
    public void completedBoxOffersNextActionsWithoutCommittingAnEdit() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 0, 4)), false);
        for (String action : List.of("Fill…", "Replace…", "Move…", "Copy")) {
            workspace.selectTool(Tool.BOX);
            workspace.layout(680, 410);
            assertEquals(1, controls(workspace, label("New")).size());
            clickControl(workspace, label(action), 0);
            if (action.equals("Copy")) {
                assertTrue(backend.last instanceof BuildRequest.Copy);
                assertEquals(Tool.BOX, state.tool);
            } else {
                assertNull(backend.last);
                if (action.equals("Move…")) assertEquals(Tool.MOVE, state.tool);
                else {
                    assertEquals(Tool.FILL, state.tool);
                    assertEquals(action.equals("Replace…"), state.replacing);
                    assertTrue(workspace.input.popupOpen());
                    workspace.dismissInput();
                }
            }
        }
    }

    @Test
    public void dismissingTheInitialPickerRestoresSettingsAndKeepsApplyAwayFromChoose() {
        workspace.layout(1280, 720);
        clickControl(workspace, label("Guide first edit"), 0);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        state.material = bricks;
        state.weightedFill = state.replacing = true;
        for (int width : new int[] { 680, 1280 }) {
            workspace.layout(width, width == 680 ? 410 : 720);
            Rect choose = controls(workspace, label("Choose fill block")).get(0);
            clickControl(workspace, label("Choose fill block"), 0);
            workspace.dismissInput();
            workspace.layout(width, width == 680 ? 410 : 720);
            assertEquals(Tool.BOX, state.tool);
            assertTrue(state.weightedFill && state.replacing);
            assertEquals(bricks, state.material);
            assertNull(backend.last);
            assertEquals(choose.x, controls(workspace, label("Choose fill block")).get(0).x);
        }
    }

    @Test
    public void guideKeepsReviewActionsSeparateAndUsesTheInspectorGuard() {
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Guide first edit"), 0);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        workspace.restoreInterface(
            new ToolPreferences.Interface(4, 850, 127, false, false, 75, 4, true, DEFAULT.viewport()));
        assertEquals(1.5, workspace.scale(1920, 1080), 0.001);
        Predicate<Widget> guidedApply = widget -> widget instanceof Button button && button.primary
            && button.label.get()
                .startsWith("Fill")
            && widget.bounds.y < workspace.viewport().y;
        for (int width : new int[] { 1280, 680, 1920 }) {
            workspace.layout(width, width == 680 ? 410 : 720);
            Rect change = controls(workspace, label("Change block")).get(0);
            assertEquals(1, controls(workspace, guidedApply).size());
            Rect apply = controls(workspace, guidedApply).get(0);
            Rect exit = controls(workspace, label("End guide")).get(0);
            assertTrue(change.right() <= apply.x && apply.right() <= exit.x && exit.right() <= width);
            assertTrue(apply.bottom() <= workspace.viewport().y);
            assertTrue(workspace.viewport().width >= Toasts.WIDTH);
            assertFalse(workspace.pointsAtWorld(apply.x, apply.y));
        }
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 0, false, false);
        clickControl(workspace, guidedApply, 0);
        assertTrue(backend.last == null);
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 2, 0, 2, false, false);
        clickControl(workspace, guidedApply, 0);
        assertTrue(backend.last instanceof BuildRequest.Fill);
    }

    @Test
    public void replacePinsTheMaskFixAndShowsExactCountsOnlyForTheCurrentPreview() {
        workspace.selectTool(Tool.FILL);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 0, 4)), false);
        state.replacing = true;
        state.material = bricks;
        state.replaceSources.add(new EditorState.MatchEntry(material));
        state.globalMask.blocks.add(new EditorState.MatchEntry(mossy));
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 25, 25, 0, false, false);
        workspace.layout(680, 410);
        Rect blocked = controls(workspace, label("Replace 0")).get(0);
        Rect fix = controls(workspace, label("Edit mask")).get(0);
        assertEquals(blocked.y, fix.y);
        assertTrue(blocked.right() <= fix.x);
        assertEquals("25 matched · 25 excluded · 0 unchanged", tooltipAt(blocked.x + 5, blocked.y + 5));
        clickControl(workspace, label("Replace 0"), 0);
        assertTrue(backend.last == null);
        clickControl(workspace, label("Edit mask"), 0);
        workspace.layout(680, 410);
        assertTrue(state.usesMask());
        assertEquals(1, controls(workspace, label("Use mask for Fill / Replace")).size());
        clickControl(workspace, label("Use mask for Fill / Replace"), 0);
        workspace.layout(680, 410);
        assertTrue(controls(workspace, label("Replace 0")).isEmpty());
        assertEquals("Calculating changes…", tooltipAt(blocked.x + 5, blocked.y + 5));
        state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 25, 0, 25, false, false);
        workspace.layout(680, 410);
        Rect ready = controls(workspace, label("Replace 25")).get(0);
        assertEquals(blocked.width, ready.width);
        assertEquals(blocked.y, ready.y);
        assertEquals(fix.width, controls(workspace, label("Show original")).get(0).width);
        clickControl(workspace, label("Show original"), 0);
        assertTrue(state.original);
        workspace.layout(680, 410);
        assertFalse(builds.canFill());
        builds.fill();
        assertTrue(backend.last == null);
        assertTrue(controls(workspace, label("Replace 25")).isEmpty());
        clickControl(workspace, label("Show result"), 0);
        assertFalse(state.original);
        assertTrue(backend.last == null);
        assertTrue(builds.canFill());
    }

    @Test
    public void fillInspectorDistinguishesLimitsEmptyTargetsAndUnchangedOutput() {
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, label("Select region")).size());
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 0, 4)), false);
        BuildRequest request = builds.fillRequest();
        for (boolean unloaded : new boolean[] { true, false }) {
            state.impact = new EditorState.Impact(request, null, 7, 0, 0, !unloaded, unloaded);
            workspace.layout(680, 410);
            assertTrue(controls(workspace, label("Fill 0")).isEmpty());
            Rect action = controls(
                workspace,
                label(unloaded ? "Unloaded chunks" : "Review fill…").and(w -> ((Button) w).primary)).get(0);
            assertEquals(
                unloaded ? "Bounds only · unloaded chunks" : "Preview too large · 262,144 limit",
                tooltipAt(action.x + 5, action.y + 5));
        }
        state.impact = new EditorState.Impact(request, null, 0, 0, 0, false, false);
        workspace.layout(680, 410);
        assertEquals(1, controls(workspace, label("Edit target")).size());
        state.impact = new EditorState.Impact(request, null, 25, 0, 0, false, false);
        workspace.layout(680, 410);
        clickControl(workspace, label("Edit output"), 0);
        assertTrue(workspace.input.popupOpen());
        workspace.dismissInput();
        state.globalMask.blocks.add(new EditorState.MatchEntry(mossy));
        state.impact = new EditorState.Impact(request, state.mask(), 25, 1, 21, false, false);
        workspace.layout(680, 410);
        Rect ready = controls(workspace, label("Fill 21")).get(0);
        assertEquals("25 targeted · 1 excluded · 3 unchanged", tooltipAt(ready.x + 5, ready.y + 5));
    }

    @Test
    public void railQueriesActivateTheMatchingOperation() {
        checkActionQueries(false);
    }

    @Test
    public void catalogQueriesActivateTheMatchingOperation() {
        checkActionQueries(true);
    }

    private void checkActionQueries(boolean catalog) {
        for (String query : List.of("drain", "walls", "stairs", "mirror", "measure", "regenerate")) {
            Tool tool = switch (query) {
                case "drain" -> Tool.SURFACE;
                case "walls" -> Tool.FILL;
                case "stairs" -> Tool.SHAPE;
                case "mirror" -> Tool.MOVE;
                case "measure" -> Tool.INSPECT;
                default -> Tool.BIOME;
            };
            workspace.layout(1920, 1080);
            if (catalog) assertTrue(workspace.openToolCatalog());
            else {
                workspace.toolFilter()
                    .set("");
                workspace.input.focus(workspace.toolFilter());
            }
            for (char letter : query.toCharArray()) workspace.input.key(UiKey.OTHER, letter, false, false);
            workspace.layout(1920, 1080);
            workspace.input.key(UiKey.ENTER, '\r', false, false);
            assertSame(query, tool, state.tool);
            assertTrue(switch (query) {
                case "drain" -> state.surfaceMode == EditorState.SurfaceMode.DRAIN;
                case "walls" -> !state.replacing && state.fillMode == BuildRequest.Fill.Mode.WALLS;
                case "stairs" -> state.pathMode && state.path.stepped();
                case "mirror" -> !state.moveTransform.identity();
                case "measure" -> state.measuring;
                default -> state.regenerate;
            });
        }
    }

    @Test
    public void filteringSearchesFoldedFamiliesAndRestoresFoldedState() {
        Predicate<Widget> rail = w -> w.bounds.x < workspace.viewport().x;
        Predicate<Widget> active = w -> w instanceof Button b && b.tool && b.active.getAsBoolean();
        Predicate<Widget> wand = rail.and(label(Tool.WAND.title));
        workspace.selectTool(Tool.BOX);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, active).size());
        clickControl(workspace, rail.and(help("Collapse Selection")), 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, active).isEmpty());
        assertTrue(controls(workspace, wand).isEmpty());
        workspace.toolFilter()
            .set("magic");
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, active).isEmpty());
        assertEquals(1, controls(workspace, wand).size());
        int filteredWidth = controls(workspace, wand).get(0).width;
        workspace.toolFilter()
            .set("");
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, active).isEmpty());
        assertTrue(controls(workspace, wand).isEmpty());
        clickControl(workspace, rail.and(help("Expand Selection")), 0);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, active).size());
        assertEquals(1, controls(workspace, wand).size());
        assertEquals(filteredWidth, controls(workspace, wand).get(0).width);
    }

    @Test
    public void queuedFillDoesNotReplaceTheDisabledMoveExplanation() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 1)), false);
        state.material = material;
        builds.fill();
        assertFalse(
            builds.resultMessage()
                .isEmpty());
        workspace.selectTool(Tool.MOVE);
        workspace.layout(1920, 1080);
        assertEquals(1, controls(workspace, help("Drag the gizmo or type an offset first")).size());
    }

    @Test
    public void moveShowsTheDestinationAndLabelsRisksBeforeTheMask() {
        state.selection.commit(new Cuboid(new BlockPos(10, 64, 0), new BlockPos(15, 70, 5)), false);
        workspace.selectTool(Tool.MOVE);
        workspace.layout(1280, 720);
        Rect apply = controls(workspace, label("Move blocks")).get(0);
        assertFalse(workspace.applyRegionTool());
        Rect turn = controls(workspace, label("Turn Y")).get(0);
        clickControl(
            workspace,
            widget -> widget instanceof NumberField field && field.help.startsWith("X blocks to move"),
            0);
        workspace.input.key(UiKey.OTHER, '-', false, false);
        workspace.layout(1280, 720);
        assertEquals(turn.y, controls(workspace, label("Turn Y")).get(0).y);
        workspace.input.key(UiKey.OTHER, '3', false, false);
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        workspace.layout(1280, 720);
        assertEquals(new BlockPos(-3, 0, 0), state.moveOffset);
        assertEquals(apply.y, controls(workspace, label("Move blocks")).get(0).y);
        assertActionStatus("Destination corner · 7, 64, 0");

        state.moveOverwritten = 2;
        state.moveCleared = 1;
        assertActionStatus("Preview · Overwrite 2 · Clear 1");
        state.globalMask.blocks.add(new EditorState.MatchEntry(mossy));
        workspace.layout(1280, 720);
        assertActionStatus("Before mask · Overwrite 2 · Clear 1");
        assertEquals(
            "The mask must allow every change at the source and destination",
            tooltipAt(apply.x + 10, apply.y + 10));
        assertTrue(workspace.applyRegionTool());
        assertTrue(backend.last instanceof BuildRequest.Masked masked && masked.edit() instanceof BuildRequest.Move);
    }

    @Test
    public void stackCountsOnlyNewCopiesAndKeepsTheActionFixedAcrossModes() {
        state.selection.commit(new Cuboid(new BlockPos(10, 64, 0), new BlockPos(15, 70, 5)), false);
        workspace.selectTool(Tool.STACK);
        state.stackCopies = 3;
        state.stackPreviewCount = 756;
        state.stackPreviewUpperBound = true;
        workspace.layout(1280, 900);
        Rect apply = controls(workspace, label("Stack 3 copies")).get(0);
        Rect copies = controls(
            workspace,
            widget -> widget instanceof NumberField field && field.help.contains("number of copies")).get(0);
        clickControl(workspace, label("Both sides"), 0);
        workspace.layout(1280, 900);
        assertEquals(3, state.stackCopies);
        assertEquals(apply.y, controls(workspace, label("Stack 6 copies")).get(0).y);
        state.stackPreviewCount = 1512;
        state.globalMask.blocks.add(new EditorState.MatchEntry(mossy));
        assertStackEstimate("Up to 1,512 blocks before mask");
        state.stackPreviewUpperBound = false;
        state.stackSkipAir = false;
        assertStackEstimate("Estimated · 1,512 cells before mask");
        clickControl(workspace, label("Rotated copies"), 0);
        workspace.layout(1280, 900);
        assertEquals(
            copies.y,
            controls(
                workspace,
                widget -> widget instanceof NumberField field && field.help.contains("number of copies")).get(0).y);
        assertEquals("Right-click a block to pin the axis", tooltipAt(apply.x + 10, apply.y + 10));
        assertFalse(workspace.applyRegionTool());
        assertStackEstimate("");
        state.stackPivot = new BlockPos(8, 41, -2);
        state.stackPreviewCount = 1;
        workspace.layout(1280, 900);
        assertEquals(apply.y, controls(workspace, label("Rotate 3 copies")).get(0).y);
        assertStackEstimate("Masked preview · 1 cell");
        assertActionStatus("Axis · X 8  Z -2 · Drag to move");
        Rect air = controls(workspace, label("Skip air")).get(0);
        state.stackCopies = 2;
        workspace.layout(1280, 900);
        assertEquals(air.y, controls(workspace, label("Skip air")).get(0).y);
        clickControl(workspace, label("Revolve"), 0);
        workspace.layout(680, 410);
        assertActionStatus("Axis · X 8  Z -2 · Drag to move");
        assertTrue(workspace.applyRegionTool());
        assertTrue(
            backend.last instanceof BuildRequest.Masked masked
                && masked.edit() instanceof BuildRequest.StackAround sweep
                && sweep.sweep());
    }

    private void assertStackEstimate(String expected) {
        assertEquals(
            1,
            controls(
                workspace,
                widget -> widget instanceof TransformInspector inspector && expected.equals(inspector.stackEstimate()))
                    .size());
    }

    private void assertActionStatus(String expected) {
        assertEquals(
            1,
            controls(
                workspace,
                widget -> widget instanceof ToolInspector inspector
                    && expected.equals(inspector.actionStatus(false, false))).size());
    }

    @Test
    public void namedSelectionsRoundTripDisjointGeometryWithoutChangingMaterial() {
        String[][] saved = new String[1][];
        state.namedSelections.bind(new String[0], lines -> saved[0] = lines);
        state.material = material;
        BlockPos at = new BlockPos(-1, 64, 2);
        state.selection.commit(new Cuboid(at, at), false);
        BlockPos other = new BlockPos(4, 64, 2);
        state.selection.commit(new Cuboid(other, other), true);
        state.namedSelections.save("Piers", state.selection);
        state.clearSelection();
        state.namedSelections.bind(saved[0], lines -> {});
        assertFalse(state.namedSelections.available("piers"));
        state.selection.commit(
            state.namedSelections.list()
                .get(0)
                .boxes(),
            false);
        assertEquals(2, state.selection.count());
        assertTrue(state.selection.allows(-1, 64, 2));
        assertFalse(state.selection.allows(1, 64, 2));
        assertSame(material, state.material);
        state.namedSelections.rename(0, "Bridge");
        assertEquals(
            "Bridge",
            state.namedSelections.list()
                .get(0)
                .name());
        state.namedSelections.remove(0);
        assertTrue(
            state.namedSelections.list()
                .isEmpty());
    }

    @Test
    public void extendClickGrowsTheActiveBox() {
        state.selectCorner(new BlockPos(0, 0, 0));
        state.selectCorner(new BlockPos(2, 2, 2));

        assertTrue(state.extendSelection(new BlockPos(5, -1, 1)));

        Cuboid box = state.selection.activeBox();
        assertEquals(new BlockPos(0, -1, 0), box.min);
        assertEquals(new BlockPos(5, 2, 2), box.max);
        assertEquals(
            1,
            state.selection.parts()
                .size());
        state.selectCorner(new BlockPos(9, 9, 9));
        assertFalse(state.extendSelection(new BlockPos(9, 9, 9)));
    }

    private void gridSidebar() {
        workspace.input.clickable()
            .childrenView()
            .stream()
            .filter(ToolPalette.class::isInstance)
            .map(ToolPalette.class::cast)
            .findFirst()
            .orElseThrow()
            .layoutMode("GRID");
    }

    @Test
    public void singleOutputAndSearchStayUnderTheToolsAtDesktopAndLaptopSizes() {
        gridSidebar();
        workspace.selectTool(Tool.FILL);
        preferences.materialSets.used(bricks.block());
        for (int width : List.of(960, 1280, 1920)) {
            workspace.layout(width, width * 9 / 16);
            Rect world = workspace.viewport();
            assertEquals(Math.max(216, Math.min(264, width / 6 + 20)), world.x);
            List<Rect> outputs = controls(workspace, OutputPatternInspector.class::isInstance);
            List<Rect> shelves = controls(workspace, MaterialShelf.class::isInstance);
            assertEquals(1, outputs.size());
            assertEquals(1, shelves.size());
            Rect output = outputs.get(0);
            Rect shelf = shelves.get(0);
            assertEquals(8, output.x);
            assertEquals(world.x - 8, output.right());
            assertEquals(output.x, shelf.x);
            assertEquals(output.width, shelf.width);
            assertTrue(output.bottom() < shelf.y);
            assertTrue(shelf.height >= 104 && shelf.bottom() <= world.bottom());
            assertFalse(workspace.pointsAtWorld(shelf.x + 5, shelf.y + 5));
            assertTrue(controls(workspace, help("Collapse Material")).isEmpty());
            assertEquals(
                output.right(),
                controls(workspace, label("Sets")).get(0)
                    .right());
            clickControl(workspace, help("Choose a block from the palette"), 0);
            assertTrue(workspace.input.popupOpen());
            workspace.input.closePopup();
        }
    }

    @Test
    public void collapsingTheRailReturnsOutputToInspectorAndReleasesHiddenSearch() {
        gridSidebar();
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);
        Rect shelf = controls(workspace, MaterialShelf.class::isInstance).get(0);
        click(shelf.x + 10, shelf.y + 10);
        assertTrue(workspace.editingText());
        for (char c : "mossy".toCharArray()) workspace.input.key(UiKey.OTHER, c, false, false);
        workspace.layout(680, 410);
        assertFalse(workspace.editingText());
        assertTrue(controls(workspace, MaterialShelf.class::isInstance).isEmpty());
        workspace.layout(1280, 720);
        clickControl(workspace, help("Collapse tool sidebar"), 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, MaterialShelf.class::isInstance).isEmpty());
        assertTrue(
            controls(workspace, OutputPatternInspector.class::isInstance).get(0).x >= workspace.viewport()
                .right());
        clickControl(workspace, help("Expand tool sidebar"), 0);
        workspace.layout(1280, 720);
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        click(grid.x + 5, grid.y + 5);
        assertSame(mossy, state.material);
        assertFalse(workspace.input.popupOpen());
    }

    @Test
    public void weightedAndPairedEditorsKeepTheLeftBrowserForAddingBlocks() {
        gridSidebar();
        workspace.selectTool(Tool.FILL);
        state.replacing = true;
        state.material = null;
        workspace.layout(1280, 720);
        for (String mode : List.of("Weighted", "Pairs")) {
            clickControl(workspace, label(mode), 0);
            workspace.layout(1280, 720);
            assertTrue(state.usesFillMix());
            assertEquals(mode.equals("Pairs"), state.pairOutputs());
            assertTrue(
                controls(workspace, OutputPatternInspector.class::isInstance).get(0).x >= workspace.viewport()
                    .right());
            Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
            assertTrue(grid.right() < workspace.viewport().x);
            click(grid.x + 5, grid.y + 5);
            assertSame(material, state.fillMix.get(0).material);
            state.fillMix.clear();
            workspace.layout(1280, 720);
            clickControl(workspace, label("Single"), 0);
            workspace.layout(1280, 720);
            assertEquals(8, controls(workspace, OutputPatternInspector.class::isInstance).get(0).x);
        }
    }

    @Test
    public void dockedPanelsKeepWorldInputInsideTheViewport() {
        workspace.layout(1280, 720);

        assertEquals(212, workspace.viewport().x);
        assertEquals(34, workspace.viewport().y);
        assertEquals(
            924,
            workspace.viewport()
                .right());
        assertEquals(
            691,
            workspace.viewport()
                .bottom());
        assertFalse(workspace.pointsAtWorld(4, 160));
        assertTrue(workspace.pointsAtWorld(900, 270));
        assertFalse(workspace.pointsAtWorld(1000, 130));
        assertFalse(workspace.pointsAtWorld(75, 120));
        assertFalse(workspace.pointsAtWorld(200, 700));

        clickControl(workspace, help("Workspace settings"), 0);
        assertTrue(workspace.input.popupOpen());
        assertFalse(workspace.pointsAtWorld(900, 270));
        click(260, 270);
        assertFalse(workspace.input.popupOpen());
        assertTrue(workspace.pointsAtWorld(900, 270));

        workspace.layout(680, 420);
        assertEquals(44, workspace.viewport().x);
        assertTrue(workspace.pointsAtWorld(200, 220));
        workspace.layout(1280, 720);
        assertEquals(VERSION, tooltipAt(103, 16));
    }

    @Test
    public void compactHeaderKeepsMenusAccessibleAndAlignsGuideSettings() {
        for (int width : List.of(680, 720, 839, 840, 1024, 1280)) {
            workspace.layout(width, 410);
            int right = 0;
            for (String title : List.of("File", "Edit", "Select", "Schematics", "Navigate", "View", "Guides")) {
                Rect button = controls(workspace, label(title)).get(0);
                assertTrue(button.x >= right);
                right = button.right();
            }
            assertTrue(right <= controls(workspace, help("World properties")).get(0).x);
        }
        workspace.layout(680, 410);
        clickControl(workspace, label("Guides"), 0);
        Widget popup = workspace.input.clickable();
        assertTrue(popup.bounds.right() <= 680);
        for (Widget row : popup.childrenView()) {
            Button button = (Button) row;
            assertEquals(20, button.iconPixels);
            assertTrue(
                button.keycap.get()
                    .isEmpty());
        }
        clickControl(workspace, label("Drag step · 1 block"), 0);
        clickControl(workspace, label("Drag step · 2 blocks"), 0);
        clickControl(workspace, label("World grid"), 0);
        assertTrue(state.guides.worldGrid);
        assertEquals(4, state.guides.dragStep());
    }

    @Test
    public void focusTemporarilyExpandsTheWorldAndKeepsHiddenInspectorAndToolState() {
        workspace.layout(1280, 720);
        clickControl(workspace, help("Toggle inspector"), 0);
        workspace.layout(1280, 720);
        workspace.saveInterface();
        ToolPreferences.Interface previous = preferences.appearance;
        state.first = new BlockPos(4, 5, 6);
        clickControl(workspace, label("View"), 0);
        clickControl(workspace, label("Focus mode"), 0);
        workspace.layout(1280, 720);
        assertEquals(1280, workspace.viewport().width);
        assertTrue(workspace.pointsAtWorld(20, 200));
        assertTrue(workspace.pointsAtWorld(1210, 200));
        workspace.saveInterface();
        assertEquals(previous, preferences.appearance);
        assertTrue(workspace.leaveFocusMode());
        assertFalse(workspace.leaveFocusMode());
        workspace.layout(1280, 720);
        assertEquals(212, workspace.viewport().x);
        assertEquals(
            1280,
            workspace.viewport()
                .right());
        assertEquals(new BlockPos(4, 5, 6), state.first);
    }

    @Test
    public void longVersionsKeepTheViewportDirectlyBelowTheHeader() {
        Workspace dev = new Workspace(
            new Host(),
            state,
            builds,
            new WorldActions(),
            Collections.singletonList(material),
            new ToolPreferences(),
            Collections.emptyList(),
            null,
            "3518a7e-main+3518a7ed06-dirty");
        dev.layout(1280, 720);

        assertEquals(34, dev.viewport().y);
        Rect view = dev.activeViewport();
        int x = view.x + view.width / 2;
        assertTrue(dev.pointsAtWorld(x, dev.viewport().y + 11));
        assertTrue(dev.pointsAtWorld(x, view.y + 5));
    }

    private void toggleViewports() {
        workspace.layout(1280, 720);
        clickControl(workspace, label("View"), 0);
        clickControl(workspace, label("Multiple viewports"), 0);
        workspace.layout(1280, 720);
    }

    @Test
    public void differencesMenuShowsTheToggleAndReservesTheHoldForHover() {
        List<Workspace.Shortcut> keys = new ArrayList<>();
        keys.add(new Workspace.Shortcut("Ctrl+I", "Toggle preview differences"));
        keys.add(new Workspace.Shortcut("I", "Hold for preview differences"));
        Workspace editor = new Workspace(
            new Host(),
            state,
            builds,
            world,
            List.of(material),
            preferences,
            keys,
            null,
            VERSION);
        editor.layout(680, 410);
        clickControl(editor, label("View"), 0);
        Widget popup = editor.input.clickable();
        assertTrue(popup.bounds.right() <= 680);
        Button differences = (Button) popup.childrenView()
            .stream()
            .filter(label("Preview differences"))
            .findFirst()
            .orElseThrow();
        assertEquals("Ctrl+I", differences.keycap.get());
        assertTrue(
            differences.tooltip(0, 0)
                .startsWith("Hold for differences\tI\n"));
        assertFalse(
            differences.tooltip(0, 0)
                .contains("Ctrl+I"));
        int width = popup.bounds.width;
        keys.set(0, new Workspace.Shortcut("Ctrl+Shift+D / Ctrl+I", "Toggle preview differences"));
        editor.layout(680, 410);
        assertEquals("Ctrl+Shift+D", differences.keycap.get());
        assertTrue(popup.bounds.width > width);
        assertTrue(popup.bounds.right() <= 680);
        keys.clear();
        assertEquals("", differences.keycap.get());
        assertEquals(differences.help, differences.tooltip(0, 0));
        clickControl(editor, label("Preview differences"), 0);
        assertTrue(state.fillDifferences);
        assertFalse(editor.input.popupOpen());
    }

    @Test
    public void hidingViewportsFillsTheWorldWithTheActiveCameraAndPreservesTheSplit() {
        workspace.layout(1280, 720);
        assertSame(workspace.viewport(), workspace.activeViewport());
        assertTrue(controls(workspace, help("Add viewport")).isEmpty());
        toggleViewports();
        clickControl(workspace, help("Four views"), 0);
        workspace.views.select(3);
        toggleViewports();
        assertSame(workspace.viewport(), workspace.activeViewport());
        assertEquals(1, workspace.views.count());
        assertEquals(3, workspace.views.tab(0));
        assertEquals(3, workspace.views.at(500, 35));
        assertEquals(Rect.EMPTY, workspace.views.pane(0));
        assertTrue(controls(workspace, help("Four views")).isEmpty());
        toggleViewports();
        assertEquals(4, workspace.views.count());
        assertEquals(3, workspace.views.active());
        assertEquals(3, workspace.views.tab(3));
    }

    @Test
    public void viewportSettingsReleaseHiddenControlsAndResetToDefaults() {
        workspace.layout(1600, 900);
        Rect cube = controls(workspace, widget -> widget instanceof ViewCube).get(0);
        assertFalse(workspace.pointsAtWorld(cube.x + 20, cube.y + 40));
        assertTrue(controls(workspace, label("Views")).isEmpty());
        clickControl(workspace, help("Workspace settings"), 0);
        clickControl(workspace, label("Viewport"), 0);
        workspace.layout(680, 410);
        for (String option : List.of(
            "3D view cube",
            "Transform handles button",
            "Isolate button",
            "Saved camera views button",
            "Tool and selection label")) {
            clickControl(workspace, label(option), 0);
        }
        clickControl(workspace, label("Done"), 0);
        workspace.layout(1600, 900);
        workspace.saveInterface();
        assertEquals(Set.of(ViewportPart.CAMERA_VIEWS), preferences.appearance.viewport());
        assertTrue(controls(workspace, widget -> widget instanceof ViewCube).isEmpty());
        assertTrue(controls(workspace, label("Isolate")).isEmpty());
        assertTrue(controls(workspace, help("Cycle visible transform handles")).isEmpty());
        Rect views = controls(workspace, label("Views")).get(0);
        assertEquals(
            workspace.viewport()
                .right() - 6,
            views.right());
        assertTrue(workspace.pointsAtWorld(cube.x + 20, cube.y + 40));
        clickControl(workspace, help("Workspace settings"), 0);
        clickControl(workspace, label("Reset to defaults"), 0);
        clickControl(workspace, label("Done"), 0);
        workspace.layout(1600, 900);
        workspace.saveInterface();
        assertEquals(DEFAULT.viewport(), preferences.appearance.viewport());
        assertFalse(workspace.views.visible);
        assertFalse(workspace.pointsAtWorld(cube.x + 20, cube.y + 40));
    }

    @Test
    public void renameAndCloseBackgroundView() {
        toggleViewports();
        ViewportTabs views = workspace.views;
        views.arrange(ViewportTabs.Layout.COLUMNS);
        workspace.layout(960, 600);
        Rect second = controls(workspace, label("View 2")).get(0);
        workspace.input.down(second.x + 5, second.y + 5, 1);
        workspace.input.up(second.x + 5, second.y + 5, 1);
        for (char letter : "Roof".toCharArray()) workspace.input.key(UiKey.OTHER, letter, false, false);
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        assertFalse(workspace.editingText());
        assertEquals(0, views.active());
        assertFalse(controls(workspace, label("Roof")).isEmpty());
        workspace.input.down(second.x + 5, second.y + 5, 1);
        workspace.input.key(UiKey.OTHER, 'X', false, false);
        assertTrue(workspace.dismissInput());
        assertFalse(controls(workspace, label("Roof")).isEmpty());
        workspace.input.down(second.x + 5, second.y + 5, 2);
        assertFalse(views.open(1));
        assertEquals(0, views.active());
        workspace.input.down(views.bounds.x + 5, views.bounds.y + 5, 2);
        assertTrue(views.open(0));
    }

    @Test
    public void addCloseAndScrollCameraTabs() {
        toggleViewports();
        workspace.layout(960, 600);
        ViewportTabs views = workspace.views;
        assertTrue(views.open(0));
        assertFalse(views.open(1));
        for (int id = 1; id <= 9; id++) {
            Rect plus = controls(workspace, help("Add viewport")).get(0);
            click(plus.x + 5, plus.y + 5);
            workspace.layout(960, 600);
            assertEquals(id, views.active());
            assertEquals(1, views.count());
        }
        Rect current = views.pane(9);
        workspace.scroll(views.bounds.x + 8, views.bounds.y + 10, 1);
        assertEquals(8, views.active());
        assertEquals(8, views.at(current.x, current.y));
        views.closeActive();
        assertFalse(views.open(8));
        assertTrue(views.open(9));
        views.arrange(ViewportTabs.Layout.QUAD);
        assertEquals(4, views.count());
    }

    @Test
    public void closingAQuadPaneExpandsTheSurvivors() {
        toggleViewports();
        ViewportTabs views = workspace.views;
        views.arrange(ViewportTabs.Layout.QUAD);
        views.closeActive();
        assertEquals(3, views.count());
        assertEquals(workspace.viewport().width, views.pane(views.tab(2)).width);
        views.closeActive();
        assertEquals(2, views.count());
        views.closeActive();
        views.closeActive();
        assertEquals(1, views.count());
        assertTrue(views.open(views.active()));
    }

    @Test
    public void viewportTabsKeepFocusAndReplaceOnlyTheSelectedPane() {
        toggleViewports();
        workspace.layout(1281, 721);
        ViewportTabs views = workspace.views;
        views.arrange(ViewportTabs.Layout.QUAD);
        for (int id = 0; id < 4; id++) {
            Rect pane = views.pane(id);
            assertEquals(id, views.at(pane.x, pane.y));
            assertEquals(id, views.at(pane.right() - 1, pane.bottom() - 1));
        }
        assertEquals(
            workspace.viewport()
                .right(),
            views.pane(3)
                .right());
        assertEquals(
            workspace.viewport()
                .bottom(),
            views.pane(3)
                .bottom());
        views.select(3);
        views.arrange(ViewportTabs.Layout.ROWS);
        assertEquals(3, views.tab(0));
        assertEquals(1, views.tab(1));
        assertEquals(
            views.pane(3)
                .bottom(),
            views.pane(1).y);
        views.select(2);
        views.arrange(ViewportTabs.Layout.COLUMNS);
        assertEquals(2, views.tab(0));
        assertEquals(1, views.tab(1));
        assertEquals(
            views.pane(2)
                .right(),
            views.pane(1).x);
        views.select(1);
        views.arrange(ViewportTabs.Layout.SINGLE);
        assertEquals(1, views.at(640, 300));
        assertEquals(-1, views.at(640, views.bounds.y));
    }

    @Test
    public void toolRowsUseTheFullSidebarWidth() {
        workspace.layout(1280, 720);

        Rect fill = controls(workspace, label(Tool.FILL.title)).get(0);
        click(172, fill.y + fill.height / 2);

        assertSame(Tool.FILL, state.tool);
    }

    @Test
    public void historyStaysDockedWhileTheToolPaneResizesAndScrolls() {
        workspace.layout(1280, 720);
        Rect history = controls(workspace, help("Expand History")).get(0);
        Rect grip = controls(workspace, help("Drag to resize Select")).get(0);
        workspace.input.down(grip.x + 48, grip.y + grip.height / 2, 0);
        workspace.input.up(grip.x + 48, grip.y - 30, 0);
        workspace.layout(1280, 720);
        assertEquals(history.y, controls(workspace, help("Expand History")).get(0).y);
        Rect resized = controls(workspace, help("Drag to resize Select")).get(0);
        assertTrue(resized.y < grip.y);
        workspace.scroll(resized.x + 48, resized.y - 8, -4);
        workspace.layout(1280, 720);
        clickControl(workspace, help("Expand History"), 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, help("Collapse History")).get(0).y < history.y);
    }

    @Test
    public void worldPanelFollowsInspectorAndKeepsTimeAndPhysicsReachable() {
        world.properties = new WorldProperties(0, false, Weather.CLEAR, false, false, false, false, false, 3);
        workspace.layout(1280, 720);
        clickControl(workspace, help("World properties"), 0);
        for (int width : List.of(356, 256, 480)) {
            workspace.restoreInterface(
                new ToolPreferences.Interface(1, width, 7, false, false, 75, 4, true, DEFAULT.viewport()));
            workspace.layout(1280, 720);
            Rect panel = workspace.input.clickable().bounds;
            assertEquals(
                workspace.viewport()
                    .right(),
                panel.x);
            assertEquals(width, panel.width);
            assertEquals(1280, panel.right());
            assertEquals(1, controls(workspace, label("Midnight")).size());
            assertEquals(1, controls(workspace, label("Apply")).size());
        }
        workspace.layout(680, 410);
        assertEquals(28, controls(workspace, label("Apply")).get(0).height);
        assertEquals(1, controls(workspace, label("Sunny")).size());

        workspace.dismissInput();
        clickControl(workspace, help("Toggle inspector"), 0);
        workspace.layout(680, 410);
        clickControl(workspace, help("World properties"), 0);
        workspace.layout(680, 410);
        Rect popup = workspace.input.clickable().bounds;
        assertTrue(popup.x > 0 && popup.right() <= 680 && popup.bottom() <= 410);
        assertEquals(28, controls(workspace, label("Apply")).get(0).height);
    }

    @Test
    public void worldTimeSnapsToMarksAndAcceptsExactInput() {
        world.properties = new WorldProperties(0, false, Weather.CLEAR, false, false, false, false, false, 3);
        workspace.layout(1280, 720);
        clickControl(workspace, help("World properties"), 0);
        workspace.layout(1280, 720);
        Rect track = controls(workspace, widget -> widget instanceof Slider).get(0);
        click(track.x + 6 + (track.width - 12) / 8, track.y + 10);
        assertEquals(3000, world.time);
        workspace.scroll(track.x + 20, track.y + 10, 1);
        assertEquals(3001, world.time);
        clickControl(workspace, label("Midnight"), 0);
        assertEquals(18000, world.time);
        clickControl(workspace, label("00:00"), 0);
        for (char c : "18:01".toCharArray()) workspace.input.key(UiKey.OTHER, c, false, false);
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        assertEquals(12017, world.time);
        assertFalse(workspace.editingText());
        assertEquals(1, controls(workspace, label("18:01")).size());
    }

    @Test
    public void worldClockValidatesHoursAndTicks() {
        assertEquals(0, TimeOfDay.parse("6:00"));
        assertEquals(18000, TimeOfDay.parse("00:00"));
        assertEquals(23999, TimeOfDay.parse("23999t"));
        assertEquals(6100, TimeOfDay.parse("6100"));
        for (String value : List.of("", "24:00", "6:60", "13:5", "-1", "24000", "99999999")) {
            assertEquals(value, -1, TimeOfDay.parse(value));
        }
    }

    @Test
    public void pickerMovesResizesAndStaysReachableAfterScreenChanges() {
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);
        clickControl(workspace, help("Choose a block from the palette"), 0);
        workspace.layout(1280, 720);
        Widget picker = workspace.input.clickable();
        Rect start = picker.bounds;
        dragPicker(start.x + 40, start.y + 20, -60, -15);
        Rect moved = picker.bounds;
        assertEquals(start.x - 60, moved.x);
        assertEquals(start.y - 15, moved.y);
        dragPicker(moved.right() - 4, moved.bottom() - 4, -180, -80);
        Rect resized = picker.bounds;
        assertEquals(start.width - 180, resized.width);
        assertEquals(start.height - 80, resized.height);
        dragPicker(resized.x + 2, resized.y + 100, 25, 0);
        assertEquals(resized.right(), picker.bounds.right());
        assertEquals(resized.x + 25, picker.bounds.x);
        Rect saved = picker.bounds;
        workspace.input.closePopup();
        workspace.saveInterface();
        Workspace reopened = withLayout(WorkspaceLayout.decode(preferences.layout(0), 7));
        reopened.selectTool(Tool.FILL);
        reopened.layout(1280, 720);
        clickControl(reopened, help("Choose a block from the palette"), 0);
        reopened.layout(1280, 720);
        Rect restored = reopened.input.clickable().bounds;
        assertEquals(saved.x, restored.x);
        assertEquals(saved.y, restored.y);
        assertEquals(saved.width, restored.width);
        assertEquals(saved.height, restored.height);
        reopened.input.closePopup();
        workspace.layout(1280, 720);
        clickControl(workspace, help("Choose a block from the palette"), 0);
        workspace.layout(600, 400);
        assertTrue(picker.bounds.right() <= 600 && picker.bounds.bottom() <= 400);
        workspace.layout(1280, 720);
        assertEquals(saved.x, picker.bounds.x);
        assertEquals(saved.y, picker.bounds.y);
        assertEquals(saved.width, picker.bounds.width);
        assertEquals(saved.height, picker.bounds.height);
        dragPicker(saved.x + 40, saved.y + 20, -2000, -2000);
        assertEquals(0, picker.bounds.x);
        assertEquals(0, picker.bounds.y);
        dragPicker(picker.bounds.right() - 3, picker.bounds.bottom() - 3, -2000, -2000);
        clickControl(workspace, label("Color"), 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, PaletteGrid.class::isInstance).get(0).height >= 46);
        clickControl(workspace, help("Close block picker"), 0);
        assertFalse(workspace.input.popupOpen());
    }

    private void dragPicker(int x, int y, int dx, int dy) {
        workspace.input.down(x, y, 0);
        workspace.input.move(x + dx, y + dy);
        workspace.layout(1280, 720);
        workspace.input.up(x + dx, y + dy, 0);
        workspace.layout(1280, 720);
        assertTrue(workspace.input.popupOpen());
    }

    @Test
    public void toolMaterialPickerFocusesSearchAndReturnsToTheToolAfterAChoice() {
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);
        clickControl(workspace, help("Choose a block from the palette"), 0);
        assertTrue(workspace.input.popupOpen());
        assertTrue(workspace.editingText());

        clickPickerBlock(0, false);
        assertSame(material, state.material);
        assertFalse(workspace.input.popupOpen());
        assertFalse(workspace.editingText());
        assertEquals(1, controls(workspace, help("Choose a block from the palette")).size());
    }

    @Test
    public void fillPaletteDebouncesSweepsAndRestoresTheCommittedPreviewOnLeaveAndEscape() {
        state.material = material;
        state.fillMode = BuildRequest.Fill.Mode.WALLS;
        Rect grid = openFillOutputGrid();
        int x = grid.x + 52, y = grid.y + 8;
        BuildRequest committed = builds.fillRequest();
        assertNull(workspace.materialPreview(x, y, 0));
        assertNull(workspace.materialPreview(x, y, 400));
        assertNull(workspace.materialPreview(x + 1, y, 410));
        assertNull(workspace.materialPreview(x + 46, y, 490));
        assertNull(workspace.materialPreview(x + 46, y, 580));
        Material shown = workspace.materialPreview(x + 46, y, 700);
        assertSame(mossy, shown);
        assertTrue(builds.canFill());
        assertFalse(workspace.applyRegionTool());
        assertFalse(workspace.scrollPreviewOpacity(-1));
        assertNull(backend.last);
        assertEquals(
            new BuildRequest.Fill(
                state.selection.disjointSnapshot(),
                new BuildRequest.Material(mossy.block(), mossy.name),
                state.fillMode),
            builds.previewFill(shown));
        assertSame(mossy, workspace.materialPreview(x + 38, y, 720));
        assertSame(mossy, workspace.materialPreview(x, y, 740));
        assertSame(bricks, workspace.materialPreview(x, y, 940));
        assertNull(workspace.materialPreview(x, grid.y - 1, 960));
        assertNull(workspace.materialPreview(x, y, 970));
        assertSame(bricks, workspace.materialPreview(x, y, 1200));
        assertTrue(workspace.dismissInput());
        assertNull(workspace.materialPreview(x, y, 1300));
        assertSame(material, state.material);
        assertEquals(committed, builds.fillRequest());
        assertTrue(
            preferences.materialSets.recent()
                .isEmpty());
        assertNull(backend.last);
    }

    @Test
    public void replacePaletteKeyboardPreviewKeepsApplyDisabledAndCommitsOnlyOnEnter() {
        state.replacing = state.replaceKeepOrientation = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        state.globalMask.blocks.add(new EditorState.MatchEntry(bricks));
        openFillOutputGrid();
        BlockMask mask = state.mask();
        assertTrue(workspace.input.key(UiKey.DOWN, '\0', false, false));
        assertNull(workspace.materialPreview(0, 0, 0));
        workspace.input.key(UiKey.RIGHT, '\0', false, false);
        assertNull(workspace.materialPreview(0, 0, 80));
        Material shown = workspace.materialPreview(0, 0, 300);
        assertSame(bricks, shown);
        BuildRequest.Replace preview = (BuildRequest.Replace) builds.previewFill(shown);
        assertTrue(preview.keepOrientation());
        assertEquals(EditorState.MatchEntry.entries(state.replaceSources), preview.sources());
        assertEquals(mask, state.mask());
        assertNull(state.material);
        assertNull(builds.fillRequest());
        assertFalse(builds.canFill());
        builds.fill();
        assertNull(backend.last);
        assertTrue(
            preferences.materialSets.recent()
                .isEmpty());
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        assertNull(workspace.materialPreview(0, 0, 400));
        assertSame(bricks, state.material);
        assertEquals(preview, builds.fillRequest());
        assertEquals(List.of(bricks.block()), preferences.materialSets.recent());
        assertNull(backend.last);
    }

    @Test
    public void fillPaletteRecentHoverLeavesRecencyAloneUntilClicked() {
        preferences.materialSets.used(mossy.block());
        preferences.materialSets.used(bricks.block());
        openFillOutputGrid();
        Rect recent = controls(
            workspace,
            w -> w.tooltip(0, 0)
                .startsWith("Recent · " + mossy.name)).get(0);
        workspace.materialPreview(0, 0, 0);
        assertNull(workspace.materialPreview(recent.x, recent.y, 100));
        assertSame(mossy, workspace.materialPreview(recent.x, recent.y, 300));
        assertEquals(List.of(bricks.block(), mossy.block()), preferences.materialSets.recent());
        click(recent.x, recent.y);
        assertSame(mossy, state.material);
        assertEquals(List.of(mossy.block(), bricks.block()), preferences.materialSets.recent());
        assertNull(workspace.materialPreview(recent.x, recent.y, 500));
        assertNull(backend.last);
    }

    @Test
    public void fillPaletteNeverSubstitutesMatchChipsOrWeightedRows() {
        state.material = bricks;
        state.replacing = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        openFillOutputGrid();
        workspace.dismissInput();
        for (boolean weighted : new boolean[] { false, true }) {
            state.replacing = !weighted;
            state.weightedFill = weighted;
            workspace.layout(1280, 720);
            clickControl(workspace, label("Add block"), 0);
            workspace.layout(1280, 720);
            assertTrue(workspace.input.key(UiKey.DOWN, '\0', false, false));
            assertNull(workspace.materialPreview(0, 0, 0));
            assertNull(workspace.materialPreview(0, 0, 400));
            assertTrue(workspace.dismissInput());
        }
        assertSame(bricks, state.material);
        assertSame(mossy, state.replaceSources.get(0).material);
        assertTrue(
            preferences.materialSets.recent()
                .isEmpty());
    }

    @Test
    public void fillPaletteDropsCandidateOnSetsSelectionChangeAndToolSwitch() {
        openFillOutputGrid();
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        workspace.materialPreview(0, 0, 0);
        assertSame(material, workspace.materialPreview(0, 0, 200));
        clickControl(workspace, label("Sets"), 0);
        workspace.layout(680, 410);
        assertNull(workspace.materialPreview(0, 0, 400));
        clickControl(workspace, label("Blocks"), 0);
        workspace.layout(680, 410);
        Rect view = workspace.activeViewport();
        assertTrue(workspace.input.clickable().bounds.x >= view.right());
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        workspace.materialPreview(0, 0, 500);
        workspace.materialPreview(grid.x, grid.y, 550);
        assertSame(material, workspace.materialPreview(grid.x, grid.y, 750));
        state.selection.commit(new Cuboid(new BlockPos(2, 0, 0), new BlockPos(3, 0, 0)), false);
        assertNull(workspace.materialPreview(grid.x, grid.y, 900));
        workspace.input.closePopup();
        openFillOutputGrid();
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        workspace.materialPreview(0, 0, 0);
        assertSame(material, workspace.materialPreview(0, 0, 200));
        workspace.selectTool(Tool.BOX);
        assertFalse(workspace.input.popupOpen());
        assertNull(workspace.materialPreview(0, 0, 400));
        assertNull(state.material);
    }

    private Rect openFillOutputGrid() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 1)), false);
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);
        clickControl(workspace, help("Choose a block from the palette"), 0);
        workspace.layout(1280, 720);
        return controls(workspace, PaletteGrid.class::isInstance).get(0);
    }

    @Test
    public void pinnedOutputBrowsingLeavesTheTargetMaskAndSubmittedMaterialAlone() {
        BlockPos pin = new BlockPos(4, 64, 5);
        state.material = bricks;
        state.globalMask.solid = true;
        state.replaceKeepOrientation = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        for (Tool tool : List.of(Tool.FLOOD, Tool.ERASE)) {
            workspace.selectTool(tool);
            state.eraseMode = BuildRequest.Erase.Mode.REPLACE_NEAR;
            state.editPin = pin;
            BuildRequest committed = builds.targetEdit(pin);
            BlockMask mask = state.mask();
            Material shown = browseFirstOutput();
            assertSame(material, shown);
            BuildRequest preview = builds.previewTarget(pin, shown);
            if (preview instanceof BuildRequest.Flood flood) {
                assertEquals(
                    material.block(),
                    flood.material()
                        .block());
                assertEquals(pin, flood.seed());
            } else {
                BuildRequest.Replace replace = (BuildRequest.Replace) preview;
                assertTrue(replace.keepOrientation());
                assertEquals(EditorState.MatchEntry.entries(state.replaceSources), replace.sources());
                assertEquals(
                    material.block(),
                    replace.pattern()
                        .entries()
                        .get(0)
                        .material()
                        .block());
            }
            assertEquals(committed, builds.targetEdit(pin));
            if (tool == Tool.ERASE) {
                BuildRequest.Replace replace = (BuildRequest.Replace) committed;
                BuildRequest.Replace moved = (BuildRequest.Replace) builds.targetEdit(pin.add(new BlockPos(1, 0, 0)));
                assertEquals(
                    replace.selection()
                        .get(0).min.x + 1,
                    moved.selection()
                        .get(0).min.x);
            }
            assertEquals(mask, state.mask());
            assertSame(bricks, state.material);
            assertTrue(workspace.dismissInput());
            assertNull(workspace.materialPreview(0, 0, 500));
            assertNull(backend.last);
            assertTrue(
                preferences.materialSets.recent()
                    .isEmpty());
        }
    }

    @Test
    public void onlyStableSingleBlockOutputsOfferMaterialPreviews() {
        BlockPos at = new BlockPos(4, 64, 5);
        state.material = bricks;
        workspace.selectTool(Tool.FLOOD);
        assertNull(browseFirstOutput());
        workspace.dismissInput();
        state.editPin = at;
        state.targetPreviewIncomplete = true;
        assertNull(browseFirstOutput());
        workspace.dismissInput();
        workspace.selectTool(Tool.SHAPE);
        state.shapePin = at;
        assertSame(material, browseFirstOutput());
        workspace.dismissInput();
        assertSame(at, state.shapePin);
        workspace.selectTool(Tool.DEFORM);
        state.selection.commit(new Cuboid(at, at), false);
        BuildRequest.Formula committed = builds.formulaRequest(List.of());
        Material shown = browseFirstOutput();
        assertSame(material, shown);
        BuildRequest.Formula preview = builds.previewFormula(List.of(), shown);
        assertEquals(
            material.block(),
            preview.pattern()
                .entries()
                .get(0)
                .material()
                .block());
        assertEquals(committed, builds.formulaRequest(List.of()));
        workspace.dismissInput();
        state.generateExpression = "type = 1; 1";
        assertNull(browseFirstOutput());
        workspace.dismissInput();
        assertSame(bricks, state.material);
        assertNull(backend.last);
    }

    private Material browseFirstOutput() {
        workspace.layout(1280, 720);
        clickControl(workspace, help("Choose a block from the palette"), 0);
        workspace.layout(1280, 720);
        assertTrue(workspace.input.key(UiKey.DOWN, '\0', false, false));
        assertNull(workspace.materialPreview(0, 0, 0));
        return workspace.materialPreview(0, 0, 200);
    }

    @Test
    public void clipboardExplainsMissingInputsAndKeepsThePasteActionInPlace() {
        workspace.selectTool(Tool.CLIPBOARD);
        workspace.layout(680, 410);
        Rect preview = controls(workspace, label("Preview paste")).get(0);
        Rect copy = controls(workspace, label("Copy")).get(0);
        assertEquals("Select a region to copy", tooltipAt(copy.x + 5, copy.y + 5));
        assertEquals("Copy a selection or load a schematic", tooltipAt(preview.x + 5, preview.y + 5));
        assertEquals(
            1,
            controls(workspace, label("Save as…").and(help("Copy a selection or load a schematic"))).size());
        clickControl(workspace, label("Preview paste"), 0);
        assertEquals(0, pasteStarts);
        BlockPos at = new BlockPos(0, 0, 0);
        builds.loadClipboard(new BlockClipboard(at, List.of(new BlockClipboard.Cell(at, material.block()))));
        workspace.layout(680, 410);
        assertActionStatus("");
        clickControl(workspace, label("Preview paste"), 0);
        assertEquals(1, pasteStarts);
        placement = "Aiming";
        workspace.layout(680, 410);
        Rect confirm = controls(workspace, label("Paste blocks")).get(0);
        assertEquals(preview.x, confirm.x);
        assertEquals(preview.width, confirm.width);
        assertEquals("Right-click a face to pin the preview first", tooltipAt(confirm.x + 5, confirm.y + 5));
        clickControl(workspace, label("Paste blocks"), 0);
        assertEquals(1, pasteStarts);
        state.pasteAnchor = at;
        workspace.layout(680, 410);
        clickControl(workspace, label("Paste blocks"), 0);
        assertEquals(2, pasteStarts);
    }

    @Test
    public void clipboardCountsFollowTheSourceAndResetWhenItChanges() {
        BlockPos at = new BlockPos(0, 0, 0);
        builds.loadClipboard(
            BlockClipboard.imported(
                new BlockPos(1, 0, 0),
                List.of(new BlockClipboard.Cell(at, mossy.block())),
                java.util.Set.of(new BlockPos(1, 0, 0)),
                List.of()),
            java.util.Map.of("missing:brick", 1));
        workspace.selectTool(Tool.CLIPBOARD);
        workspace.layout(1280, 720);
        Rect preview = controls(workspace, label("Preview paste")).get(0);
        assertTrue(tooltipAt(preview.x + 5, preview.y + 5).contains("Clipboard blocks"));
        assertTrue(tooltipAt(preview.x + 5, preview.y + 5).contains("Unresolved mappings"));
        assertEquals(
            mossy.block(),
            builds.clipboardCounts()
                .rows()
                .get(0)
                .getKey());
        builds.loadClipboard(new BlockClipboard(at, List.of(new BlockClipboard.Cell(at, bricks.block()))));
        assertTrue(
            builds.unresolvedBlocks()
                .isEmpty());
        assertEquals(
            bricks.block(),
            builds.clipboardCounts()
                .rows()
                .get(0)
                .getKey());
    }

    @Test
    public void generateKeepsDraftHistoryAcrossControlsOnlyAndApply() {
        BlockPos at = new BlockPos(0, 60, 0);
        state.selection.commit(new Cuboid(at, at), false);
        state.material = bricks;
        workspace.selectTool(Tool.DEFORM);
        state.formulaBrush = false;
        String base = state.generateExpression = "radius=1; x<radius";
        workspace.layout(1280, 1000);
        clickControl(workspace, label("Union"), 0);
        String union = state.generateExpression;
        assertFalse(base.equals(union));
        workspace.undo();
        assertEquals(base, state.generateExpression);
        workspace.redo();
        assertEquals(union, state.generateExpression);
        clickControl(workspace, label("Controls only"), 0);
        workspace.layout(1280, 1000);
        clickControl(workspace, w -> w instanceof Slider slider && slider.help.startsWith("radius "), 0);
        String adjusted = state.generateExpression;
        assertFalse(union.equals(adjusted));
        backend.result = new BuildResult(
            "Generated",
            new BuildTimeline(List.of(new BuildTimeline.Entry("Generate", 1)), 1, -1),
            null,
            true);
        builds.formula();
        assertTrue(backend.last instanceof BuildRequest.Formula);
        workspace.layout(1280, 1000);
        backend.result = new BuildResult("Undone", BuildTimeline.EMPTY, null);
        workspace.undo();
        assertEquals(new BuildRequest.Navigate(0), backend.last);
        assertEquals(adjusted, state.generateExpression);
        workspace.layout(1280, 1000);
        clickControl(workspace, help("Undo formula edit"), 0);
        assertEquals(union, state.generateExpression);
        workspace.redo();
        assertEquals(adjusted, state.generateExpression);
        workspace.undo();
        workspace.undo();
        workspace.undo();
        assertEquals(base, state.generateExpression);
        assertEquals(new BuildRequest.Navigate(0), backend.last);
        state.generateExpression = "radius=3; z<radius";
        workspace.redo();
        assertEquals("radius=3; z<radius", state.generateExpression);
        assertEquals(new BuildRequest.Navigate(0), backend.last);
        clickControl(workspace, label("Edit"), 0);
        workspace.layout(1280, 1000);
        assertFalse(controls(workspace, label("Redo formula edit")).isEmpty());

    }

    @Test
    public void exhaustedPasteHistoryNeverNavigatesAnEarlierWorldEdit() {
        BlockPos at = new BlockPos(0, 60, 0);
        state.selection.commit(new Cuboid(at, new BlockPos(1, 60, 0)), false);
        state.material = bricks;
        backend.result = new BuildResult(
            "Filled",
            new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 2)), 1, -1),
            null,
            true);
        builds.fill();
        BlockPos origin = new BlockPos(0, 0, 0);
        builds.loadClipboard(new BlockClipboard(origin, List.of(new BlockClipboard.Cell(origin, material.block()))));
        workspace.selectTool(Tool.CLIPBOARD);
        placement = "Aiming";
        workspace.layout(1280, 900);
        workspace.undo();
        state.pasteHistory.move(at);
        clickControl(workspace, label("Turn Y"), 0);
        BlockTransform turn = state.pasteTransform;
        assertFalse(turn.identity());
        workspace.undo();
        assertTrue(state.pasteTransform.identity());
        assertEquals(at, state.pasteAnchor);
        workspace.undo();
        assertNull(state.pasteAnchor);
        workspace.undo();
        assertTrue(
            workspace.toastTexts()
                .contains("No paste adjustments to undo. Use Edit → Undo world edit."));
        workspace.redo();
        assertEquals(at, state.pasteAnchor);
        workspace.redo();
        assertEquals(turn, state.pasteTransform);
        workspace.redo();
        assertTrue(
            workspace.toastTexts()
                .contains("No paste adjustments to redo. Use Edit → Redo world edit."));
        assertTrue(backend.last instanceof BuildRequest.Fill);
        placement = "";
        workspace.undo();
        assertTrue(backend.last instanceof BuildRequest.Navigate);
    }

    @Test
    public void mirrorPasteActionCanBeUndoneOnActiveAndRestoredDrafts() {
        BlockPos origin = new BlockPos(0, 0, 0);
        BlockPos at = new BlockPos(0, 60, 0);
        builds.loadClipboard(new BlockClipboard(origin, List.of(new BlockClipboard.Cell(origin, material.block()))));
        workspace.selectTool(Tool.CLIPBOARD);
        placement = "Aiming";
        state.pasteHistory.move(at);
        ToolSearch.Result mirror = ToolSearch.favorite("CLIPBOARD.MIRROR_X");
        for (boolean restore : new boolean[] { false, true }) {
            if (restore) workspace.selectTool(Tool.BOX);
            mirror.activate(state, workspace::selectTool);
            assertEquals(BlockTransform.NONE.mirrored(0), state.pasteTransform);
            assertEquals(at, state.pasteAnchor);
            workspace.undo();
            assertEquals(BlockTransform.NONE, state.pasteTransform);
            assertEquals(at, state.pasteAnchor);
        }
    }

    @Test
    public void switchingToolsPreservesPasteHistoryAndTheRedoBranch() {
        BlockPos at = new BlockPos(0, 60, 0);
        BlockPos origin = new BlockPos(0, 0, 0);
        builds.loadClipboard(new BlockClipboard(origin, List.of(new BlockClipboard.Cell(origin, material.block()))));
        workspace.selectTool(Tool.CLIPBOARD);
        placement = "Aiming";
        state.pasteHistory.move(at);
        state.frame.turn(state, builds.clipboard(), BlockTransform.NONE.mirrored(0));
        workspace.undo();
        workspace.selectTool(Tool.BOX);
        assertTrue(placement.isEmpty());
        assertNull(state.pasteAnchor);
        workspace.selectTool(Tool.CLIPBOARD);
        assertEquals(at, state.pasteAnchor);
        workspace.redo();
        assertEquals(BlockTransform.NONE.mirrored(0), state.pasteTransform);
        workspace.undo();
        state.pasteHistory.move(new BlockPos(3, 60, 0));
        workspace.redo();
        assertTrue(state.pasteTransform.identity());
        assertNull(backend.last);
    }

    @Test
    public void pastedCoordinatesEditTheTurnedCornerAndResetKeepsThePin() {
        workspace.selectTool(Tool.CLIPBOARD);
        BlockPos origin = new BlockPos(0, 0, 0);
        BlockClipboard row = new BlockClipboard(
            new BlockPos(4, 0, 0),
            List.of(new BlockClipboard.Cell(origin, material.block())));
        builds.loadClipboard(row);
        placement = "Aiming";
        workspace.layout(1280, 900);
        Rect turn = controls(workspace, label("Turn Y")).get(0);
        Rect snap = controls(workspace, label("Snap to ground")).get(0);
        assertEquals("Right-click a face to pin the paste preview first", tooltipAt(snap.x + 5, snap.y + 5));
        clickControl(workspace, label("Turn Y"), 0);
        state.pasteAnchor = new BlockPos(20, 64, 10);
        workspace.layout(1280, 900);
        assertEquals(turn.y, controls(workspace, label("Turn Y")).get(0).y);
        assertEquals(snap.y, controls(workspace, label("Snap to ground")).get(0).y);
        clickControl(workspace, widget -> widget instanceof NumberField field && field.help.startsWith("World X"), 0);
        workspace.input.key(UiKey.OTHER, '7', false, false);
        workspace.input.key(UiKey.OTHER, '3', false, false);
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        Cuboid span = row.span(state.pasteAnchor);
        assertEquals(73, state.pasteTransform.apply(span, span).min.x);
        assertFalse(state.pasteTransform.identity());
        BlockPos pin = state.pasteAnchor;
        clickControl(workspace, label("Reset"), 0);
        assertEquals(BlockTransform.NONE, state.pasteTransform);
        assertEquals(pin, state.pasteAnchor);
        workspace.undo();
        assertFalse(state.pasteTransform.identity());
        assertEquals(pin, state.pasteAnchor);
        workspace.undo();
        assertEquals(new BlockPos(20, 64, 10), state.pasteAnchor);
        workspace.redo();
        assertEquals(pin, state.pasteAnchor);
        clickControl(workspace, label("Snap to ground"), 0);
        assertEquals(60, state.pasteAnchor.y);
        workspace.undo();
        assertEquals(pin, state.pasteAnchor);
        assertSame(row, builds.clipboard());
    }

    @Test
    public void repeatedDeleteClickAndEnterCannotRemoveASchematic() {
        schematic = new SchematicImport(null, List.of(), "");
        for (int width : new int[] { 680, 1920 }) {
            int height = width == 680 ? 410 : 1080;
            workspace.layout(width, height);
            clickControl(workspace, label("Schematics"), 0);
            clickControl(workspace, label("Browse schematics…"), 0);
            Rect delete = controls(workspace, label("Delete")).get(0);
            clickControl(workspace, label("Delete"), 0);
            workspace.layout(width, height);
            Rect confirm = controls(workspace, label("Move to Trash")).get(0);
            assertTrue(confirm.bottom() < delete.y);
            click(delete.x + delete.width / 2, delete.y + 5);
            assertEquals(0, deletions);
            if (workspace.input.popupOpen()) workspace.dismissInput();
            clickControl(workspace, label("Schematics"), 0);
            clickControl(workspace, label("Browse schematics…"), 0);
            clickControl(workspace, label("Delete"), 0);
            workspace.input.key(UiKey.ENTER, '\r', false, false);
            assertEquals(0, deletions);
            assertEquals(1, controls(workspace, label("Delete")).size());
            workspace.dismissInput();
        }
    }

    @Test
    public void missingSchematicBlocksAreReviewedBeforeReplacingTheClipboard() {
        BlockPos at = new BlockPos(0, 0, 0);
        BlockClipboard previous = new BlockClipboard(at, List.of(new BlockClipboard.Cell(at, material.block())));
        builds.loadClipboard(previous);
        schematic = new SchematicImport(
            BlockClipboard.imported(at, List.of(), Set.of(at), List.of()),
            List.of(new SchematicImport.Missing("example:plaster", List.of(at))),
            "1 block type missing (example: 1)");
        workspace.layout(1280, 720);
        clickControl(workspace, label("Schematics"), 0);
        clickControl(workspace, label("Browse schematics…"), 0);
        workspace.input.key(UiKey.ENTER, '\0', false, false);

        assertTrue(workspace.input.popupOpen());
        assertSame(previous, builds.clipboard());
        assertEquals(0, pasteStarts);

        clickControl(workspace, label("Choose replacement…"), 0);
        assertTrue(workspace.editingText());
        assertTrue(workspace.dismissInput());
        workspace.layout(1280, 720);
        assertTrue(workspace.input.popupOpen());
        assertSame(previous, builds.clipboard());

        clickControl(workspace, label("Choose replacement…"), 0);
        for (char letter : "mossy".toCharArray()) workspace.input.key(UiKey.OTHER, letter, false, false);
        workspace.input.key(UiKey.TAB, '\0', false, false);
        workspace.input.key(UiKey.ENTER, '\0', false, false);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, label(mossy.name)).size());
        assertSame(previous, builds.clipboard());
        assertEquals(0, pasteStarts);
        clickControl(workspace, label("Place"), 0);

        assertFalse(workspace.input.popupOpen());
        assertEquals(1, pasteStarts);
        assertEquals(mossy.block(), builds.clipboard().cells.get(0).block);
        assertTrue(builds.clipboard().omitted.isEmpty());
    }

    @Test
    public void nearbyReplaceCanEditMatchesWithoutLeavingThePinOrChangingTheOutput() {
        workspace.selectTool(Tool.ERASE);
        state.eraseMode = BuildRequest.Erase.Mode.REPLACE_NEAR;
        state.material = bricks;
        BlockPos pin = new BlockPos(-1, 64, 10);
        state.editPin = pin;
        workspace.layout(1280, 720);
        assertFalse(workspace.applyRegionTool());
        assertEquals(1, controls(workspace, label("Replace nearby").and(help("Add a block to match"))).size());
        clickControl(workspace, label("Add block"), 0);
        assertTrue(workspace.editingText());
        clickPickerBlock(0, false);
        workspace.layout(1280, 720);
        assertSame(material, state.replaceSources.get(0).material);
        assertSame(bricks, state.material);
        assertEquals(pin, state.editPin);
        assertTrue(workspace.applyRegionTool());
        BuildRequest.Replace request = (BuildRequest.Replace) backend.last;
        assertEquals(EditorState.MatchEntry.entries(state.replaceSources), request.sources());
        clickControl(workspace, help("Remove Stone"), 0);
        assertTrue(state.replaceSources.isEmpty());
        assertFalse(workspace.applyRegionTool());
    }

    @Test
    public void erasePreviewDoesNotArmTheHoverOrChangeTheRegionRequest() {
        workspace.selectTool(Tool.ERASE);
        state.eraseMode = BuildRequest.Erase.Mode.CONNECTED;
        state.targetPreviewStatus = "Partial preview · 8 blocks";
        workspace.layout(680, 410);
        assertFalse(workspace.applyRegionTool());
        assertEquals(
            1,
            controls(workspace, label("Erase connected").and(help("Right-click a block to pin it"))).size());
        state.editPin = new BlockPos(2, 60, 2);
        workspace.layout(680, 410);
        clickControl(workspace, label("Region"), 0);
        workspace.layout(680, 410);
        assertNull(state.editPin);
        assertFalse(workspace.applyRegionTool());
        assertEquals(1, controls(workspace, label("Erase selection").and(help("Select a region to erase"))).size());
        Cuboid region = new Cuboid(new BlockPos(0, 62, 0), new BlockPos(2, 62, 2));
        state.selection.commit(region, false);
        state.targetPreviewStatus = "Unloaded chunks · Erase whole selection";
        workspace.layout(680, 410);
        assertTrue(workspace.applyRegionTool());
        assertEquals(List.of(region), ((BuildRequest.Erase) backend.last).selection());
    }

    @Test
    public void surfaceTreatmentsPreferThePinUntilUseSelectionReleasesIt() {
        workspace.selectTool(Tool.SURFACE);
        Cuboid region = new Cuboid(new BlockPos(0, 62, 0), new BlockPos(2, 62, 2));
        state.selection.commit(region, false);
        BlockPos pin = new BlockPos(20, 64, -1);
        for (EditorState.SurfaceMode mode : EditorState.SurfaceMode.values()) {
            if (mode.terrain == null) continue;
            state.surfaceMode = mode;
            state.editPin = pin;
            workspace.layout(680, 410);
            assertTrue(workspace.applyRegionTool());
            BuildRequest.Surface pinned = (BuildRequest.Surface) backend.last;
            assertEquals(mode.terrain, pinned.mode());
            assertEquals(pin, pinned.seed());
            assertTrue(
                pinned.selection()
                    .isEmpty());

            clickControl(workspace, label("Use selection"), 0);
            workspace.layout(680, 410);
            assertSame(pinned, backend.last);
            assertNull(state.editPin);
            assertTrue(workspace.applyRegionTool());
            BuildRequest.Surface selected = (BuildRequest.Surface) backend.last;
            assertNull(selected.seed());
            assertEquals(List.of(region), selected.selection());
        }
    }

    @Test
    public void swapKeepsExactMetadataAndNearbyPinWithoutApplyingAnEdit() {
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        state.replacing = state.replaceKeepOrientation = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        workspace.layout(680, 410);
        clickControl(workspace, label("Swap"), 0);
        assertSame(mossy, state.material);
        assertSame(bricks, state.replaceSources.get(0).material);
        assertTrue(state.replaceKeepOrientation);

        workspace.selectTool(Tool.ERASE);
        state.eraseMode = BuildRequest.Erase.Mode.REPLACE_NEAR;
        BlockPos pin = new BlockPos(-1, 64, 10);
        state.editPin = pin;
        workspace.layout(1280, 720);
        clickControl(workspace, label("Swap"), 0);
        assertSame(bricks, state.material);
        assertSame(mossy, state.replaceSources.get(0).material);
        assertEquals(pin, state.editPin);
        assertNull(backend.last);
    }

    @Test
    public void swapReversesAllExactPairsWithoutWritingOrLosingWeights() {
        workspace.selectTool(Tool.FILL);
        state.replacing = state.weightedFill = state.replacePaired = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        state.replaceSources.add(new EditorState.MatchEntry(bricks));
        state.fillMix.add(new EditorState.MixEntry(bricks));
        state.fillMix.add(new EditorState.MixEntry(mossy));
        state.fillMix.get(0).weight = 8;
        workspace.layout(1280, 720);
        clickControl(workspace, label("Swap"), 0);
        assertSame(bricks, state.replaceSources.get(0).material);
        assertSame(mossy, state.replaceSources.get(1).material);
        assertSame(mossy, state.fillMix.get(0).material);
        assertSame(bricks, state.fillMix.get(1).material);
        assertEquals(8, state.fillMix.get(0).weight);
        assertNull(backend.last);
    }

    @Test
    public void swapNeverDiscardsMultipleMatchesWildcardOrWeightedOutput() {
        workspace.selectTool(Tool.FILL);
        state.replacing = true;
        state.material = bricks;
        EditorState.MatchEntry source = new EditorState.MatchEntry(mossy);
        state.replaceSources.add(source);
        state.replaceSources.add(new EditorState.MatchEntry(material));
        workspace.layout(1280, 720);
        clickControl(workspace, label("Swap"), 0);
        assertEquals(2, state.replaceSources.size());
        assertSame(source, state.replaceSources.get(0));
        state.replaceSources.remove(1);
        source.anyMetadata = true;
        workspace.layout(1280, 720);
        clickControl(workspace, label("Swap"), 0);
        assertSame(source, state.replaceSources.get(0));
        source.anyMetadata = false;
        state.weightedFill = true;
        workspace.layout(1280, 720);
        clickControl(workspace, label("Swap"), 0);
        assertSame(source, state.replaceSources.get(0));
        assertSame(bricks, state.material);
    }

    @Test
    public void replaceMatchPickerKeepsTheOutputBlock() {
        Material output = new Material("Dirt", "minecraft:dirt", 0, null);
        state.material = output;
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);

        clickControl(workspace, label("Replace"), 0);
        assertTrue(state.replacing);
        workspace.layout(1280, 720);
        clickControl(workspace, label("Add block"), 0);
        assertTrue(workspace.editingText());
        clickPickerBlock(0, false);
        assertSame(material, state.replaceSources.get(0).material);
        assertSame(output, state.material);
        assertFalse(workspace.input.popupOpen());
    }

    @Test
    public void weightedOutputAddsUniqueVariantsEditsWeightsAndRemovesRows() {
        state.material = material;
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);

        clickControl(workspace, label("Weighted"), 0);
        workspace.layout(1280, 720);
        assertTrue(state.usesFillMix());
        assertSame(material, state.fillMix.get(0).material);

        clickControl(workspace, label("Add block"), 0);
        assertTrue(workspace.editingText());
        clickPickerBlock(0, true);
        assertTrue(workspace.input.popupOpen());
        workspace.dismissInput();
        workspace.layout(1280, 720);
        assertSame(bricks, state.fillMix.get(1).material);
        clickControl(
            workspace,
            widget -> widget.tooltip(widget.bounds.x, widget.bounds.y)
                .startsWith("Relative weight"),
            1);
        workspace.input.key(UiKey.A, 'a', false, true);
        workspace.input.key(UiKey.OTHER, '3', false, false);
        assertTrue(workspace.editingText());
        assertEquals(3, state.fillMix.get(1).weight);

        workspace.input.key(UiKey.UP, '\0', false, false);
        assertEquals(4, state.fillMix.get(1).weight);
        workspace.input.key(UiKey.UP, '\0', true, false);
        assertEquals(14, state.fillMix.get(1).weight);
        workspace.input.key(UiKey.DOWN, '\0', true, false);
        assertEquals(4, state.fillMix.get(1).weight);
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        assertEquals(3, state.fillMix.get(1).weight);
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        assertEquals(1, state.fillMix.get(1).weight);
        workspace.input.key(UiKey.UP, '\0', false, false);
        workspace.input.key(UiKey.UP, '\0', false, false);

        clickControl(workspace, help("Change this block variant and keep its weight"), 1);
        assertTrue(workspace.editingText());
        clickPickerBlock(1, false);
        assertSame(mossy, state.fillMix.get(1).material);
        assertEquals(3, state.fillMix.get(1).weight);

        workspace.layout(1280, 720);
        clickControl(workspace, help("Remove Mossy stone bricks from the mix"), 0);
        workspace.layout(1280, 720);
        assertEquals(1, state.fillMix.size());
        clickControl(workspace, help("Remove Stone from the mix"), 0);
        assertTrue(state.fillMix.isEmpty());
        assertSame(material, state.material);
        clickControl(workspace, label("Single"), 0);
        clickControl(workspace, label("Weighted"), 0);
        assertTrue(state.usesFillMix());
        assertTrue(state.fillMix.isEmpty());
    }

    @Test
    public void polygonDepthChangesPreviewCommitAndUndoTogether() {
        workspace.selectTool(Tool.POLYGON);
        for (var point : List
            .of(new BlockPos(0, 1, 0), new BlockPos(4, 3, 0), new BlockPos(4, 3, 2), new BlockPos(0, 1, 2)))
            state.addPolygonPoint(point, 256);
        workspace.layout(1280, 720);
        assertEquals(
            21,
            state.polygonBoxes(256)
                .stream()
                .mapToLong(Cuboid::volume)
                .sum());
        clickControl(workspace, label("Connected surface"), 0);
        assertTrue(state.commitPolygon(256));
        assertEquals(45, state.selection.count());
        workspace.undo();
        workspace.layout(1280, 720);
        clickControl(workspace, label("Solid columns"), 0);
        assertFalse(state.canNavigatePoints(false));
        assertTrue(state.commitPolygon(256));
        assertEquals(15, state.selection.count());
    }

    @Test
    public void polygonUndoKeepsThePreviousRegionAndRedoesPointsBeforeTheCommit() {
        workspace.selectTool(Tool.POLYGON);
        BlockPos first = new BlockPos(10, 64, 10);
        state.selection.commit(new Cuboid(first, first), false);
        var points = List.of(new BlockPos(0, 64, 0), new BlockPos(3, 64, 0), new BlockPos(3, 64, 3));
        for (BlockPos point : points) state.addPolygonPoint(point, 256);
        assertTrue(state.commitPolygon(256));
        long count = state.selection.count();
        workspace.undo();
        assertEquals(points, state.polygon);
        assertEquals(first, state.selection.activeBox().min);
        for (int i = 0; i < 4; i++) workspace.undo();
        assertTrue(state.polygon.isEmpty());
        assertNull(backend.last);
        for (int i = 0; i < 3; i++) workspace.redo();
        assertEquals(points, state.polygon);
        workspace.redo();
        assertEquals(count, state.selection.count());
        assertTrue(state.polygon.isEmpty());
        for (BlockPos point : points) state.addPolygonPoint(point, 256);
        assertTrue(state.commitPolygon(256));
        workspace.undo();
        assertEquals(count, state.selection.count());
        assertEquals(points, state.polygon);
        assertNull(backend.last);
    }

    @Test
    public void isolationSurvivesGrowthBeyondOneMillionCells() {
        workspace.selectTool(Tool.BOX);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(63, 255, 63)), false);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Isolate"), 0);
        assertTrue(state.isolated);
        assertSame(Tool.BOX, state.tool);
        workspace.selectTool(Tool.FILL);
        state.selection.commit(new Cuboid(new BlockPos(64, 0, 0), new BlockPos(64, 0, 0)), true);
        workspace.layout(1920, 1080);
        assertTrue(state.isolated);
        clickControl(workspace, label("Show world"), 0);
        assertSame(Tool.FILL, state.tool);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Isolate"), 0);
        assertTrue(state.isolated);
    }

    @Test
    public void longInspectorScrollsTogetherAbovePinnedAction() {
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        state.weightedFill = true;
        state.fillMix.add(new EditorState.MixEntry(bricks));
        state.fillMix.add(new EditorState.MixEntry(mossy));
        state.globalMask.blocks.add(new EditorState.MatchEntry(material));
        workspace.layout(1920, 960);
        Rect collapsed = controls(workspace, help("Expand Mask")).get(0);
        clickControl(workspace, help("Expand Mask"), 0);
        workspace.layout(1920, 960);
        Rect target = controls(workspace, label("Volume")).get(0);
        Rect mask = controls(workspace, label("Use mask for Fill / Replace")).get(0);
        Rect action = controls(workspace, label("Fill").and(w -> ((Button) w).primary)).get(0);
        Rect header = controls(workspace, help("Collapse Mask")).get(0);
        assertEquals(collapsed.width, header.width);
        assertTrue(header.right() <= 1920 - 8);
        assertTrue(
            controls(workspace, label("Sets")).get(0)
                .right() <= header.right());
        workspace.scroll(mask.x + 8, mask.y + 8, -1);
        workspace.layout(1920, 960);
        assertEquals(target.y - 32, controls(workspace, label("Volume")).get(0).y);
        assertEquals(mask.y - 32, controls(workspace, label("Use mask for Fill / Replace")).get(0).y);
        assertEquals(action.y, controls(workspace, label("Fill").and(w -> ((Button) w).primary)).get(0).y);
    }

    @Test
    public void toolActionRemainsVisibleWhenItsInspectorIsCollapsed() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 1)), false);
        state.material = material;
        workspace.selectTool(Tool.FILL);
        workspace.layout(680, 420);

        clickControl(workspace, help("Collapse " + Tool.FILL.title), 0);
        workspace.layout(680, 420);
        assertEquals(1, controls(workspace, help("Choose a block from the palette")).size());
        clickControl(workspace, help("Collapse Material"), 0);
        workspace.layout(680, 420);
        assertTrue(controls(workspace, help("Choose a block from the palette")).isEmpty());
        workspace.input.move(535, 370);
        assertEquals("Calculating changes…", workspace.input.tooltip());
    }

    @Test
    public void smoothSelectionStaysReachableAndExplainsTheSelectionLimit() {
        workspace.selectTool(Tool.SMOOTH);
        workspace.layout(680, 410);
        Rect action = controls(workspace, label("Smooth selection")).get(0);
        assertEquals("Select a region or drag the brush on terrain", tooltipAt(action.x + 5, action.y + 5));
        BlockPos origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, new BlockPos(128, 63, 127)), false);
        workspace.layout(680, 410);
        assertFalse(builds.canSmoothSelection());
        assertTrue(builds.canSculpt());
        assertEquals(action.y, controls(workspace, label("Smooth selection")).get(0).y);
        assertEquals("Select up to 1,048,576 blocks or use the brush", tooltipAt(action.x + 5, action.y + 5));
        state.selection.commit(new Cuboid(origin, new BlockPos(127, 63, 127)), false);
        workspace.layout(680, 410);
        assertTrue(builds.canSmoothSelection());
        clickControl(workspace, label("Smooth selection"), 0);
        assertTrue(backend.last instanceof BuildRequest.SmoothSelection);
    }

    @Test
    public void heightmapUsesBoxHeightAndCurrentMaterialAndOnlyStartsAPreview() {
        state.selection.commit(new Cuboid(new BlockPos(0, 20, 0), new BlockPos(1, 24, 1)), false);
        state.material = mossy;
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Schematics"), 0);
        clickControl(workspace, label("Heightmap…"), 0);
        assertTrue(workspace.editingText());
        clickControl(workspace, label("Preview paste"), 0);
        assertFalse(workspace.input.popupOpen());
        assertEquals(1, pasteStarts);
        assertNull(backend.last);
        assertEquals(4, builds.clipboard().extent.y);
        assertEquals(mossy.block(), builds.clipboard().cells.get(0).block);
    }

    @Test
    public void sculptTaperChangesThePreviewAndHidesForFlat() {
        workspace.selectTool(Tool.SCULPT);
        workspace.layout(1280, 900);
        Predicate<Widget> taper = widget -> widget instanceof NumberSlider slider
            && slider.help.startsWith("Share of the brush radius");
        Rect slider = controls(workspace, taper).get(0);
        click(slider.x + 6, slider.y + 12);
        assertEquals(
            1,
            state.sculptProfile()
                .taper());
        clickControl(workspace, label("Flat"), 0);
        workspace.layout(1280, 900);
        assertTrue(controls(workspace, taper).isEmpty());
        clickControl(workspace, label("Soft"), 0);
        workspace.layout(1280, 900);
        assertEquals(
            1,
            state.sculptProfile()
                .taper());
        assertEquals(1, controls(workspace, taper).size());
    }

    @Test
    public void falloffOnlyAppearsForVariableHeightBrushes() {
        workspace.selectTool(Tool.SCULPT);
        workspace.layout(1280, 900);
        clickControl(workspace, label("Linear"), 0);
        assertEquals("Linear", state.sculptFalloff.label);
        for (String mode : List.of(
            "Raise",
            "Lower",
            "Roughen",
            "Blend",
            "Riverbed",
            "Terrace",
            "Talus",
            "Gravity",
            "Naturalize",
            "Flatten")) {
            clickControl(workspace, label(mode), 0);
            workspace.layout(1280, 900);
            boolean supported = List.of("Raise", "Lower", "Roughen", "Blend", "Riverbed")
                .contains(mode);
            assertEquals(mode, supported, !controls(workspace, label("Linear")).isEmpty());
            assertEquals(mode, supported, state.sculptProfile() != null);
        }
    }

    @Test
    public void sphereSearchOpensVolumePaintAndKeepsAnExistingWidth() {
        var result = new ToolSearch().results("sphere brush")
            .get(0);
        result.activate(state, workspace::selectTool);
        assertEquals(Tool.PAINT, state.tool);
        assertTrue(state.paintVolume);
        assertEquals("Sphere", state.brushFootprint.label);
        assertEquals(5, state.brushSize);
        state.brushSize = 9;
        result.activate(state, workspace::selectTool);
        assertEquals(9, state.brushSize);
    }

    @Test
    public void sculptStartsAtTenAndKeepsItsOwnSizeAcrossToolsAndPresets() {
        workspace.selectTool(Tool.SCULPT);
        assertEquals(10, state.brushSize);
        state.brushSize = 7;
        preferences.savePreset(0, state);
        state.brushSize = 1;
        workspace.selectTool(Tool.PAINT);
        assertEquals(1, state.brushSize);
        state.brushSize = 3;
        workspace.selectTool(Tool.SCULPT);
        assertEquals(1, state.brushSize);
        workspace.selectTool(Tool.PAINT);
        workspace.recallPreset(0);
        assertEquals(7, state.brushSize);
        workspace.selectTool(Tool.PAINT);
        assertEquals(3, state.brushSize);
    }

    @Test
    public void flightSpeedRestoresAndResetsWithInterfaceSettings() {
        state.cameraSpeedSteps = 23;
        workspace.saveInterface();
        workspace.restoreInterface(DEFAULT);
        assertEquals(1.0, state.cameraSpeed(), 0);
        workspace.restoreInterface(preferences.appearance);
        assertEquals(5.75, state.cameraSpeed(), 0);
    }

    private ToolInspector sculptInspector() {
        workspace.selectTool(Tool.SCULPT);
        workspace.layout(1280, 720);
        List<ToolInspector> found = new ArrayList<>();
        controls(workspace, widget -> {
            if (widget instanceof ToolInspector inspector) found.add(inspector);
            return false;
        });
        return found.get(0);
    }

    private static int layoutInspector(ToolInspector inspector, int width) {
        int height = inspector.bodyHeight(width, 500);
        Rect area = new Rect(10, 20, width, height);
        inspector.layout(area, true, area, Rect.EMPTY, false, false);
        return height;
    }

    @Test
    public void sculptGridAndConditionalRowsFitTheirMeasuredHeight() {
        ToolInspector inspector = sculptInspector();
        Input input = new Input(inspector);
        for (int width : new int[] { 226, 315, 316, 317, 387 }) {
            int grid = width < 316 ? 97 : 73;
            for (Terrain.Mode mode : Terrain.Mode.values()) {
                if (mode == Terrain.Mode.SMOOTH) continue;
                state.sculptMode = mode;
                for (Terrain.Falloff curve : List.of(Terrain.Falloff.SOFT, Terrain.Falloff.FLAT)) {
                    state.sculptFalloff = curve;
                    int height = layoutInspector(inspector, width);
                    int rows = switch (mode) {
                        case GRAVITY, NATURALIZE -> 3;
                        case FLATTEN -> 4;
                        case TERRACE, TALUS -> 5;
                        default -> curve == Terrain.Falloff.FLAT ? 6 : 7;
                    };
                    assertEquals(mode.label, grid + rows * 30, height);
                    LabelPaint paint = new LabelPaint();
                    input.draw(paint);
                    assertEquals(20 + grid, paint.labels.get("Size").y);
                    assertEquals(mode.usesFalloff(), paint.labels.containsKey("Falloff"));
                    assertEquals(state.usesSculptTaper(), paint.labels.containsKey("Taper"));
                    assertEquals(mode == Terrain.Mode.TERRACE, paint.labels.containsKey("Step"));
                    List<Rect> occupied = new ArrayList<>();
                    for (Widget child : inspector.childrenView()) {
                        if (!child.visible || !(child instanceof Button || child instanceof Slider)) continue;
                        Rect area = child.bounds;
                        assertTrue(area.x >= 10 && area.right() <= 10 + width);
                        assertTrue(area.y >= 20 && area.bottom() <= 20 + height);
                        for (Rect other : occupied) {
                            Rect overlap = area.intersect(other);
                            assertTrue(mode.label, overlap.width == 0 || overlap.height == 0);
                        }
                        occupied.add(area);
                        if (label("Terrace").test(child)) assertEquals(width < 316 ? 44 : 20, area.y);
                        if (label("Sphere brush · Material / Air").test(child))
                            assertEquals(height + 15, area.bottom());
                    }
                    assertEquals(
                        20 + height - 5,
                        occupied.stream()
                            .mapToInt(Rect::bottom)
                            .max()
                            .getAsInt());
                }
            }
        }
    }

    @Test
    public void sculptDraftTracksItsSliderAcrossTheBreakpointAndDisappearsWithTheRow() {
        ToolInspector inspector = sculptInspector();
        Input input = new Input(inspector);
        state.sculptMode = Terrain.Mode.RAISE;
        state.sculptFalloff = Terrain.Falloff.SOFT;
        layoutInspector(inspector, 315);
        List<Widget> original = new ArrayList<>(inspector.childrenView());
        int before = state.sculptStrength;
        input.down(270, 20 + 97 + 90 + 10, 0, true);
        input.up(270, 217, 0);
        Widget draft = input.focusedWidget();
        assertTrue(inspector.editingText());
        input.key(UiKey.OTHER, '4', false, false);
        for (int i = 0; i < 30; i++) {
            int width = i % 2 == 0 ? 317 : 226;
            layoutInspector(inspector, width);
            input.reconcileLayout();
            assertSame(draft, input.focusedWidget());
            assertEquals(10 + width, draft.bounds.right());
            assertEquals(20 + (width >= 316 ? 73 : 97) + 90, draft.bounds.y);
            inspector.bodyHeight(316, 500);
            input.draw(new LabelPaint());
            assertSame(draft, input.focusedWidget());
            assertEquals(before, state.sculptStrength);
            assertEquals(original, inspector.childrenView());
        }
        input.key(UiKey.ENTER, '\r', false, false);
        assertEquals(4, state.sculptStrength);
        input.down(200, 217, 0, true);
        input.up(200, 217, 0);
        assertSame(draft, input.focusedWidget());
        input.key(UiKey.OTHER, '2', false, false);
        state.sculptMode = Terrain.Mode.TERRACE;
        layoutInspector(inspector, 316);
        input.reconcileLayout();
        assertFalse(input.hasFocus());
        assertFalse(input.key(UiKey.ENTER, '\r', false, false));
        assertEquals(4, state.sculptStrength);
        assertFalse(inspector.editingText());
    }

    @Test
    public void aCapturedTaperSurvivesResizeButCannotDragAfterFlatOrPointerRelease() {
        ToolInspector inspector = sculptInspector();
        Input input = new Input(inspector);
        state.sculptMode = Terrain.Mode.RAISE;
        state.sculptFalloff = Terrain.Falloff.SOFT;
        layoutInspector(inspector, 315);
        input.down(110, 20 + 97 + 150 + 10, 0);
        assertTrue(input.hasCapture());
        layoutInspector(inspector, 316);
        input.reconcileLayout();
        assertTrue(input.hasCapture());
        input.move(140, 250);
        int taper = state.sculptTaper;
        state.sculptFalloff = Terrain.Falloff.FLAT;
        layoutInspector(inspector, 316);
        input.reconcileLayout();
        assertFalse(input.hasCapture());
        input.up(500, 300, 0);
        assertEquals(taper, state.sculptTaper);
        state.sculptFalloff = Terrain.Falloff.SOFT;
        layoutInspector(inspector, 316);
        input.down(110, 253, 0);
        assertTrue(input.hasCapture());
        input.releasePointer();
        int released = state.sculptTaper;
        input.up(500, 300, 0);
        assertEquals(released, state.sculptTaper);
        assertFalse(input.hasCapture());
    }

    @Test
    public void dismissingAPopupAfterAModeChangeDoesNotRestoreAHiddenSlider() {
        ToolInspector inspector = sculptInspector();
        Input input = new Input(inspector);
        state.sculptMode = Terrain.Mode.RAISE;
        layoutInspector(inspector, 316);
        input.down(110, 193, 0);
        input.up(110, 193, 0);
        assertTrue(input.hasFocus());
        int strength = state.sculptStrength;
        Widget popup = new Widget();
        popup.bounds = new Rect(10, 20, 40, 30);
        input.openPopup(popup);
        state.sculptMode = Terrain.Mode.FLATTEN;
        layoutInspector(inspector, 316);
        input.reconcileLayout();
        assertTrue(input.down(140, 120, 0));
        input.up(140, 120, 0);
        assertFalse(input.popupOpen());
        assertFalse(input.key(UiKey.RIGHT, '\0', false, false));
        assertEquals(strength, state.sculptStrength);
    }

    @Test
    public void sculptScrollClipsControlsAndToolSwitchCancelsCapturedButton() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.heights[1] = 125;
        Workspace editor = withLayout(saved);
        editor.selectTool(Tool.SCULPT);
        editor.layout(1280, 720);
        Rect raise = controls(editor, label("Raise")).get(0);
        editor.scroll(raise.x, raise.y, -2);
        editor.layout(1280, 720);
        assertTrue(controls(editor, label("Raise")).isEmpty());
        tabTo(editor, label("Gravity"), false);
        editor.layout(1280, 720);
        assertEquals(22, controls(editor, label("Gravity")).get(0).height);
        editor.input.key(UiKey.ENTER, '\r', false, false);
        editor.layout(1280, 720);
        assertEquals(Terrain.Mode.GRAVITY, state.sculptMode);
        editor.selectTool(Tool.SCULPT);
        editor.layout(1280, 720);
        editor.input.down(raise.x + 5, raise.y + 5, 0);
        assertTrue(editor.input.hasCapture());
        editor.selectTool(Tool.HOLLOW);
        editor.layout(1280, 720);
        assertFalse(editor.input.hasCapture());
        editor.input.up(raise.x + 5, raise.y + 5, 0);
        assertEquals(Terrain.Mode.GRAVITY, state.sculptMode);
        assertEquals(EditorState.Stroke.IDLE, state.stroke);
    }

    @Test
    public void sculptKeepsTheFootprintAndFilterInPlaceAndHidesUnusedSettings() {
        workspace.selectTool(Tool.SCULPT);
        workspace.layout(680, 410);
        assertEquals(Theme.CONTROL_HEIGHT, controls(workspace, label("Linear")).get(0).height);
        Rect footprint = controls(workspace, label("Sphere")).get(0);
        Rect filter = controls(workspace, label("Natural terrain only")).get(0);
        for (String mode : List.of("Flatten", "Terrace", "Talus", "Roughen")) {
            clickControl(workspace, label(mode), 0);
            workspace.layout(680, 410);
            assertEquals(mode, state.sculptMode.label);
            assertEquals(filter.y, controls(workspace, label("Natural terrain only")).get(0).y);
        }
        for (String mode : List.of("Gravity", "Naturalize")) {
            clickControl(workspace, label(mode), 0);
            workspace.layout(680, 410);
            assertEquals(footprint.y, controls(workspace, label("Sphere")).get(0).y);
            assertTrue(controls(workspace, label("Natural terrain only")).isEmpty());
        }
        assertTrue(state.naturalTerrain);
    }

    @Test
    public void hiddenBrushMaterialOpensTheOutputPickerWithoutChangingTools() {
        workspace.selectTool(Tool.PAINT);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, label("Choose output block")).isEmpty());
        clickControl(workspace, help("Collapse Material"), 0);
        workspace.layout(1280, 720);
        clickControl(workspace, label("Choose output block"), 0);
        assertTrue(workspace.input.popupOpen());
        workspace.input.closePopup();
        state.weightedFill = true;
        workspace.layout(1280, 720);
        clickControl(workspace, label("Add output block"), 0);
        assertTrue(workspace.input.popupOpen());
        assertEquals(Tool.PAINT, state.tool);
    }

    @Test
    public void formulaBrushFootprintsHaveTheirFullHitArea() {
        workspace.selectTool(Tool.DEFORM);
        workspace.layout(1280, 900);
        clickControl(workspace, label("Brush"), 0);
        workspace.layout(1280, 900);
        Rect sphere = controls(workspace, label("Sphere")).get(0);
        assertEquals(Theme.CONTROL_HEIGHT, sphere.height);
        workspace.input.down(sphere.x + 5, sphere.bottom() - 1, 0);
        workspace.input.up(sphere.x + 5, sphere.bottom() - 1, 0);
        assertEquals("Sphere", state.brushFootprint.label);
    }

    @Test
    public void formulaTargetsStayPutAndInvalidSeedBlocksBothGesturesUntilCorrected() {
        workspace.selectTool(Tool.DEFORM);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2)), false);
        workspace.layout(1280, 720);
        Rect target = controls(workspace, label("Brush")).get(0);
        assertFalse(builds.canFormula());
        clickControl(workspace, label("Distort"), 0);
        workspace.layout(1280, 720);
        assertEquals(target.y, controls(workspace, label("Brush")).get(0).y);
        assertTrue(controls(workspace, label("Hollow")).isEmpty());
        assertTrue(controls(workspace, label("Normalized")).isEmpty());
        assertTrue(builds.canFormula());
        state.distortSeed = 999_999;
        workspace.layout(1280, 720);
        int seed = state.distortSeed;
        clickControl(workspace, w -> w instanceof NumberField field && field.help.startsWith("The same seed"), 0);
        workspace.input.key(UiKey.A, 'a', false, true);
        workspace.input.key(UiKey.BACKSPACE, '\b', false, false);
        assertEquals(seed, state.distortSeed);
        assertFalse(builds.canFormula());
        Rect action = controls(workspace, label("Distort selection")).get(0);
        assertEquals("Enter a seed from 0 to 999999", tooltipAt(action.x + 5, action.y + 5));
        clickControl(workspace, label("Brush"), 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, label("Distort selection")).isEmpty());
        assertFalse(builds.canSculpt());
        clickControl(workspace, label("New seed"), 0);
        assertTrue(builds.canSculpt());
        assertFalse(builds.canFormula());
    }

    @Test
    public void materialSectionShowsOnlyControlsTheToolUses() {
        state.weightedFill = true;
        workspace.selectTool(Tool.PAINT);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, label("Weighted")).size());

        workspace.selectTool(Tool.SHAPE);
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, help("Choose a block from the palette")).size());
        assertTrue(controls(workspace, label("Weighted")).isEmpty());

        workspace.selectTool(Tool.INSPECT);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, help("Collapse Material")).isEmpty());
        assertTrue(state.weightedFill);
    }

    @Test
    public void paletteSearchMatchesExactRegistryVariants() {
        Material wool = new Material("Wool", "minecraft:wool", 10, null);
        assertTrue(wool.matches(new String[] { "minecraft:wool" }));
        assertTrue(wool.matches(new String[] { "minecraft:wool:10" }));
        assertFalse(wool.matches(new String[] { "minecraft:wool:1" }));
    }

    @Test
    public void droppingOnTheSelectionChangesOnlyTheOutputAndPreservesReplace() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 1)), false);
        workspace.selectTool(Tool.FILL);
        state.material = material;
        state.replacing = true;
        state.replaceSources.add(new EditorState.MatchEntry(mossy));
        state.globalMask.solid = true;
        workspace.layout(1280, 720);

        state.target = new EditorState.Target(new BlockPos(9, 0, 0), "Stone", "minecraft:stone", 0);
        drag(MaterialPalette.chip(bricks), 20, 20, 640, 300);
        assertSame(material, state.material);
        assertNull(backend.last);
        state.target = new EditorState.Target(new BlockPos(0, 0, 0), "Stone", "minecraft:stone", 0);
        drag(MaterialPalette.chip(bricks), 20, 20, 640, 300);
        assertSame(bricks, state.material);
        assertNull(backend.last);
        BuildRequest.Replace draft = (BuildRequest.Replace) builds.fillRequest();
        assertEquals(EditorState.MatchEntry.entries(state.replaceSources), draft.sources());
        state.impact = new EditorState.Impact(draft, state.mask(), 5, 5, 0, false, false);
        assertFalse(workspace.applyRegionTool());
        assertNull(backend.last);
        state.impact = new EditorState.Impact(draft, state.mask(), 5, 0, 5, false, false);
        assertTrue(workspace.applyRegionTool());
        BuildRequest.Masked submitted = (BuildRequest.Masked) backend.last;
        assertEquals(state.mask(), submitted.mask());
        assertEquals(draft, submitted.edit());
    }

    @Test
    public void incompleteFillWaitsForReviewAndRejectsAnOutdatedConfirmation() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(159, 79, 159)), false);
        workspace.selectTool(Tool.FILL);
        state.material = bricks;
        workspace.layout(1280, 720);
        assertFalse(workspace.applyRegionTool());
        for (boolean unloaded : new boolean[] { true, false }) {
            state.impact = new EditorState.Impact(builds.fillRequest(), state.mask(), 0, 0, 0, !unloaded, unloaded);
            if (unloaded) {
                assertFalse(workspace.applyRegionTool());
                assertFalse(workspace.input.popupOpen());
                builds.fill();
                assertNull(backend.last);
                continue;
            }
            assertTrue(workspace.applyRegionTool());
            workspace.layout(1280, 720);
            assertNull(backend.last);
            workspace.input.key(UiKey.ENTER, '\r', false, false);
            assertFalse(workspace.input.popupOpen());
            assertNull(backend.last);
            clickControl(workspace, label("Review fill…"), 0);
            workspace.layout(1280, 720);
            state.material = material;
            clickControl(workspace, label("Fill anyway"), 0);
            assertNull(backend.last);
            state.material = bricks;
        }
        assertTrue(workspace.applyRegionTool());
        workspace.layout(1280, 720);
        clickControl(workspace, label("Fill anyway"), 0);
        assertEquals(builds.fillRequest(), backend.last);
    }

    @Test
    public void viewportRefusesADropWithoutASelection() {
        workspace.layout(1280, 720);

        drag(MaterialPalette.chip(bricks), 20, 20, 640, 300);

        assertEquals(null, backend.last);
    }

    @Test
    public void aBlockDraggedFromTheWorldLandsInTheOutputField() {
        state.material = material;
        state.target = new EditorState.Target(new BlockPos(0, 0, 0), "Mossy stone bricks", "minecraft:stonebrick", 1);
        workspace.selectTool(Tool.FILL);
        workspace.layout(1280, 720);
        workspace.input.move(640, 300);
        assertTrue(workspace.beginWorldDrag(0));
        workspace.input.move(700, 300);
        Rect field = null;
        for (Rect area : workspace.input.dropAreas()) if (!area.equals(workspace.activeViewport())) field = area;
        assertTrue(field != null);

        workspace.input.up(field.x + field.width / 2, field.y + field.height / 2, 0);

        assertEquals("minecraft:stonebrick", state.material.registry);
        assertEquals(1, state.material.metadata);
        assertEquals(null, backend.last);
    }

    private void startRecolor() {
        var origin = new BlockPos(0, 60, 0);
        state.selection.commit(new Cuboid(origin, new BlockPos(3, 64, 3)), false);
        workspace.selectTool(Tool.RECOLOR);
        state.recolor.tick(state.selection, p -> material.block(), b -> "Stone");
        workspace.layout(1280, 720);
        state.target = new EditorState.Target(origin, mossy.name, mossy.registry, mossy.metadata);
    }

    @Test
    public void undoReopensTheRecolorDraftOnlyWhenSourceBlocksReturn() {
        startRecolor();
        state.recolor.set(mossy.block());
        backend.result = new BuildResult(
            "Recolored",
            new BuildTimeline(List.of(new BuildTimeline.Entry("Recolor", 1)), 1, -1),
            null,
            true);
        builds.recolor();
        for (int i = 0; i < 5; i++) state.recolor.tick(state.selection, p -> mossy.block(), b -> "Mossy");
        assertFalse(state.recolor.canUndoColor());
        backend.result = new BuildResult("Undone", BuildTimeline.EMPTY, null);
        workspace.undo();
        assertEquals(new BuildRequest.Navigate(0), backend.last);
        for (int i = 0; i < 5; i++) state.recolor.tick(state.selection, p -> material.block(), b -> "Stone");
        assertEquals(
            mossy.block(),
            state.recolor.active()
                .output());
        assertTrue(state.recolor.canUndoColor());
    }

    @Test
    public void colorUndoNeverFallsThroughToAnEarlierWorldEdit() {
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(1, 60, 0)), false);
        state.material = bricks;
        backend.result = new BuildResult(
            "Filled",
            new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 2)), 1, -1),
            null,
            true);
        builds.fill();
        startRecolor();
        state.recolor.set(mossy.block());
        clickControl(workspace, label("Reset all"), 0);
        workspace.undo();
        assertEquals(
            mossy.block(),
            state.recolor.active()
                .output());
        workspace.undo();
        workspace.undo();
        assertEquals(
            material.block(),
            state.recolor.active()
                .output());
        assertTrue(backend.last instanceof BuildRequest.Fill);
        assertTrue(
            workspace.toastTexts()
                .contains("No color changes left. Use Edit → Undo world edit."));
        workspace.redo();
        assertEquals(
            mossy.block(),
            state.recolor.active()
                .output());
    }

    @Test
    public void undoRevealsTheRestoredColorUntilAnotherTileIsTargeted() {
        startRecolor();
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        int x = grid.x + 56;
        int y = grid.y + 10;
        click(x, y);
        assertEquals(
            bricks.block(),
            state.recolor.active()
                .output());
        workspace.input.key(UiKey.OTHER, 'z', false, true);
        workspace.undo();
        workspace.layout(1280, 720);
        assertEquals(
            material.block(),
            state.recolor.active()
                .output());
        assertNull(workspace.materialPreview(x, y, 0));
        assertNull(workspace.materialPreview(x, y, 400));
        assertNull(workspace.materialPreview(600, 300, 500));
        assertNull(workspace.materialPreview(600, 300, 900));
        assertNull(workspace.materialPreview(x + 46, y, 1000));
        assertSame(mossy, workspace.materialPreview(x + 46, y, 1200));
        workspace.redo();
        workspace.layout(1280, 720);
        assertNull(workspace.materialPreview(x + 46, y, 1300));
        assertNull(workspace.materialPreview(x + 46, y, 1500));
        assertTrue(workspace.input.key(UiKey.HOME, '\0', false, false));
        assertNull(workspace.materialPreview(600, 300, 1600));
        assertSame(material, workspace.materialPreview(600, 300, 1800));
    }

    @Test
    public void recolorKeepsBothPanelsAndTheSelectedGroupAcrossLaptopWidths() {
        startRecolor();
        var group = state.recolor.active();
        for (int width : new int[] { 1920, 1280, 1000, 999, 960, 920, 1280 }) {
            workspace.layout(width, width * 9 / 16);
            Rect world = workspace.viewport();
            Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
            Rect card = controls(workspace, label("Stone")).get(0);
            assertTrue(grid.right() <= world.x && card.x >= world.right());
            assertTrue(world.width >= (width >= 1280 ? width / 2 : width - 588));
            assertSame(group, state.recolor.active());
        }
    }

    @Test
    public void areaActionsWaitForAGroupWhileScanningALargeSelection() {
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(31, 69, 31)), false);
        workspace.selectTool(Tool.RECOLOR);
        state.recolor.tick(state.selection, p -> material.block(), b -> "Stone");
        workspace.layout(1280, 720);
        assertNull(state.recolor.active());
        for (String action : List.of("Limit area", "Protect inside", "Only inside", "Edit area")) {
            assertTrue(controls(workspace, label(action)).isEmpty());
        }
        state.recolor.tick(state.selection, p -> material.block(), b -> "Stone");
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, label("Limit area")).size());
        assertTrue(controls(workspace, label("Protect inside")).isEmpty());
    }

    @Test
    public void limitAreaAndReturnToRecolorWithoutLosingTheOriginalSelection() {
        startRecolor();
        Rect original = workspace.activeViewport();
        clickControl(workspace, label("Limit area"), 0);
        workspace.layout(1280, 720);
        assertEquals(Tool.BOX, state.tool);
        assertEquals(original.x, workspace.activeViewport().x);
        assertEquals(original.width, workspace.activeViewport().width);
        assertTrue(controls(workspace, label("Review area")).isEmpty());
        assertTrue(controls(workspace, label("Apply palette")).isEmpty());
        clickControl(workspace, label("Use area"), 0);
        assertTrue(state.recolor.limiting());
        var pin = new BlockPos(0, 60, 0);
        state.selection.commit(new Cuboid(pin, pin), false);
        workspace.layout(1280, 720);
        clickControl(workspace, label("Use area"), 0);
        workspace.layout(1280, 720);
        assertEquals(Tool.RECOLOR, state.tool);
        assertEquals(80, state.selection.count());
        assertEquals(
            1,
            state.recolor.active()
                .count());
        assertTrue(
            state.recolor.roles()
                .get(1).excluded);
        assertNull(backend.last);
    }

    @Test
    public void areaToolsKeepDraftAndCancelRestoresSelectionHistory() {
        startRecolor();
        state.operation = EditorState.Operation.SUBTRACT;
        state.unmasked.add(Tool.RECOLOR);
        state.recolor.set(mossy.block());
        var before = state.recolor.request(state.selection, null);
        clickControl(workspace, label("Limit area"), 0);
        workspace.layout(1280, 720);
        assertEquals(EditorState.Operation.REPLACE, state.operation);
        assertFalse(state.selection.canUndo());
        assertEquals(before, state.recolor.areaPreview(state.selection));
        clickControl(workspace, label("Wand"), 0);
        assertEquals(Tool.WAND, state.tool);
        assertFalse(state.usesMask());
        assertTrue(state.recolor.limiting());
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(1, 60, 1)), false);
        workspace.layout(1280, 720);
        clickControl(workspace, label("Protect inside"), 0);
        assertEquals(
            76,
            state.recolor.areaPreview(state.selection)
                .rows()
                .get(0)
                .positions()
                .size());
        clickControl(workspace, label("Clear area"), 0);
        assertEquals(0, state.selection.count());
        assertTrue(state.selection.canUndo());
        state.selection.undo();
        assertEquals(4, state.recolor.inside(state.selection));
        workspace.layout(1280, 720);
        clickControl(workspace, label("Cancel"), 0);
        assertEquals(Tool.RECOLOR, state.tool);
        assertEquals(EditorState.Operation.SUBTRACT, state.operation);
        assertSame(before, state.recolor.request(state.selection, null));
        assertEquals(80, state.selection.count());
        state.selection.undo();
        assertEquals(0, state.selection.count());
        assertNull(backend.last);
    }

    @Test
    public void compactAreaKeepsControlsVisibleAndRejectsMissesAndWholeGroup() {
        startRecolor();
        clickControl(workspace, label("Limit area"), 0);
        workspace.layout(800, 480);
        clickControl(workspace, label("Protect inside"), 0);
        state.selection.commit(new Cuboid(new BlockPos(-1, 60, -1), new BlockPos(-1, 60, -1)), false);
        workspace.layout(800, 480);
        clickControl(workspace, label("Use area"), 0);
        assertTrue(state.recolor.limiting());
        state.selection.commit(new Cuboid(new BlockPos(-5, 58, -5), new BlockPos(5, 68, 5)), false);
        workspace.layout(800, 480);
        clickControl(workspace, label("Use area"), 0);
        assertTrue(state.recolor.limiting());
        var pin = new BlockPos(0, 60, 0);
        state.selection.commit(new Cuboid(pin, pin), false);
        workspace.layout(800, 480);
        clickControl(workspace, label("Use area"), 0);
        assertEquals(Tool.RECOLOR, state.tool);
        assertEquals(
            79,
            state.recolor.active()
                .count());
        assertNull(backend.last);
    }

    @Test
    public void switchingAwayFromSelectionEndsTheTemporaryArea() {
        startRecolor();
        clickControl(workspace, label("Limit area"), 0);
        state.selectCorner(new BlockPos(1, 60, 1));
        workspace.selectTool(Tool.FILL);
        assertNull(state.first);
        assertFalse(state.recolor.limiting());
        assertEquals(80, state.selection.count());
        workspace.selectTool(Tool.RECOLOR);
        assertEquals(
            80,
            state.recolor.active()
                .count());
    }

    @Test
    public void groupListCanBeShortenedAndRestored() {
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(15, 60, 0)), false);
        workspace.selectTool(Tool.RECOLOR);
        state.recolor.tick(state.selection, p -> new BlockVariant("minecraft:wool", p.x), b -> "Tone " + b.metadata());
        workspace.layout(1280, 720);
        var handle = help("Drag to resize groups · Right-click for automatic height");
        Rect grip = controls(workspace, handle).get(0);
        workspace.input.down(grip.x + 48, grip.y + 3, 0);
        workspace.input.up(grip.x + 48, grip.y - 100, 0);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, handle).get(0).y < grip.y);
        Rect smaller = controls(workspace, handle).get(0);
        workspace.input.down(smaller.x + 48, smaller.y + 3, 1);
        workspace.input.up(smaller.x + 48, smaller.y + 3, 1);
        workspace.layout(1280, 720);
        assertEquals(grip.y, controls(workspace, handle).get(0).y);
    }

    @Test
    public void groupListFollowsKeyboardSearchAndWorldPicksWithoutEditingTheSelection() {
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(15, 60, 0)), false);
        workspace.selectTool(Tool.RECOLOR);
        var draft = state.recolor;
        draft.tick(state.selection, p -> new BlockVariant("minecraft:wool", p.x), b -> "Tone " + b.metadata());
        workspace.layout(1000, 562);
        assertEquals(1, controls(workspace, label("Tone 1")).size());
        workspace.layout(1280, 720);
        var first = draft.active();
        var last = draft.roles()
            .get(15);
        Rect row = controls(workspace, label(first.name)).get(0);
        assertTrue(controls(workspace, label(last.name)).isEmpty());
        workspace.scroll(row.x + 5, row.y + 5, -20);
        workspace.layout(1280, 720);
        assertTrue(controls(workspace, label(first.name)).isEmpty());
        assertSame(first, draft.active());
        draft.pick(
            new BlockPos(
                first.source()
                    .metadata(),
                60,
                0));
        workspace.layout(1280, 720);
        assertEquals(1, controls(workspace, label(first.name)).size());
        workspace.scroll(row.x + 5, row.y + 5, -20);
        workspace.layout(1280, 720);
        clickControl(workspace, label(last.name), 0);
        assertSame(last, draft.active());
        workspace.layout(1280, 720);
        clickControl(workspace, help("Search group names, source blocks and replacements · Enter selects a match"), 0);
        workspace.input.key(UiKey.UP, '\0', false, false);
        workspace.layout(1280, 720);
        assertSame(
            draft.roles()
                .get(14),
            draft.active());
        for (char c : "tone 1".toCharArray()) workspace.input.key(UiKey.OTHER, c, false, false);
        workspace.layout(1280, 720);
        workspace.input.key(UiKey.DOWN, '\0', false, false);
        workspace.layout(1280, 720);
        var match = draft.active();
        assertTrue(match.name.startsWith("Tone 1"));
        workspace.input.key(UiKey.ENTER, '\r', false, false);
        assertSame(match, draft.active());
        workspace.layout(1920, 1080);
        assertTrue(controls(workspace, label("Tone 0")).isEmpty());
        draft.pick(new BlockPos(0, 60, 0));
        workspace.layout(1920, 1080);
        assertEquals("Tone 0", draft.active().name);
        assertEquals(1, controls(workspace, label("Tone 0")).size());
        assertTrue(controls(workspace, label("Split")).isEmpty());
        clickControl(workspace, label("Group tools"), 0);
        workspace.layout(1920, 1080);
        assertEquals(1, controls(workspace, label("Split")).size());
        assertEquals(1, controls(workspace, label("Reset all")).size());
        assertEquals(1, controls(workspace, label("Rescan")).size());
        assertNull(backend.last);
    }

    @Test
    public void colorPickerPreviewsASelectionGradientWithoutApplyingIt() {
        material.sample = indexedSample(0x333333);
        bricks.sample = indexedSample(0x888888);
        mossy.sample = indexedSample(0xcccccc);
        state.material = material;
        openFillOutputGrid();
        clickControl(workspace, label("Color"), 0);
        workspace.layout(1280, 720);
        assertFalse(controls(workspace, w -> w instanceof NumberSlider slider && "Hue".equals(slider.help)).isEmpty());
        clickControl(workspace, label("Use gradient"), 0);
        assertFalse(workspace.input.popupOpen());
        assertTrue(state.gradientPins());
        assertTrue(state.fillMix.size() >= 2);
        assertTrue(builds.fillRequest() != null);
        assertNull(backend.last);
    }

    @Test
    public void generatedGradientAcceptsDropsAndReturnsToTheEditedGroup() {
        material.sample = indexedSample(0x333333);
        bricks.sample = indexedSample(0x222266);
        mossy.sample = indexedSample(0xccccff);
        state.selection.commit(new Cuboid(new BlockPos(0, 60, 0), new BlockPos(2, 64, 0)), false);
        workspace.selectTool(Tool.RECOLOR);
        var draft = state.recolor;
        draft.tick(state.selection, p -> p.x == 0 ? mossy.block() : material.block(), BlockVariant::registry);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Generate"), 0);
        workspace.layout(1920, 1080);
        assertTrue(controls(workspace, label("Map gradient")).isEmpty());
        clickControl(workspace, label("Group gradient"), 0);
        workspace.layout(1920, 1080);
        assertTrue(controls(workspace, label("Randomize")).isEmpty());
        Rect base = controls(workspace, help("Gradient start · Pick or drop a block here")).get(0);
        Rect top = controls(workspace, help("Gradient end · Pick or drop a block here")).get(0);
        assertTrue(top.y < base.y);
        drag(MaterialPalette.chip(bricks), 12, 12, base.x + 10, base.y + 10);
        drag(MaterialPalette.chip(mossy), 12, 12, top.x + 10, top.y + 10);
        clickControl(workspace, label("Map gradient"), 0);
        workspace.layout(1920, 1080);
        var group = draft.active();
        assertEquals(
            GroupPattern.Direction.Y,
            group.pattern()
                .direction());
        assertEquals(bricks.block(), group.material(0));
        assertEquals(mossy.block(), group.material(group.size() - 1));
        assertEquals(
            mossy.block(),
            draft.roles()
                .get(1)
                .output());
        assertNull(
            draft.roles()
                .get(1)
                .pattern());
        assertEquals(1, controls(workspace, label("Staggered")).size());
        assertNull(backend.last);
    }

    private static MaterialColors.Sample indexedSample(int rgb) {
        return new MaterialColors.Sample(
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
    }

    @Test
    public void dragToRecolorEditsTheDraftWithoutFillingTheWorld() {
        startRecolor();
        var group = state.recolor.active();
        Rect card = controls(workspace, label("Stone")).get(0);
        workspace.input.move(450, 300);
        assertTrue(workspace.beginWorldDrag(0));
        workspace.input.up(card.x + 8, card.y + 5, 0);
        assertEquals(2, group.size());
        assertEquals(mossy.block(), group.material(1));
        workspace.layout(1280, 720);
        clickControl(workspace, label("Blocks"), 0);
        workspace.layout(1280, 720);
        Rect row = controls(workspace, label(mossy.name)).get(0);
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        workspace.input.down(grid.x + 50, grid.y + 10, 0);
        workspace.input.move(row.x + 15, row.y + 12);
        assertTrue(workspace.input.dragging() != null);
        workspace.input.up(row.x + 15, row.y + 12, 0);
        assertEquals(2, group.size());
        assertEquals(bricks.block(), group.material(1));
        drag(MaterialPalette.chip(mossy), 14, 14, 550, 320);
        assertEquals(3, group.size());
        assertEquals(mossy.block(), group.material(2));
        state.target = null;
        drag(MaterialPalette.chip(bricks), 14, 14, 550, 320);
        assertEquals(3, group.size());
        group.locked = true;
        drag(MaterialPalette.chip(bricks), 14, 14, row.x + 15, row.y + 12);
        assertEquals(3, group.size());
        assertEquals(bricks.block(), group.material(1));
        assertNull(backend.last);
    }

    @Test
    public void groupActionsUseTheSamePickerAtBothWidths() {
        startRecolor();
        clickControl(workspace, label("+ Add block"), 0);
        workspace.layout(1280, 720);
        assertTrue(state.recolor.appending());
        assertFalse(workspace.input.popupOpen());
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        click(grid.x + 50, grid.y + 10);
        assertEquals(
            2,
            state.recolor.active()
                .size());
        workspace.layout(1280, 720);
        clickControl(workspace, label("Replace"), 1);
        assertFalse(state.recolor.appending());
        click(grid.x + 96, grid.y + 10);
        assertEquals(
            mossy.block(),
            state.recolor.active()
                .material(1));
        workspace.layout(880, 660);
        clickControl(workspace, label("+ Add block"), 0);
        workspace.layout(880, 660);
        assertTrue(workspace.input.clickable() instanceof RecolorBrowser);
        assertTrue(state.recolor.appending());
        Rect floating = controls(workspace, PaletteGrid.class::isInstance).get(0);
        click(floating.x + 50, floating.y + 10);
        assertEquals(
            3,
            state.recolor.active()
                .size());
        assertNull(backend.last);
    }

    @Test
    public void heightRowsEditTheVisibleLayerAndPreserveWeightsWhenReordered() {
        startRecolor();
        clickControl(workspace, label("Blocks"), 0);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Gradient"), 0);
        state.recolor.append(bricks.block());
        state.recolor.append(mossy.block());
        var group = state.recolor.active();
        workspace.layout(1920, 1080);
        Rect top = controls(workspace, label(mossy.name)).get(0);
        Rect bottom = controls(workspace, label(material.name)).get(0);
        assertTrue(top.y < bottom.y);
        Rect weight = controls(workspace, w -> w instanceof Slider slider && slider.help.equals("Relative weight"))
            .get(0);
        click(weight.right() - 6, weight.y + 10);
        assertEquals(
            2,
            group.pattern()
                .stops()
                .get(2)
                .weight());
        workspace.layout(1920, 1080);
        clickControl(workspace, help("Move selected layer down"), 0);
        assertEquals(mossy.block(), group.material(1));
        assertEquals(
            2,
            group.pattern()
                .stops()
                .get(1)
                .weight());
        workspace.layout(1920, 1080);
        workspace.input.down(top.x + 10, top.y + 10, 0);
        workspace.input.move(bottom.x + 10, bottom.y + 10);
        workspace.input.up(bottom.x + 10, bottom.y + 10, 0);
        assertEquals(bricks.block(), group.material(0));
        assertEquals(mossy.block(), group.material(2));
        workspace.layout(1920, 1080);
        workspace.input.down(top.x + 10, top.y + 10, 2);
        workspace.input.up(top.x + 10, top.y + 10, 2);
        assertEquals(2, group.size());
        assertEquals(material.block(), group.material(1));
        workspace.layout(1920, 1080);
        clickControl(workspace, help("Remove this layer · Middle-click its row"), 1);
        assertEquals(1, group.size());
        assertEquals(material.block(), group.material(0));
        workspace.layout(1920, 1080);
        workspace.input.down(top.x + 10, top.y + 10, 2);
        workspace.input.up(top.x + 10, top.y + 10, 2);
        assertEquals(1, group.size());
        assertNull(backend.last);
    }

    @Test
    public void palettePagesBrowseWithoutChangingAssignmentsOrDeletingAnOffscreenPreset() {
        startRecolor();
        var draft = state.recolor;
        for (int i = 0; i < 6; i++) {
            draft.set(i % 2 == 0 ? bricks.block() : mossy.block());
            draft.library.save(RecolorLibrary.capture("Preset " + i, draft));
        }
        draft.reset();
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Draft · 6 saved"), 0);
        workspace.layout(1920, 1080);
        clickControl(workspace, help("Next page of saved palettes"), 0);
        assertEquals(
            material.block(),
            draft.active()
                .output());
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Preset 5 · 1 group"), 0);
        assertEquals(
            mossy.block(),
            draft.active()
                .output());
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Delete"), 0);
        clickControl(workspace, help("Previous page of saved palettes"), 0);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Delete"), 0);
        assertEquals(
            6,
            draft.library.list()
                .size());
        clickControl(workspace, help("Next palette"), 0);
        assertEquals(
            bricks.block(),
            draft.active()
                .output());
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Restore draft"), 0);
        assertEquals(
            material.block(),
            draft.active()
                .output());
        assertNull(draft.currentPalette());
        assertNull(backend.last);
    }

    @Test
    public void verticalLayerPagesAndRibbonUseTheSameTopFirstOrder() {
        startRecolor();
        clickControl(workspace, label("Blocks"), 0);
        workspace.layout(1920, 1080);
        clickControl(workspace, label("Gradient"), 0);
        for (int i = 0; i < 8; i++) state.recolor.append(i == 7 ? mossy.block() : bricks.block());
        workspace.layout(1920, 1080);
        var group = state.recolor.active();
        assertEquals(8, group.focused());
        assertEquals(0, RecolorBlocks.order(group, 8));
        assertEquals(1, controls(workspace, label(mossy.name)).size());
        assertEquals(0, controls(workspace, label(material.name)).size());
        clickControl(workspace, help("Next materials"), 0);
        workspace.layout(1920, 1080);
        clickControl(workspace, label(material.name), 0);
        assertEquals(0, group.focused());
        workspace.layout(1920, 1080);
        state.recolor.focusMaterial(8);
        workspace.layout(1920, 1080);
        clickControl(workspace, help("Width · West to east"), 0);
        workspace.layout(1920, 1080);
        assertEquals(8, RecolorBlocks.order(group, 8));
        assertEquals(1, controls(workspace, label(mossy.name)).size());
    }

    @Test
    public void aWorldClickWithoutMovingStillSamplesTheBlock() {
        state.material = material;
        state.target = new EditorState.Target(new BlockPos(0, 0, 0), "Mossy stone bricks", "minecraft:stonebrick", 1);
        workspace.layout(1280, 720);
        workspace.input.move(640, 300);
        assertTrue(workspace.beginWorldDrag(0));
        workspace.input.up(640, 300, 0);

        assertEquals(1, state.material.metadata);
    }

    private void drag(com.worive.forma.client.ui.core.Drag chip, int fromX, int fromY, int toX, int toY) {
        workspace.input.move(fromX, fromY);
        workspace.input.beginDrag(chip, 0);
        workspace.input.move(toX, toY);
        workspace.input.up(toX, toY, 0);
    }

    @Test
    public void setWithAMissingBlockLoadsTheRestAndKeepsTheEntry() {
        MaterialSets sets = MaterialSets.inMemory();
        sets.save(
            "Rubble",
            List.of(
                new MaterialSets.Entry(material.block(), 3),
                new MaterialSets.Entry(new BlockVariant("gone:block", 2), 1)));
        ToolPreferences preferences = new ToolPreferences();
        preferences.materialSets = sets;
        Workspace pack = new Workspace(
            new Host(),
            state,
            builds,
            new WorldActions(),
            Arrays.asList(material, bricks, mossy),
            preferences,
            Collections.emptyList(),
            null,
            VERSION);
        state.material = bricks;
        pack.selectTool(Tool.FILL);
        pack.layout(1280, 720);
        clickControl(pack, help("Choose a block from the palette"), 0);
        pack.layout(1280, 720);
        clickControl(pack, label("Sets"), 0);
        pack.layout(1280, 720);
        Rect list = controls(pack, MaterialSetList.class::isInstance).get(0);
        pack.input.down(list.x + 10, list.y + 10, 0);
        pack.input.up(list.x + 10, list.y + 10, 0);
        clickControl(pack, label("Load"), 0);

        assertSame(material, state.material);
        assertFalse(pack.input.popupOpen());
        assertEquals(
            2,
            sets.find("Rubble")
                .entries()
                .size());
    }

    private void clickPickerBlock(int column, boolean shift) {
        workspace.layout(1280, 720);
        Rect grid = controls(workspace, PaletteGrid.class::isInstance).get(0);
        int x = grid.x + 10 + column * 46;
        workspace.input.down(x, grid.y + 10, 0);
        workspace.input.up(x, grid.y + 10, 0, shift);
    }

    private void click(int x, int y) {
        workspace.input.down(x, y, 0);
        workspace.input.up(x, y, 0);
    }

    private static Predicate<Widget> label(String label) {
        return widget -> widget instanceof Button button && label.equals(button.label.get());
    }

    private static Predicate<Widget> help(String help) {
        return widget -> help.equals(widget.tooltip(widget.bounds.x, widget.bounds.y));
    }

    private static List<Rect> controls(Workspace workspace, Predicate<Widget> matches) {
        List<Rect> found = new ArrayList<>();
        collectControls(workspace.input.clickable(), workspace.input.screen(), matches, found);
        return found;
    }

    private static void collectControls(Widget widget, Rect clip, Predicate<Widget> matches, List<Rect> found) {
        if (!widget.visible) return;
        Rect area = clip.intersect(widget.bounds);
        if (area.width == 0 || area.height == 0) return;
        if (matches.test(widget)) found.add(area);
        for (Widget child : widget.childrenView()) collectControls(child, area, matches, found);
    }

    private static void clickControl(Workspace workspace, Predicate<Widget> matches, int index) {
        Rect area = controls(workspace, matches).get(index);
        int x = area.x + area.width / 2;
        int y = area.y + area.height / 2;
        workspace.input.down(x, y, 0);
        workspace.input.up(x, y, 0);
    }

    private String tooltipAt(int x, int y) {
        workspace.input.move(x, y);
        return workspace.input.tooltip();
    }

    private final class Host implements Workspace.Host {

        @Override
        public String toolHint(Tool tool) {
            return tool == Tool.BOX ? "Choose two corners" : "";
        }

        @Override
        public void frameSelection() {}

        @Override
        public void frameBox(Cuboid box) {
            framed = box;
        }

        @Override
        public String navigate(Navigation.Move move) {
            return "";
        }

        @Override
        public void exit() {}

        @Override
        public boolean cameraCaptured() {
            return false;
        }

        @Override
        public void editCompleted() {
            completedEdits++;
        }

        @Override
        public void pasteClipboard() {
            pasteStarts++;
        }

        @Override
        public Navigation.Space ground() {
            return (x, y, z) -> !placement.isEmpty() && y < 60;
        }

        @Override
        public boolean pastePinned() {
            return !placement.isEmpty() && state.pasteAnchor != null;
        }

        @Override
        public void discardPaste() {
            if (placement.isEmpty()) return;
            placement = "";
            state.pasteHistory.clear();
            state.pasteAnchor = null;
            state.pasteTransform = BlockTransform.NONE;
        }

        @Override
        public boolean resumePaste() {
            placement = "Aiming";
            return true;
        }

        @Override
        public String placementStatus() {
            return placement;
        }

        @Override
        public List<Workspace.Shortcut> contextualShortcuts() {
            return Collections.emptyList();
        }

        @Override
        public String facing() {
            return "North";
        }

        @Override
        public BlockVariant blockAt(BlockPos pos) {
            return material.block();
        }

        @Override
        public BlockClipboard importHeightmap(String name, int layers, BlockVariant block) {
            assertEquals("terrain", name);
            return new BlockClipboard(
                new BlockPos(0, layers - 1, 0),
                List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), block)));
        }

        @Override
        public java.util.concurrent.Future<List<Workspace.Schematic>> schematics(boolean namesOnly) {
            return java.util.concurrent.CompletableFuture.completedFuture(
                schematic == null ? List.of()
                    : List.of(
                        new Workspace.Schematic(
                            "Import",
                            1,
                            1,
                            1,
                            1,
                            0,
                            "",
                            Workspace.Notes.NONE,
                            List.of(),
                            1,
                            null)));
        }

        @Override
        public void deleteSchematic(Workspace.Schematic entry) {
            assertEquals("Import", entry.name());
            deletions++;
        }

        @Override
        public SchematicImport readSchematic(String name) {
            return schematic;
        }
    }

    private static final class Backend implements BuildBackend {

        BuildRequest last;
        BuildResult result;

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
            last = request;
            if (result == null) return false;
            complete.accept(result);
            return true;
        }
    }

    private static final class WorldActions implements WorldControls {

        private WorldProperties properties;
        private int time;

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public WorldProperties properties() {
            return properties;
        }

        @Override
        public String propertiesError() {
            return "";
        }

        @Override
        public boolean ready() {
            return properties != null;
        }

        @Override
        public void refreshProperties() {}

        @Override
        public int displayedTime() {
            return time;
        }

        @Override
        public void setTime(int ticks) {
            time = ticks;
        }

        @Override
        public void toggleDaylight() {}

        @Override
        public void setWeather(Weather weather) {}

        @Override
        public void toggleWeather() {}

        @Override
        public void toggleEnvironment() {}

        @Override
        public void toggleGravity() {}

        @Override
        public void toggleFlow() {}

        @Override
        public void toggleFire() {}

        @Override
        public void setRandomTickSpeed(int attempts) {}
    }
}
