package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

import org.junit.Test;

import com.worive.forma.client.EditorWorldControls;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Fit;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Resource;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Side;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.WorldControlBackend;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;

public class WorkspaceLayoutTest {

    private final Session session = new Session();
    private final ToolPreferences prefs = new ToolPreferences();
    private final EditorState state = new EditorState();
    private final BuildActions builds = new BuildActions(state, session, () -> 256);
    private final Material stone = new Material("Stone", "minecraft:stone", 0, null);
    private final Workspace workspace = new Workspace(
        session,
        state,
        builds,
        new EditorWorldControls(session),
        List.of(stone),
        prefs,
        List.of(),
        null,
        "test");

    @Test
    public void pinningAndFloatingMoveOneLiveBrowserAndLeaveTheOutputUnderTheTools() {
        workspace.selectTool(Tool.FILL);
        layout();
        click("View");
        click("Tool sidebar · Grid");
        workspace.input.closePopup();
        layout();
        Rect initial = workspace.viewport();
        MaterialShelf embedded = onlyShelf();
        assertTrue(embedded.bounds.right() < initial.x);
        click("View");
        click("Pin Materials");
        workspace.input.closePopup();
        layout();
        assertSame(embedded, onlyShelf());
        assertTrue(embedded.bounds.x > initial.x);
        assertTrue(button("Sets").bounds.right() < initial.x);
        drag(initial.x + 40, initial.y + 12, initial.x + 420, 160);
        assertSame(embedded, onlyShelf());
        assertEquals(initial.x, workspace.viewport().x);
        assertFalse(workspace.pointsAtWorld(embedded.bounds.x + 10, embedded.bounds.y + 10));
        workspace.saveInterface();
        WorkspaceLayout saved = WorkspaceLayout.decode(prefs.layout(0), 7);
        assertEquals(Side.FLOAT, saved.sides.get(Resource.MATERIALS));
        assertTrue(saved.visible.contains(Resource.MATERIALS));
        click("View");
        click("Pin Materials");
        workspace.input.closePopup();
        layout();
        assertSame(embedded, onlyShelf());
        assertTrue(embedded.bounds.right() < initial.x);
        assertTrue(workspace.pointsAtWorld(initial.x + 420, 160));
        workspace.selectTool(Tool.BOX);
        layout();
        assertSame(embedded, onlyShelf());
        assertNull(find(workspace.input.clickable(), "Sets"));
    }

    private MaterialShelf onlyShelf() {
        List<MaterialShelf> found = new ArrayList<>();
        collectShelves(workspace.input.clickable(), found);
        assertEquals(1, found.size());
        return found.get(0);
    }

    private void collectShelves(Widget parent, List<MaterialShelf> found) {
        if (!parent.visible) return;
        if (parent instanceof MaterialShelf shelf) found.add(shelf);
        for (Widget child : parent.childrenView()) collectShelves(child, found);
    }

