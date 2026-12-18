package com.worive.forma.client;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import com.worive.forma.Tags;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.render.MinecraftPaint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.workspace.ViewportTabs;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.client.viewport.EditorCamera;
import com.worive.forma.client.viewport.EditorCamera.Gesture;
import com.worive.forma.client.viewport.PaneTerrain;
import com.worive.forma.client.viewport.SchematicThumbnail;
import com.worive.forma.client.viewport.ViewportTools;
import com.worive.forma.client.viewport.ViewportTransform;
import com.worive.forma.client.viewport.WorldViewport;
import com.worive.forma.common.api.EditCodec;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;

final class EditorScreen extends GuiScreen {

    static final TextEdit.Clipboard CLIPBOARD = new TextEdit.Clipboard() {

        @Override
        public String read() {
            return GuiScreen.getClipboardString();
        }

        @Override
        public void write(String value) {
            GuiScreen.setClipboardString(value);
        }
    };

    private final Minecraft game;
    private final KeyBinding toggle;
    private final EditorState state;
    private final BuildActions builds;
    private final Workspace workspace;
    final ViewportMenu menu = new ViewportMenu();
    private final WorldViewport scene;
    private SchematicFiles schematicFiles;
    private final SchematicThumbnail.Viewer schematicViewer = new SchematicThumbnail.Viewer();
    private final MinecraftPaint paint;
    private final ViewportTools tools;
    private final ViewportTransform transform;
    private final EditorCamera camera;
    private final PaneTerrain terrain;
    private final Set<Integer> held = new HashSet<>();
    private final Set<Integer> previewKeysDown = new HashSet<>();
    private int refocusTicks;
    private boolean initialized;
    private boolean hadFocus;
    private boolean priorRepeat;
    private char pendingKeypadDigit;
    private PreviewHold originalHold, differenceHold;
    private int wandButton;

    private ScreenMetrics metrics;
    private boolean worldPass;

    private record PreviewHold(int key, Tool tool, long revision, Widget focus) {}

    static final class Views {

        final ViewportTabs.Session tabs = new ViewportTabs.Session();
        final Map<Integer, EditorState.CameraView> cameras = new HashMap<>();
    }

    private final Views views;
    private final List<Material> colorMaterials;

    EditorScreen(Minecraft game, KeyBinding toggle, EditorState state, List<Material> materials, BuildActions builds,
        EditorWorldControls worldActions, ToolPreferences toolPreferences, Views views) {
        this.views = views;
        this.colorMaterials = materials;
        this.game = game;
        this.toggle = toggle;
        this.state = state;
        this.builds = builds;
        paint = new MinecraftPaint(game);
        scene = new WorldViewport(game, state);
        camera = new EditorCamera(game, scene);
        terrain = new PaneTerrain(game);
        tools = new ViewportTools(game, state, scene, builds);
        transform = tools.transform;
        List<Workspace.Shortcut> shortcuts = EditorShortcut.catalog(toggle.getKeyCode());
        workspace = new Workspace(
            new Host(),
            state,
            builds,
            worldActions,
            materials,
            toolPreferences,
            shortcuts,
            CLIPBOARD,
            Tags.VERSION);
        workspace.views.restore(views.tabs);
        workspace.keybindings(new EditorKeybindings(shortcuts, toggle::getKeyCode));
    }

    private final class Host implements Workspace.Host {

        @Override
        public void editCompleted() {
            terrain.edited();
        }

        @Override
        public void frameSelection() {
            EditorScreen.this.frameSelection();
        }

        @Override
        public void frameBox(Cuboid box) {
            if (scene.focalPixels() > 0) focus(List.of(box), null);
        }

        @Override
        public String navigate(Navigation.Move move) {
            return camera.navigate(move, state.target == null ? null : state.target.position);
        }

        @Override
        public Runnable gameMenu() {
            return EditorScreen.this::openGameMenu;
        }

        @Override
        public void exit() {
            EditorScreen.this.exit();
        }

        @Override
        public boolean cameraCaptured() {
            return camera.dragging();
        }

        @Override
        public void pasteClipboard() {
            applyClipboard();
        }

        @Override
        public boolean ordinaryBlock(BlockVariant variant) {
            Block block = (Block) Block.blockRegistry.getObject(variant.registry());
            return block != null && variant.registry()
                .equals(Block.blockRegistry.getNameForObject(block)) && !block.hasTileEntity(variant.metadata());
        }

        @Override
        public boolean resumePaste() {
            return tools.beginPlacement();
        }

        @Override
        public boolean pastePinned() {
            return tools.pastePinned();
        }

        @Override
        public void discardPaste() {
            tools.cancelPlacement();
        }

        @Override
        public String placementStatus() {
            return tools.placementStatus();
        }

        @Override
        public List<Workspace.Shortcut> contextualShortcuts() {
            return EditorShortcut.footer(state, builds, tools.placing(), tools.painting(), toggle.getKeyCode());
        }

        @Override
        public String originalKey() {
            return EditorShortcut.ORIGINAL.binding(toggle.getKeyCode());
        }

        @Override
        public String toolHint(Tool tool) {
            if (tool == Tool.DEFORM && state.formulaBrush)
                return "Hold " + EditorShortcut.TARGET.binding(toggle.getKeyCode()) + " and drag over blocks";
            if (tool == Tool.CLEANUP && !state.cleanupRadiusMode) return "Select a region and choose entity types";
            if (tool == Tool.BIOME && !state.regenerate && state.biomeTarget == EditorState.BiomeTarget.COLUMN)
                return EditorShortcut.TARGET.binding(toggle.getKeyCode()) + " pins a column";
            if (tool == Tool.SHAPE && state.pathMode)
                return EditorShortcut.TARGET.binding(toggle.getKeyCode()) + " adds a path pin";
            if (tool == Tool.VEGETATION && state.selection.count() > 0)
                return "Review the preview, then " + EditorShortcut.CONFIRM.keys(toggle.getKeyCode()) + " to apply";
            return EditorShortcut.toolHint(tool, toggle.getKeyCode());
        }

        @Override
        public String facing() {
            return camera.facing();
        }

        @Override
        public float cameraYaw() {
            return camera.yaw();
        }

        @Override
        public float cameraPitch() {
            return camera.pitch();
        }

        @Override
        public void lookAlong(float yaw, float pitch) {
            camera.lookAlong(yaw, pitch);
        }

        @Override
        public EditorState.CameraView saveView() {
            return camera.saveView(dimension());
        }

        @Override
        public int dimension() {
            return game.theWorld.provider.dimensionId;
        }

        @Override
        public void restoreView(EditorState.CameraView view) {
            camera.restoreView(view);
        }

        @Override
        public BlockVariant blockAt(BlockPos pos) {
            return selectedBlock(pos);
        }

        @Override
        public java.util.Set<BlockVariant> partsAt(BlockPos pos) {
            return scene.partsAt(pos);
        }

        @Override
        public boolean maskAllows(BlockMask mask, BlockPos pos) {
            return scene.maskAllows(mask, pos);
        }

        @Override
        public Navigation.Space ground() {
            World world = game.theWorld;
            return (x, y, z) -> world != null && world.blockExists(x, y, z)
                && world.getBlock(x, y, z)
                    .getMaterial()
                    .blocksMovement();
        }

        @Override
        public Future<List<Workspace.Schematic>> schematics(boolean namesOnly) {
            return schematicFiles().index(namesOnly);
        }

        private File heightmaps() {
            return new File(game.mcDataDir, "heightmaps");
        }

        @Override
        public void openHeightmapsFolder() throws IOException {
            SchematicFiles.openFolder(heightmaps());
        }

        @Override
        public void exportHeightmap(String name, Cuboid box) throws IOException {
            World world = game.theWorld;
            if (world == null || box == null) throw new IOException("Select a box first");
            new HeightmapFiles(heightmaps().toPath()).save(name, box, (x, z) -> {
                Chunk chunk = world.getChunkFromBlockCoords(x, z);
                if (chunk.isEmpty()) throw new IOException("Move closer to load the whole box");
                int dx = x & 15, dz = z & 15;
                for (int y = box.max.y; y >= box.min.y; y--) {
                    Block block = chunk.getBlock(dx, y, dz);
                    if (block.isOpaqueCube() && !block.hasTileEntity(chunk.getBlockMetadata(dx, y, dz))) return y;
                }
                return -1;
            });
        }

        @Override
        public BlockClipboard importHeightmap(String name, int layers, BlockVariant material) throws IOException {
            Block block = (Block) Block.blockRegistry.getObject(material.registry());
            if (block == null || !block.getMaterial()
                .blocksMovement() || block.hasTileEntity(material.metadata()))
                throw new IOException("Choose a solid material without a block entity");
            BlockClipboard hill = new HeightmapFiles(heightmaps().toPath()).load(name, layers, material);
            if (!game.isSingleplayer()
                && (hill.cells.size() > EditCodec.MAX_ITEMS || hill.omitted.size() > EditCodec.MAX_ITEMS))
                throw new IOException(
                    "Heightmap exceeds the multiplayer block limit. Reduce the height or image size.");
            return hill;
        }

        @Override
        public void openSchematicsFolder() throws IOException {
            schematicFiles().openFolder();
        }

        @Override
        public String saveSchematic(String name, Workspace.Notes notes, boolean overwrite) throws IOException {
            if (builds.clipboard() == null) throw new IOException("The clipboard is empty");
            try {
                schematicFiles()
                    .save(name, builds.clipboard(), notes, SchematicThumbnail.render(builds.clipboard()), overwrite);
                return "";
            } catch (SchematicFiles.SidecarFailure warning) {
                return warning.getMessage();
            }
        }

        @Override
        public int machineId(BlockClipboard.Cell cell) {
            return SchematicFiles.clipboardMachineId(cell);
        }

        @Override
        public SchematicImport readSchematic(String name) throws IOException {
            return schematicFiles().load(name);
        }

        @Override
        public void favoriteSchematic(String name, boolean favorite) throws IOException {
            schematicFiles().favorite(name, favorite);
        }

        @Override
        public List<Long> schematicVersions(String name) throws IOException {
            return schematicFiles().versions(name);
        }

        @Override
        public SchematicImport readSchematicVersion(String name, long version) throws IOException {
            return schematicFiles().loadVersion(name, version);
        }

        @Override
        public void restoreSchematic(String name, long version) throws IOException {
            schematicFiles().restore(name, version);
        }

        @Override
        public boolean previewSchematic(BlockClipboard clipboard, Rect area, float yaw, float pitch, float zoom) {
            return schematicViewer.render(clipboard, metrics.framebuffer(area), yaw, pitch, zoom);
        }