    @Test
    public void resizeAndReorderKeepWorldAndInspectorReachable() {
        layout();
        Rect initial = workspace.viewport();
        click("View");
        click("Pin Materials");
        click("Pin Clipboard");
        workspace.input.closePopup();
        layout();
        Rect world = workspace.viewport();
        assertTrue(world.x > initial.x);
        assertTrue(world.right() < initial.right());
        assertFalse(workspace.pointsAtWorld(world.x - 1, 200));
        assertTrue(workspace.pointsAtWorld(world.x + world.width / 2, 300));
        drag(world.x - 3, 300, world.x - 43, 300);
        assertEquals(world.x - 40, workspace.viewport().x);
        drag(world.right() + 42, world.y + 12, initial.x + 24, 160);
        assertEquals(
            initial.right(),
            workspace.viewport()
                .right());
        Button paste = button("Paste");
        assertTrue(paste.bounds.y < 300);
        assertFalse(paste.enabled.getAsBoolean());
        BlockPos zero = new BlockPos(0, 0, 0);
        builds.loadClipboard(new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, stone.block()))));
        assertTrue(paste.enabled.getAsBoolean());
        click("Paste");
        assertEquals(1, session.pastes);
        int splitY = initial.y + initial.height / 2;
        drag(initial.x + 100, splitY - 3, initial.x + 100, splitY + 47);
        workspace.saveInterface();
        WorkspaceLayout saved = WorkspaceLayout.decode(prefs.layout(0), 7);
        assertTrue(saved.weights.get(Resource.CLIPBOARD) > saved.weights.get(Resource.MATERIALS));
        assertEquals(Side.LEFT, saved.sides.get(Resource.CLIPBOARD));
    }

    @Test
    public void clipboardResumesOnlyThePausedSourceThroughThePasteAction() {
        layout();
        click("View");
        click("Pin Clipboard");
        workspace.input.closePopup();
        layout();
        BlockPos zero = new BlockPos(0, 0, 0);
        BlockClipboard source = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, stone.block())));
        builds.loadClipboard(source);
        Button paste = button("Paste");
        state.pausePaste(source);
        assertEquals("Resume", paste.label.get());
        click("Resume");
        assertEquals(1, session.pastes);
        builds.loadClipboard(new BlockClipboard(zero, source.cells));
        assertEquals("Paste", paste.label.get());
    }

    @Test
    public void floatingWindowBlocksWorldInputAndFocusModeRestoresIt() {
        layout();
        Rect initial = workspace.viewport();
        click("View");
        click("Pin History");
        workspace.input.closePopup();
        layout();
        drag(
            workspace.viewport()
                .right() + 40,
            initial.y + 12,
            initial.x + 460,
            162);
        assertEquals(
            initial.right(),
            workspace.viewport()
                .right());
        assertFalse(workspace.pointsAtWorld(initial.x + 460, 162));
        assertTrue(workspace.pointsAtWorld(initial.x + 180, 300));
        workspace.toggleFocusMode();
        layout();
        assertTrue(workspace.pointsAtWorld(initial.x + 460, 162));
        workspace.toggleFocusMode();
        layout();
        assertFalse(workspace.pointsAtWorld(initial.x + 460, 162));
        click(initial.x + 420 + 280, 162);
        assertTrue(workspace.pointsAtWorld(initial.x + 460, 162));
        click("View");
        click("Pin History");
        workspace.input.closePopup();
        layout();
        assertFalse(workspace.pointsAtWorld(initial.x + 460, 162));
    }

    @Test
    public void slotsRestoreSidebarAndInspectorIndependentlyOfCurrentLayout() {
        layout();
        int right = workspace.viewport()
            .right();
        drag(right + 2, 280, right - 60, 280);
        click("View");
        click("Tool sidebar · List");
        click("Collapse tool sidebar");
        click("View");
        click("Pin Mask");
        click("Workspace layouts…");
        click("Save");
        WorkspaceLayout saved = WorkspaceLayout.decode(prefs.layout(1), 7);
        assertNotNull(saved);
        assertEquals("LIST", saved.mode);
        assertTrue(saved.collapsed);
        assertTrue(saved.visible.contains(Resource.MASK));
        assertEquals(418, saved.inspector);
        workspace.input.closePopup();
        click("View");
        click("Reset workspace layout");
        workspace.saveInterface();
        assertEquals(new WorkspaceLayout(7).encode(), prefs.layout(0));
        click("View");
        click("Workspace layouts…");
        click("Load");
        workspace.saveInterface();
        assertEquals(prefs.layout(1), prefs.layout(0));
    }

    @Test
    public void compactViewKeepsEveryChoiceReachableAndSearchGatesShortcuts() {
        workspace.layout(680, 410);
        Rect view = button("View").bounds;
        workspace.input.down(view.x + 5, view.y + 5, 0);
        workspace.input.up(view.x + 5, view.y + 5, 0);
        workspace.layout(680, 410);
        for (Widget item : workspace.input.clickable()
            .childrenView()) {
            assertTrue(item.bounds.x >= 0 && item.bounds.right() <= 680);
            assertTrue(item.bounds.y >= 34 && item.bounds.bottom() <= 410);
        }
        assertFalse(workspace.pointsAtWorld(300, 240));
        click("Pin Materials");
        workspace.input.closePopup();
        layout();
        int x = workspace.viewport().x - 250;
        click(x, workspace.viewport().y + 64);
        assertTrue(workspace.editingText());
        workspace.toggleFocusMode();
        layout();
        assertFalse(workspace.editingText());
        workspace.leaveFocusMode();
        workspace.layout(680, 410);
        assertTrue(workspace.viewport().width >= 110);
        assertFalse(workspace.pointsAtWorld(workspace.viewport().x - 10, 200));
    }

    @Test
    public void olderLayoutsKeepTheirSettingsAndStartWithAutomaticPickerPlacement() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.inspector = 410;
        String encoded = saved.encode();
        String legacy = "v1" + encoded.substring(2, encoded.length() - ",0,0,0,0,0,0,0,0".length());
        WorkspaceLayout restored = WorkspaceLayout.decode(legacy, 7);
        assertEquals(410, restored.inspector);
        assertNull(restored.picker);
        assertNull(restored.previewPicker);
        assertNull(WorkspaceLayout.decode(encoded + ",0", 7));
        assertNull(WorkspaceLayout.decode(encoded.substring(0, encoded.length() - 1) + "-1", 7));
    }

    @Test
    public void restoringCurrentLayoutKeepsIndependentSlotsAndManualCollapse() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.mode = "GRID";
        saved.collapsed = true;
        saved.inspector = 392;
        saved.picker = new Rect(80, 120, 640, 500);
        saved.previewPicker = new Rect(900, 20, 380, 420);
        saved.visible.add(Resource.MASK);
        String[][] disk = { null };
        prefs.layouts(new String[0], values -> disk[0] = values);
        prefs.saveLayout(3, new WorkspaceLayout(7).encode());
        prefs.saveLayout(0, saved.encode());
        ToolPreferences reloaded = new ToolPreferences();
        reloaded.layouts(disk[0], values -> {});
        Workspace restored = new Workspace(
            session,
            state,
            builds,
            new EditorWorldControls(session),
            List.of(stone),
            reloaded,
            List.of(),
            null,
            "test");
        restored.layout(1500, 820);
        assertEquals(
            1500 - 392,
            restored.viewport()
                .right());
        assertEquals(ToolPalette.ICON_WIDTH + saved.left, restored.viewport().x);
        restored.saveInterface();
        assertEquals(saved.encode(), reloaded.layout(0));
        assertEquals(new WorkspaceLayout(7).encode(), reloaded.layout(3));
        assertNull(WorkspaceLayout.decode(reloaded.layout(2), 7));
    }

    @Test
    public void smallWindowsShareColumnsWithoutMutatingSavedGeometry() {
        WorkspaceLayout saved = new WorkspaceLayout(7);
        saved.visible.addAll(EnumSet.allOf(Resource.class));
        saved.move(Resource.MATERIALS, Side.FLOAT, null);
        saved.floating = new Rect(900, 600, 500, 300);
        saved.heights[2] = 160;
        saved.sections = 4;
        String encoded = saved.encode();
        for (int width : new int[] { 200, 350, 560, 680, 960, 1550 }) {
            Rect area = new Rect(92, 34, width, 412);
            Fit fit = saved.fit(area, 110);
            assertTrue(fit.world().width >= 110);
            assertEquals(
                width < 350 ? 0 : 4,
                fit.frames()
                    .size());
            for (Rect a : fit.frames()
                .values()) {
                assertTrue(a.x >= area.x && a.right() <= area.right());
                assertTrue(a.y >= area.y && a.bottom() <= area.bottom());
                for (Rect b : fit.frames()
                    .values()) {
                    if (a == b) continue;
                    Rect overlap = a.intersect(b);
                    assertTrue(overlap.width == 0 || overlap.height == 0);
                }
            }
        }
        assertEquals(encoded, saved.encode());
        assertEquals(
            encoded,
            WorkspaceLayout.decode(encoded, 7)
                .encode());
        assertNull(WorkspaceLayout.decode(encoded.replace("AUTO", "bad"), 7));
        assertNull(WorkspaceLayout.decode(encoded.replace("HISTORY", "MASK"), 7));
        assertNull(WorkspaceLayout.decode(encoded.replace("356", "-1"), 7));
    }

    private void layout() {
        workspace.layout(1500, 820);
    }

    private void click(String label) {
        Rect b = button(label).bounds;
        click(b.x + b.width / 2, b.y + b.height / 2);
    }

    private Button button(String text) {
        Button result = find(workspace.input.clickable(), text);
        assertNotNull(text, result);
        return result;
    }

    private Button find(Widget parent, String text) {
        if (!parent.visible) return null;
        if (parent instanceof Button button && text.equals(button.label.get())) return button;
        for (Widget child : parent.childrenView()) {
            Button match = find(child, text);
            if (match != null) return match;
        }
        return null;
    }

    private void click(int x, int y) {
        workspace.input.down(x, y, 0);
        workspace.input.up(x, y, 0);
        layout();
    }

    private void drag(int x, int y, int endX, int endY) {
        workspace.input.down(x, y, 0);
        workspace.input.move(endX, endY);
        assertTrue(workspace.input.hasCapture());
        assertFalse(workspace.pointsAtWorld(endX, endY));
        layout();
        workspace.input.up(endX, endY, 0);
        layout();
    }

    private static final class Session implements Workspace.Host, BuildBackend, WorldControlBackend {

        int pastes;

        @Override
        public void frameSelection() {}

        @Override
        public void frameBox(Cuboid box) {}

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
        public void pasteClipboard() {
            pastes++;
        }

        @Override
        public boolean pastePinned() {
            return false;
        }

        @Override
        public void discardPaste() {}

        @Override
        public String placementStatus() {
            return "";
        }

        @Override
        public List<Workspace.Shortcut> contextualShortcuts() {
            return List.of();
        }

        @Override
        public String facing() {
            return "";
        }

        @Override
        public BlockVariant blockAt(BlockPos pos) {
            return null;
        }

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public String controlsUnavailable() {
            return "";
        }

        @Override
        public boolean busy() {
            return false;
        }

        @Override
        public boolean idle() {
            return true;
        }

        @Override
        public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
            return false;
        }

        @Override
        public boolean submit(Change change, boolean refresh, Consumer<WorldProperties> complete, Runnable failed) {
            return false;
        }
    }
}