        @Override
        public void closeSchematicPreview() {
            schematicViewer.close();
        }

        @Override
        public Future<List<Workspace.Schematic>> trashedSchematics() throws IOException {
            return schematicFiles().trash()
                .index(false);
        }

        @Override
        public void deleteSchematic(Workspace.Schematic schematic) throws IOException {
            schematicFiles().delete(schematic.name(), schematic.modified());
        }

        @Override
        public void recoverSchematic(Workspace.Schematic schematic) throws IOException {
            schematicFiles().recover(schematic.name(), schematic.modified());
        }
    }

    private SchematicFiles schematicFiles() {
        if (schematicFiles == null) schematicFiles = SchematicFiles.game(game.mcDataDir);
        return schematicFiles;
    }

    private BlockVariant selectedBlock(BlockPos pos) {
        World world = game.theWorld;
        if (world == null || pos.y < 0 || pos.y >= world.getHeight()) return null;
        // The client provider returns a blank chunk for coordinates it has not received.
        Chunk chunk = world.getChunkFromBlockCoords(pos.x, pos.z);
        if (chunk.isEmpty()) return null;
        int x = pos.x & 15;
        int z = pos.z & 15;
        Block block = chunk.getBlock(x, pos.y, z);
        String registry = Block.blockRegistry.getNameForObject(block);
        return new BlockVariant(registry, chunk.getBlockMetadata(x, pos.y, z));
    }

    @Override
    public void initGui() {
        state.wand = null;
        transform.clearDrag();
        tools.cancelPaint();
        if (!initialized) {
            initialized = true;
            views.cameras.forEach((id, view) -> {
                camera.select(id);
                camera.restoreView(view);
            });
            camera.select(workspace.views.active());
            hadFocus = Display.isActive();
            priorRepeat = Keyboard.areRepeatEventsEnabled();
            Keyboard.enableRepeatEvents(true);
        }
        layout();
    }

    private void layout() {
        metrics = new ScreenMetrics(
            game.displayWidth,
            game.displayHeight,
            workspace.scale(game.displayWidth, game.displayHeight));
        workspace.layout(metrics.width, metrics.height);
        if (menu.active()) menu.resize(game, metrics.framebuffer(workspace.activeViewport()));
    }

    void prepareFrame(float partialTicks) {
        if (!usable()) return;
        if (holdingPreview() && state.tool == Tool.FILL && !builds.canCompareFill()) endPreviewHolds();
        camera.select(workspace.views.active());
        camera.prepareFrame(partialTicks);
        state.viewer = camera.block();
        if (menu.active() || !camera.looking() && !canFly()) {
            if (workspace.input.hasFocus()) held.clear();
            return;
        }

        double forwards = axis(EditorShortcut.FLY_FORWARD, EditorShortcut.FLY_BACK);
        double sideways = axis(EditorShortcut.FLY_RIGHT, EditorShortcut.FLY_LEFT);
        double up = axis(EditorShortcut.FLY_UP, EditorShortcut.FLY_DOWN);
        // Shift changes the resize handles before mouse-down. Keep their screen positions stable.
        if (up < 0 && !camera.looking() && isShiftKeyDown() && transform.canExtrude()) up = 0;
        camera.fly(forwards, sideways, up, state.cameraSpeed());
    }

    private boolean canFly() {
        return !camera.dragging() && !transform.dragging()
            && state.wand == null
            && !tools.painting()
            && !workspace.input.popupOpen()
            && !workspace.input.hasCapture()
            && (!workspace.input.hasFocus() || workspace.cameraSpeedFocused());
    }

    /** 0, 1, or 2 while an axis-lock key is held, otherwise -1. */
    private static int heldAxis() {
        if (EditorShortcut.AXIS_X.down()) return 0;
        if (EditorShortcut.AXIS_Y.down()) return 1;
        return EditorShortcut.AXIS_Z.down() ? 2 : -1;
    }

    private int axis(EditorShortcut positive, EditorShortcut negative) {
        return (positive.held(held) ? 1 : 0) - (negative.held(held) ? 1 : 0);
    }

    private int worldMatrixDepth;
    private boolean secondary;
    private boolean clipped;
    private int rendering;

    void beginWorld(float partialTicks) {
        if (secondary) return;
        worldMatrixDepth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        layout();
        int focused = workspace.views.active();
        rendering = focused;
        camera.select(focused);
        camera.retain(workspace.views::open);
        terrain.retain(focused, id -> workspace.views.pane(id).width > 0);
        if (workspace.views.count() == 1) return;

        // Vanilla clears before setupCameraTransform. Clip each entire pass, including that clear.
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        clipped = true;
        secondary = true;
        try {
            for (int i = 0; i < workspace.views.count(); i++) {
                int id = workspace.views.tab(i);
                if (id == focused) continue;
                rendering = id;
                camera.select(id, i);
                clipPane();
                terrain.begin(id);
                try {
                    game.entityRenderer.renderWorld(partialTicks, 0L);
                } finally {
                    terrain.end();
                }
                camera.select(focused);
            }
        } catch (RuntimeException | Error failure) {
            GL11.glPopAttrib();
            clipped = false;
            throw failure;
        } finally {
            secondary = false;
            rendering = focused;
            camera.select(focused);
            if (clipped) {
                clipPane();
                terrain.begin(focused);
            }
        }
    }

    private void clipPane() {
        Rect rect = metrics.framebuffer(workspace.views.pane(rendering));
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(rect.x, rect.y, rect.width, rect.height);
    }

    boolean orthographicPass() {
        return worldPass && state.guides.orthographic;
    }

    void finishVisibility() {
        terrain.finishVisibility(!secondary);
    }

    void project(float partialTicks) {
        worldPass = true;
        boolean split = workspace.views.count() > 1;
        scene.project(metrics, workspace.views.pane(rendering), partialTicks, split || camera.centered(), split);
        terrain.project(scene, split);
    }

    List<ChunkCoordIntPair> visibleChunks() {
        List<ChunkCoordIntPair> centers = new ArrayList<>();
        for (int i = 0; i < workspace.views.count(); i++) {
            BlockPos pos = camera.block(workspace.views.tab(i));
            if (pos == null) continue;
            ChunkCoordIntPair center = new ChunkCoordIntPair(pos.x >> 4, pos.z >> 4);
            if (!centers.contains(center)) centers.add(center);
        }
        return centers;
    }

    Workspace workspace() {
        return workspace;
    }

    EditorState state() {
        return state;
    }

    WorldViewport viewport() {
        return scene;
    }

    BuildActions builds() {
        return builds;
    }

    EditorCamera camera() {
        return camera;
    }

    void rebindPanel() {
        if (worldPass) scene.applyViewport();
    }

    void restoreViewport() {
        terrain.end();
        // Modded world renderers can leave an extra push on the stack when the editor suppresses
        // the hand or player. At the stack limit the first label's pop discards the whole UI transform.
        if (!secondary && worldMatrixDepth > 0) {
            int extra = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) - worldMatrixDepth;
            if (extra > 0) {
                int mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                for (int i = 0; i < extra; i++) GL11.glPopMatrix();
                GL11.glMatrixMode(mode);
            }
            worldMatrixDepth = 0;
        }
        worldPass = false;
        if (clipped && !secondary) {
            GL11.glPopAttrib();
            clipped = false;
        }
        GL11.glViewport(0, 0, game.displayWidth, game.displayHeight);
    }

    void drawWorldFeedback() {
        if (secondary) {
            scene.drawSecondary();
            return;
        }
        int x = Mouse.getX();
        int y = Mouse.getY();
        transform.updateGesture(metrics, x, y);
        boolean over = !menu.active() && hadFocus
            && !transform.dragging()
            && workspace.pointsAtWorld(metrics.logicalX(x), metrics.logicalY(y));
        MovingObjectPosition hit = camera.dragging() ? camera.dragHit() : over ? scene.traceBlock(x, y) : null;
        var candidate = workspace
            .materialPreview(metrics.logicalX(x), metrics.logicalY(y), System.nanoTime() / 1_000_000);
        tools.drawFeedback(
            hit,
            x,
            y,
            over,
            menu.active() || workspace.input.popupOpen(),
            candidate,
            workspace.previewingTrim(),
            workspace.sectionPreview(),
            isShiftKeyDown());
    }

    void reloadAssets() {
        schematicViewer.close();
        paint.close();
        terrain.close();
        scene.invalidateTextures();
    }

    @Override
    public void updateScreen() {
        // LWJGL3 can replay held keys as fresh presses on focus gain. Wait one full input tick
        // before forgetting keys released in another window, where we never got the key-up.
        if (hadFocus && refocusTicks > 0 && --refocusTicks == 0)
            previewKeysDown.removeIf(key -> !Keyboard.isKeyDown(key));
        paint.tick();
        com.worive.forma.client.render.MaterialIndex.tick(colorMaterials);
        workspace.tick();
        menu.tick(game);
    }

    @Override
    public void drawScreen(int unusedX, int unusedY, float partialTicks) {
        int rawX = Mouse.getX();
        int rawY = Mouse.getY();
        int x = metrics.logicalX(rawX);
        int y = metrics.logicalY(rawY);
        if (!menu.active() && hadFocus && !camera.dragging() && !transform.dragging() && state.wand == null)
            workspace.input.move(x, y);
        paint.begin(metrics);
        try {
            Rect panel = workspace.activeViewport();
            paint.pushClip(panel);
            boolean interactive = !menu.active() && hadFocus
                && state.wand == null
                && panel.contains(x, y)
                && workspace.pointsAtWorld(x, y);
            if (!menu.active() && !workspace.input.popupOpen()) {
                transform.draw(paint, metrics, panel, rawX, rawY, interactive, isShiftKeyDown());
                scene.drawLabels(paint, metrics);
            }
            boolean hover = interactive && !camera.dragging()
                && !transform.dragging()
                && !tools.painting()
                && workspace.input.dragging() == null;
            String reference = transform.drawReferences(paint, metrics, panel, rawX, rawY, hover);
            paint.popClip();
            workspace.draw(paint, x, y, reference);
        } finally {
            paint.end();
        }
        menu.draw(game, rawX, rawY, partialTicks);
    }

    private boolean holdingPreview() {
        return originalHold != null || differenceHold != null;
    }

    // A hold owns only a view it enabled. Leave the player's toggled views alone.
    private void endPreviewHolds() {
        if (originalHold != null) state.original = false;
        if (differenceHold != null) state.fillDifferences = false;
        originalHold = differenceHold = null;
    }

    private boolean stale(PreviewHold hold) {
        return hold != null && (state.tool != hold.tool() || hold.revision() != state.selection.revision()
            || workspace.input.popupOpen()
            || !workspace.input.hasCapture() && hold.focus() != workspace.input.focusedWidget());
    }

    private void previewKey(EditorShortcut action, int code) {
        boolean fill = state.tool == Tool.FILL;
        if (!fill && (action == EditorShortcut.ORIGINAL ? !scene.canCompare() : !scene.canShowDifferences())) return;
        if (action == EditorShortcut.TOGGLE_DIFFERENCES) {
            // Toggling while held pins the visible result until the next toggle.
            if (differenceHold == null) state.fillDifferences = !state.fillDifferences;
            differenceHold = null;
            return;
        }
        if (fill && !builds.canCompareFill()) return;
        PreviewHold hold = new PreviewHold(
            code,
            state.tool,
            state.selection.revision(),
            workspace.input.focusedWidget());
        if (action == EditorShortcut.ORIGINAL && !state.original) {
            originalHold = hold;
            state.original = true;
        } else if (action == EditorShortcut.HOLD_DIFFERENCES && !state.fillDifferences) {
            differenceHold = hold;
            state.fillDifferences = true;
        }
    }

    private boolean usable() {
        if (game.theWorld == null || game.thePlayer == null) {
            exit();
            return false;
        }
        if (!Display.isActive()) {
            if (hadFocus) {
                endPreviewHolds();
                camera.endDrag();
                transform.clearDrag();
                state.wand = null;
                tools.cancelPaint();
                state.cancelCorner();
                held.clear();
                pendingKeypadDigit = 0;
                workspace.input.releasePointer();
                if (tools.placing()) state.pasteHistory.finish(true);
                KeyBinding.unPressAllKeys();
            }
            hadFocus = false;
            return false;
        }
        if (!hadFocus && !previewKeysDown.isEmpty()) refocusTicks = 2;
        if (!state.original) originalHold = null;
        if (stale(originalHold) || stale(differenceHold)) endPreviewHolds();
        hadFocus = true;
        return true;
    }

    @Override
    public void handleMouseInput() {
        if (!usable() || game.currentScreen != this) return;
        if (menu.active()) {
            menu.input(game, true);
            return;
        }
        int button = Mouse.getEventButton();
        boolean pressed = Mouse.getEventButtonState();
        if (button >= 0 && pressed) pendingKeypadDigit = 0;
        if (camera.handleMouseButton(button, pressed)) return;
        if (transform.dragging()) {
            int scroll = Mouse.getEventDWheel();
            if (scroll != 0 && isShiftKeyDown())
                transform.scrollCopies(Integer.signum(scroll) * Math.max(1, Math.abs(scroll) / 120));
            if (pressed && isShiftKeyDown()
                && EditorShortcut.pointer(button, isCtrlKeyDown(), EditorShortcut.altDown()) == EditorShortcut.TARGET) {
                int x = Mouse.getEventX(), y = Mouse.getEventY();
                if (workspace.pointsAtWorld(metrics.logicalX(x), metrics.logicalY(y))) transform.applyShownCopies(x, y);
                return;
            }
            if (!pressed && EditorShortcut.pointer(button, false) == EditorShortcut.LOOK) {
                int x = Mouse.getEventX(), y = Mouse.getEventY();
                String copy = isShiftKeyDown() ? transform.releaseCopies(x, y) : null;
                if (copy == null) transform.releaseDrag(metrics, x, y);
                else workspace.previewCopies(copy);
            }
            return;
        }
        if (button >= 0 && pressed && EditorShortcut.mouse(button) == toggle.getKeyCode() && !workspace.editingText()) {
            exit();
            return;
        }
        int eventX = Mouse.getEventX();
        int eventY = Mouse.getEventY();
        int x = metrics.logicalX(eventX);
        int y = metrics.logicalY(eventY);
        int wheel = Mouse.getEventDWheel();
        int steps = wheel == 0 ? 0 : Integer.signum(wheel) * Math.max(1, Math.abs(wheel) / 120);
        if (state.wand != null) {
            tools.sweepWand(
                eventX,
                eventY,
                workspace.pointsAtWorld(x, y) && workspace.activeViewport()
                    .contains(x, y));
            state.wand.scroll(steps);
            state.wand.modifiers(isShiftKeyDown(), EditorShortcut.altDown());
            if (button == wandButton && !pressed) state.finishWand();
            return;
        }
        // A fast drag can cross the threshold on release. Resolve the drop after the grid gives up capture.
        if (!tools.painting()) workspace.input.move(x, y);
        boolean overWorld = workspace.pointsAtWorld(x, y) && scene.focalPixels() > 0;
        if (tools.painting()) {
            tools.paintMouse(
                button,
                pressed,
                overWorld && workspace.activeViewport()
                    .contains(x, y),
                eventX,
                eventY);
            return;
        }
        if (overWorld && (pressed || steps != 0)) {
            int id = workspace.views.at(x, y);
            if (id != workspace.views.active()) {
                workspace.views.select(id);
                camera.select(id);
                layout();
                scene.inspect(scene.traceBlock(eventX, eventY));
            }
            if (pressed && workspace.pickingJump()) {
                if (button == 0) {
                    scene.inspect(scene.traceBlock(eventX, eventY));
                    workspace.navigate(Navigation.Move.JUMP);
                } else workspace.dismissInput();
                return;
            }
            boolean control = isCtrlKeyDown();
            if (pressed && button == 0 && workspace.sampling()) {
                handleViewportClick(EditorShortcut.PICK, button, eventX, eventY);
                return;
            }
            if (pressed) {
                boolean alt = EditorShortcut.altDown();
                EditorShortcut action = EditorShortcut.pointer(button, control, alt);
                // An explicit binding (including pan or sampling) takes priority over a temporary Wand modifier.
                if (action == null && alt
                    && tools.wandReady()
                    && EditorShortcut.pointer(button, control) == EditorShortcut.TARGET) action = EditorShortcut.TARGET;
                if (handleViewportClick(action, button, eventX, eventY)) return;
            }
            EditorShortcut wheelAction = steps == 0 ? null : EditorShortcut.wheel(control);
            if (wheelAction != null) {
                if (wheelAction == EditorShortcut.SCROLL_MOVE && !workspace.editingText()
                    && transform.scrollMove(steps, heldAxis())) return;
                camera.zoom(eventX, eventY, steps);
                return;
            }
        }
        if (!pressed && button >= 0 && workspace.input.dragging() != null)
            scene.inspect(overWorld ? scene.traceBlock(eventX, eventY) : null);
        if (button >= 0) {
            if (pressed) workspace.input.down(x, y, button, isCtrlKeyDown());
            else workspace.input.up(x, y, button, isShiftKeyDown());
        }
        if (steps != 0 && (!isCtrlKeyDown() || !workspace.scrollPreviewOpacity(steps))) workspace.scroll(x, y, steps);
        layout();
        camera.select(workspace.views.active());
    }

    private boolean handleViewportClick(EditorShortcut action, int button, int x, int y) {
        if (action == null) return false;
        switch (action) {
            case LOOK, ORBIT, PAN -> {
                workspace.input.focus(null);
                boolean dragging = action == EditorShortcut.LOOK
                    && transform.beginDrag(metrics, workspace.activeViewport(), x, y);
                if (dragging) return true;
                Gesture gesture = action == EditorShortcut.LOOK ? Gesture.LOOK
                    : action == EditorShortcut.ORBIT ? Gesture.ORBIT : Gesture.PAN;
                camera.beginDrag(gesture, button, x, y);
            }
            case TARGET -> {
                workspace.input.focus(null);
                if (state.frame.picking) return true;
                if (tools.wandReady()) {
                    tools.beginWand(x, y);
                    if (state.wand != null) {
                        wandButton = button;
                        state.wand.modifiers(isShiftKeyDown(), EditorShortcut.altDown());
                        held.remove(Keyboard.KEY_LSHIFT);
                        held.remove(Keyboard.KEY_RSHIFT);
                    }
                } else if (tools.placing() || !tools.beginPaint(button, x, y)) tools.target(x, y);
            }
            case EXTEND, PICK -> {
                if (action == EditorShortcut.EXTEND && tools.extend(x, y)) return true;
                scene.inspect(scene.traceBlock(x, y));
                if (action == EditorShortcut.PICK && !workspace.sampling() && workspace.beginWorldDrag(button)) {
                    return true;
                }
                workspace.pickMaterial();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void handleKeyboardInput() {
        if (!usable() || game.currentScreen != this) return;
        if (menu.active()) {
            menu.input(game, false);
            return;
        }
        int code = Keyboard.getEventKey();
        if (state.wand != null) state.wand.modifiers(isShiftKeyDown(), EditorShortcut.altDown());
        char digit = keypadDigit(code);
        if (!Keyboard.getEventKeyState()) {
            held.remove(code);
            previewKeysDown.remove(code);
            if (originalHold != null && code == originalHold.key()) {
                originalHold = null;
                state.original = false;
            }
            if (differenceHold != null && code == differenceHold.key()) {
                differenceHold = null;
                state.fillDifferences = false;
            }
            // LWJGL3ify normally delivers a separate text event. Fall back on release if it never arrived.
            if (digit != 0 && digit == pendingKeypadDigit) {
                pendingKeypadDigit = 0;
                if (workspace.editingText()) workspace.input.key(UiKey.OTHER, digit, false, false);
            }
            return;
        }
        char character = Keyboard.getEventCharacter();
        boolean repeat = Keyboard.isRepeatEvent();
        boolean shift = isShiftKeyDown();
        boolean control = isCtrlKeyDown();
        if (EditorShortcut.capture(workspace, code, control, shift)) return;
        EditorShortcut action = EditorShortcut.key(code, control, shift, EditorShortcut.altDown());
        if (code != Keyboard.KEY_NONE || character == pendingKeypadDigit) {
            pendingKeypadDigit = !control && workspace.editingText() && character < ' ' ? digit : 0;
        }
        if (action == EditorShortcut.CANCEL && !repeat) {
            if (state.wand != null) state.wand = null;
            else if (holdingPreview()) endPreviewHolds();
            else if (workspace.pickingJump()) workspace.dismissInput();
            else if (tools.painting()) tools.cancelPaint();
            else if (transform.dragging()) transform.cancelDrag();
            else if (state.frame.picking && !workspace.input.popupOpen()) state.frame.picking = false;
            else if (camera.dragging()) camera.endDrag();
            else if (workspace.input.cancelDrag()) return;
            else if (workspace.editingText() && !workspace.input.popupOpen()) workspace.dismissInput();
            else if (state.guides.pickingPlane && !workspace.input.popupOpen()) state.guides.clear();
            else if (!workspace.input.popupOpen() && !tools.placing() && state.removeDrawingPoints(false)) return;
            else if (!workspace.input.popupOpen() && workspace.leaveFocusMode()) layout();
            else if (!workspace.input.popupOpen() && state.canReturnToStack() && !builds.busy()) {
                state.discardShapePreview();
                workspace.selectTool(Tool.STACK);
            } else if (!workspace.input.popupOpen() && state.reviewingCopies() && !builds.busy()) {
                var handles = state.finishCopyReview(true);
                workspace.selectTool(Tool.BOX);
                state.handles = handles;
            } else if (workspace.input.popupOpen() || !tools.cancelPlacement()) {
                if (!workspace.dismissInput() && !tools.cancelPreview() && !workspace.cancelRecolorArea())
                    openGameMenu();
            }
            return;
        }
        // Right Shift normally closes Forma. Both Shift keys belong to the Wand until release.
        if (state.wand != null) return;
        if (code != Keyboard.KEY_NONE && code == toggle.getKeyCode() && !workspace.editingText() && !repeat) {
            exit();
            return;
        }
        if (tools.painting()) return;
        if ((action == null || !action.previewShortcut()) && (camera.looking() || canFly()) && !repeat) held.add(code);
        if (camera.dragging() || transform.dragging()) return;
        if (workspace.cameraSpeedFocused() && !control && workspace.input.key(key(code), character, shift, false)) {
            return;
        }
        boolean overWorld = workspace.pointsAtWorld(metrics.logicalX(Mouse.getX()), metrics.logicalY(Mouse.getY()));
        boolean editorShortcut = !workspace.editingText() && !workspace.input.popupOpen()
            && !workspace.input.hasCapture();
        if (!repeat && EditorShortcut.shortcutsKey(code, control, shift) && !workspace.editingText()) {
            workspace.toggleShortcuts();
            return;
        }
        if (!repeat && code == Keyboard.KEY_TAB && control && !shift && workspace.openToolCatalog()) {
            layout();
            return;
        }
        if (editorShortcut && !tools.placing()
            && !control
            && !shift
            && code == Keyboard.KEY_BACK
            && state.removeDrawingPoints(false)) return;
        if (editorShortcut && action != null && action.previewShortcut()) {
            if (!repeat && previewKeysDown.add(code)) previewKey(action, code);
            return;
        }
        if (editorShortcut && overWorld && !workspace.input.hasFocus() && nudge(action)) return;
        if (!handleEditorAction(action, editorShortcut, overWorld, repeat)) {
            workspace.input.key(key(code), character, shift, control);
        }
        layout();
    }

    private boolean handleEditorAction(EditorShortcut action, boolean shortcutsAllowed, boolean overWorld,
        boolean repeat) {
        if (action == null) return false;
        if (action == EditorShortcut.SCALE_UP || action == EditorShortcut.SCALE_DOWN) {
            if (!repeat) workspace.scaleStep(action == EditorShortcut.SCALE_UP ? 1 : -1);
            return true;
        }
        if (!shortcutsAllowed) return false;
        if (action.presetSlot() >= 0) {
            if (tools.placing() || workspace.input.hasFocus()) return false;
            if (!repeat) workspace.recallPreset(action.presetSlot());
            return true;
        }
        if (action.tool() != null) {
            if (!repeat) workspace.selectTool(action.tool());
            return true;
        }
        if (action.move() != null) {
            if (!repeat) workspace.navigate(action.move());
            return true;
        }
        switch (action) {
            case EDIT_BUILD -> {
                if (!overWorld || workspace.input.hasFocus() || tools.placing()) return false;
                if (!repeat) workspace.editBuildAt(scene.pick(Mouse.getX(), Mouse.getY()));
            }
            case CYCLE -> {
                if (!repeat) builds.cycleBlock();
            }
            case FOCUS -> {
                if (!repeat) workspace.toggleFocusMode();
            }
            case FRAME_BLOCK -> {
                if (!overWorld) return false;
                if (!repeat && scene.focalPixels() > 0) {
                    BlockPos block = scene.pick(Mouse.getX(), Mouse.getY());
                    if (block != null) focus(List.of(), block);
                }
            }
            case FRAME -> {
                if (!overWorld) return false;
                if (!repeat) frameSelection();
            }
            case COPY -> {
                if (!repeat && !tools.placing()) builds.copy();
            }
            case PASTE -> {
                if (!repeat && !tools.placing()) beginPlacement();
            }
            case CONFIRM -> {
                if (workspace.input.hasFocus()) return false;
                if (state.frame.picking) return true;
                if (tools.hasConfirmation()) {
                    if (!repeat) tools.confirm();
                } else {
                    if (state.tool == Tool.BOX && overWorld && !repeat) {
                        tools.target(Mouse.getX(), Mouse.getY());
                        return true;
                    }
                    return !repeat && workspace.applyRegionTool();
                }
            }
            case DELETE_PIN -> {
                if (repeat || tools.placing()) return false;
                if (state.removeDrawingPoints(true)) return true;
                if (state.tool == Tool.SHAPE ? !state.removeFocusedPin() : !tools.removeMeasurePin()) return false;
            }
            case HANDLES -> {
                if (!tools.placing() && state.tool != Tool.BOX && state.tool != Tool.MOVE && state.tool != Tool.SHAPE)
                    return false;
                if (!repeat) state.cycleHandles();
            }
            case PIVOT -> {
                if (!repeat && !transform.pickPivot()) return false;
            }
            case LOCAL_AXES -> {
                if (!repeat && !transform.toggleAxes()) return false;
            }
            case ROTATE -> {
                if (!repeat && !transform.rotateMove()) return false;
            }
            case TILT -> {
                if (!repeat && !transform.tiltMove()) return false;
            }
            case FLIP -> {
                if (!repeat && !transform.flipMove()) return false;
            }
            case UNDO -> {
                if (!repeat) workspace.undo();
            }
            case REDO -> {
                if (!repeat) workspace.redo();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean nudge(EditorShortcut action) {
        if (action == null) return false;
        return switch (action) {
            case NUDGE_FORWARD -> transform.nudge(1, 0, 0);
            case NUDGE_BACK -> transform.nudge(-1, 0, 0);
            case NUDGE_LEFT -> transform.nudge(0, -1, 0);
            case NUDGE_RIGHT -> transform.nudge(0, 1, 0);
            case NUDGE_UP -> transform.nudge(0, 0, 1);
            case NUDGE_DOWN -> transform.nudge(0, 0, -1);
            default -> false;
        };
    }

    private void applyClipboard() {
        if (tools.pastePinned()) tools.confirm();
        else if (!tools.placing()) beginPlacement();
    }

    /** Opens the Paste tool, whose inspector turns, mirrors, and positions the preview. */
    private void beginPlacement() {
        if (!builds.canPaste()) return;
        workspace.selectTool(Tool.CLIPBOARD);
        if (!tools.placing()) tools.beginPlacement();
    }

    private static char keypadDigit(int code) {
        return switch (code) {
            case Keyboard.KEY_NUMPAD0 -> '0';
            case Keyboard.KEY_NUMPAD1 -> '1';
            case Keyboard.KEY_NUMPAD2 -> '2';
            case Keyboard.KEY_NUMPAD3 -> '3';
            case Keyboard.KEY_NUMPAD4 -> '4';
            case Keyboard.KEY_NUMPAD5 -> '5';
            case Keyboard.KEY_NUMPAD6 -> '6';
            case Keyboard.KEY_NUMPAD7 -> '7';
            case Keyboard.KEY_NUMPAD8 -> '8';
            case Keyboard.KEY_NUMPAD9 -> '9';
            default -> 0;
        };
    }

    static UiKey key(int code) {
        return switch (code) {
            case Keyboard.KEY_TAB -> UiKey.TAB;
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> UiKey.ENTER;
            case Keyboard.KEY_SPACE -> UiKey.SPACE;
            case Keyboard.KEY_LEFT -> UiKey.LEFT;
            case Keyboard.KEY_RIGHT -> UiKey.RIGHT;
            case Keyboard.KEY_UP -> UiKey.UP;
            case Keyboard.KEY_DOWN -> UiKey.DOWN;
            case Keyboard.KEY_HOME -> UiKey.HOME;
            case Keyboard.KEY_END -> UiKey.END;
            case Keyboard.KEY_BACK -> UiKey.BACKSPACE;
            case Keyboard.KEY_DELETE -> UiKey.DELETE;
            case Keyboard.KEY_A -> UiKey.A;
            case Keyboard.KEY_C -> UiKey.C;
            case Keyboard.KEY_V -> UiKey.V;
            case Keyboard.KEY_X -> UiKey.X;
            default -> UiKey.OTHER;
        };
    }

    private void frameSelection() {
        if (scene.focalPixels() <= 0) return;
        List<Cuboid> boxes = tools.frameBoxes(workspace.input.popupOpen());
        BlockPos hovered = boxes.isEmpty() ? scene.pick(Mouse.getX(), Mouse.getY()) : null;
        if (boxes.isEmpty() && hovered == null) return;
        focus(boxes, hovered);
    }

    private void focus(List<Cuboid> boxes, BlockPos hovered) {
        if (state.reducedMotion) camera.frame(boxes, hovered);
        else camera.focus(boxes, hovered);
    }

    private void openGameMenu() {
        held.clear();
        previewKeysDown.clear();
        endPreviewHolds();
        workspace.input.reset();
        menu.open(game, metrics.framebuffer(workspace.activeViewport()));
    }

    private void exit() {
        if (game.currentScreen == this) game.displayGuiScreen(null);
    }

    @Override
    public void onGuiClosed() {
        menu.close();
        workspace.close();
        state.wand = null;
        endPreviewHolds();
        workspace.cancelRecolorArea();
        workspace.saveInterface();
        state.isolated = false;
        state.original = false;
        state.impact = null;
        transform.clearDrag();
        tools.leaveWorkspace();
        terrain.close();
        scene.close();
        tools.cancelPaint();
        workspace.views.save(views.tabs);
        views.cameras.clear();
        // A lone default camera should still start wherever the player walked after closing.
        if (views.tabs.multiple()) camera.saveTabs(views.cameras, workspace.views::open);
        camera.close();
        workspace.input.reset();
        state.cancelCorner();
        state.clearShape();
        state.symmetryPicking = false;
        state.target = null;
        state.inspection = null;
        state.editPin = null;
        state.affected = 0;
        if (initialized) {
            Keyboard.enableRepeatEvents(priorRepeat);
        }
        schematicViewer.close();
        paint.close();
        KeyBinding.unPressAllKeys();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return menu.pausesGame();
    }
}
