package com.worive.forma.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.worive.forma.Tags;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.render.MinecraftPaint;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.WorldControls;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.api.WorldProperties.Weather;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;
import com.worive.forma.common.core.SelectionBoundary;

/** Renders the live workspace widgets over a static scene without opening a world. */
final class EditorPreviewScreen extends GuiScreen {

    private static final ResourceLocation BACKDROP = new ResourceLocation(
        "textures/gui/title/background/panorama_0.png");
    private final GuiScreen parent;
    private final Workspace workspace;
    private final MinecraftPaint paint;
    private final PreviewData data = new PreviewData();
    private final boolean priorRepeat;
    private ScreenMetrics metrics;

    EditorPreviewScreen(Minecraft mc, GuiScreen parent, List<Material> materials, int toggleKey,
        ToolPreferences toolPreferences) {
        this.parent = parent;
        paint = new MinecraftPaint(mc);
        EditorState state = new EditorState();
        BlockPos first = new BlockPos(-142, 68, 310);
        state.selection.commit(new Cuboid(first, first.add(new BlockPos(11, 7, 17))), false);
        state.target = new EditorState.Target(new BlockPos(-136, 71, 318), "Stone Bricks", "minecraft:stonebrick", 0);
        state.material = materials.stream()
            .filter(block -> block.registry.equals("minecraft:stonebrick") && block.metadata == 0)
            .findFirst()
            .orElse(materials.isEmpty() ? null : materials.get(0));
        state.tool(Tool.FILL);
        BuildActions builds = new BuildActions(state, data, () -> 256);
        List<Workspace.Shortcut> shortcuts = EditorShortcut.catalog(toggleKey);
        workspace = new Workspace(new Workspace.Host() {

            @Override
            public void frameSelection() {}

            @Override
            public void frameBox(Cuboid box) {}

            @Override
            public String navigate(Navigation.Move move) {
                return "";
            }

            @Override
            public void exit() {
                EditorPreviewScreen.this.exit();
            }

            @Override
            public boolean cameraCaptured() {
                return false;
            }

            @Override
            public void pasteClipboard() {}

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
                return EditorShortcut.footer(state, builds, false, false, toggleKey);
            }

            @Override
            public String toolHint(Tool tool) {
                return EditorShortcut.toolHint(tool, toggleKey);
            }

            @Override
            public String facing() {
                return "North";
            }

            @Override
            public BlockVariant blockAt(BlockPos pos) {
                return new BlockVariant(
                    pos.y > 72 ? "minecraft:air" : pos.x % 3 == 0 ? "minecraft:cobblestone" : "minecraft:stonebrick",
                    0);
            }
        }, state, builds, data, materials, toolPreferences, shortcuts, EditorScreen.CLIPBOARD, Tags.VERSION);
        workspace.keybindings(new EditorKeybindings(shortcuts, () -> toggleKey));
        priorRepeat = Keyboard.areRepeatEventsEnabled();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        layout();
    }

    private void layout() {
        metrics = new ScreenMetrics(
            mc.displayWidth,
            mc.displayHeight,
            workspace.scale(mc.displayWidth, mc.displayHeight));
        workspace.layout(metrics.width, metrics.height);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        mc.getTextureManager()
            .bindTexture(BACKDROP);
        GL11.glColor4f(1, 1, 1, 1);
        int cropWidth = Math.min(256, 256 * width / height);
        int cropHeight = Math.min(256, 256 * height / width);
        func_152125_a(
            0,
            0,
            (256 - cropWidth) / 2f,
            (256 - cropHeight) / 2f,
            cropWidth,
            cropHeight,
            width,
            height,
            256,
            256);
        int x = metrics.logicalX(Mouse.getX());
        int y = metrics.logicalY(Mouse.getY());
        workspace.input.move(x, y);
        paint.begin(metrics);
        try {
            int time = data.displayedTime();
            if (time >= 13000 && time < 22800) paint.fill(workspace.viewport(), 0x7F101A2D);
            if (data.properties()
                .weather() != Weather.CLEAR) paint.fill(workspace.viewport(), 0x503E4948);
            workspace.draw(paint, x, y);
        } finally {
            paint.end();
        }
    }

    @Override
    public void updateScreen() {
        paint.tick();
        workspace.tick();
    }

    @Override
    public void handleMouseInput() {
        int x = metrics.logicalX(Mouse.getEventX());
        int y = metrics.logicalY(Mouse.getEventY());
        int button = Mouse.getEventButton();
        workspace.input.move(x, y);
        if (button >= 0) {
            if (Mouse.getEventButtonState()) workspace.input.down(x, y, button, isCtrlKeyDown());
            else workspace.input.up(x, y, button);
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) workspace.scroll(x, y, Integer.signum(wheel));
        layout();
    }

    @Override
    public void handleKeyboardInput() {
        if (!Keyboard.getEventKeyState()) return;
        int code = Keyboard.getEventKey();
        boolean control = isCtrlKeyDown();
        boolean shift = isShiftKeyDown();
        if (EditorShortcut.capture(workspace, code, control, shift)) return;
        if (code == Keyboard.KEY_ESCAPE) {
            if (!workspace.dismissInput()) exit();
        } else if (EditorShortcut.shortcutsKey(code, control, shift) && !workspace.editingText()) {
            workspace.toggleShortcuts();
        } else if (code == Keyboard.KEY_TAB && control && !shift && workspace.openToolCatalog()) {
            // The catalog owns Tab while it is open.
        } else
            if (!workspace.input.popupOpen() && !workspace.editingText() && toolAction(code, control, shift) != null) {
                workspace.selectTool(toolAction(code, control, shift).tool());
            } else {
                UiKey key = EditorScreen.key(code);
                workspace.input.key(key, Keyboard.getEventCharacter(), shift, control);
            }
        layout();
    }

    private static EditorShortcut toolAction(int code, boolean control, boolean shift) {
        EditorShortcut action = EditorShortcut.key(code, control, shift, EditorShortcut.altDown());
        return action == null || action.tool() == null ? null : action;
    }

    private void exit() {
        if (mc.currentScreen == this) mc.displayGuiScreen(parent);
    }

    @Override
    public void onGuiClosed() {
        workspace.saveInterface();
        Keyboard.enableRepeatEvents(priorRepeat);
        paint.close();
    }

    private static final class PreviewData implements BuildBackend, WorldControls {

        private BuildTimeline timeline = BuildTimeline.EMPTY;
        private WorldProperties world = new WorldProperties(
            6000,
            false,
            Weather.CLEAR,
            false,
            false,
            false,
            false,
            false,
            WorldProperties.DEFAULT_RANDOM_TICKS);
        private boolean restoreFreeze;
        private Weather restoreWeather;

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
            String message;
            if (request instanceof BuildRequest.Fill fill) {
                Mode mode = fill.mode();
                SelectionBoundary boundary = mode == Mode.VOLUME ? null
                    : new SelectionBoundary(fill.selection(), mode == Mode.FACES);
                int count = 0;
                for (Cuboid box : fill.selection()) {
                    for (BlockPos pos : box) {
                        if (boundary == null || boundary.exposed(pos)) count++;
                    }
                }
                recordPreview(
                    fill.pattern() == null ? mode.title
                        : mode.title + " · "
                            + fill.pattern()
                                .label(),
                    count,
                    Cuboid.span(fill.selection()));
                message = mode == Mode.VOLUME ? "Previewed fill" : "Previewed " + mode.title;
            } else if (request instanceof BuildRequest.Hollow hollow) {
                int count = new SelectionBoundary(hollow.selection(), true).interior(hollow.thickness())
                    .size();
                recordPreview(
                    "Hollow · " + (hollow.material() == null ? "Air"
                        : hollow.material()
                            .name()),
                    count,
                    Cuboid.span(hollow.selection()));
                message = "Previewed hollow";
            } else if (request instanceof BuildRequest.Navigate navigate && timeline.canNavigate(navigate.target())) {
                timeline = new BuildTimeline(timeline.entries, navigate.target(), -1);
                message = "Preview history updated";
            } else {
                message = "This action requires a world";
            }
            complete.accept(new BuildResult(message, timeline, null));
            return true;
        }

        private void recordPreview(String label, int count, Cuboid bounds) {
            List<BuildTimeline.Entry> entries = new ArrayList<>(timeline.entries.subList(0, timeline.position));
            entries.add(new BuildTimeline.Entry(label, count, 0, bounds));
            timeline = new BuildTimeline(entries, entries.size(), -1);
        }

        @Override
        public WorldProperties properties() {
            return world;
        }

        @Override
        public String propertiesError() {
            return "";
        }

        @Override
        public boolean ready() {
            return true;
        }

        @Override
        public void refreshProperties() {}

        @Override
        public int displayedTime() {
            return world.time();
        }

        @Override
        public void setTime(int ticks) {
            world = with(ticks, world.frozen(), world.weather(), world.weatherStopped(), world.environmentDisabled());
        }

        @Override
        public void toggleDaylight() {
            world = with(world.time(), !world.frozen(), world.weather(), world.weatherStopped(), false);
        }

        @Override
        public void setWeather(Weather weather) {
            world = with(world.time(), world.frozen(), weather, world.weatherStopped(), false);
        }

        @Override
        public void toggleWeather() {
            world = with(world.time(), world.frozen(), Weather.CLEAR, !world.weatherStopped(), false);
        }

        @Override
        public void toggleEnvironment() {
            if (world.environmentDisabled()) {
                world = with(world.time(), restoreFreeze, restoreWeather, false, false);
            } else {
                restoreFreeze = world.frozen();
                restoreWeather = world.weather();
                world = with(world.time(), true, Weather.CLEAR, true, true);
            }
        }

        @Override
        public void toggleGravity() {
            world = new WorldProperties(
                world.time(),
                world.frozen(),
                world.weather(),
                world.weatherStopped(),
                world.environmentDisabled(),
                !world.gravityStopped(),
                world.flowStopped(),
                world.fireStopped(),
                world.randomTickSpeed());
        }

        @Override
        public void toggleFlow() {
            world = new WorldProperties(
                world.time(),
                world.frozen(),
                world.weather(),
                world.weatherStopped(),
                world.environmentDisabled(),
                world.gravityStopped(),
                !world.flowStopped(),
                world.fireStopped(),
                world.randomTickSpeed());
        }

        @Override
        public void toggleFire() {
            physics(!world.fireStopped(), world.randomTickSpeed());
        }

        @Override
        public void setRandomTickSpeed(int attempts) {
            physics(world.fireStopped(), attempts);
        }

        private void physics(boolean fireStopped, int attempts) {
            world = new WorldProperties(
                world.time(),
                world.frozen(),
                world.weather(),
                world.weatherStopped(),
                world.environmentDisabled(),
                world.gravityStopped(),
                world.flowStopped(),
                fireStopped,
                attempts);
        }

        private WorldProperties with(int time, boolean frozen, Weather weather, boolean weatherStopped,
            boolean disabled) {
            return new WorldProperties(
                time,
                frozen,
                weather,
                weatherStopped,
                disabled,
                world.gravityStopped(),
                world.flowStopped(),
                world.fireStopped(),
                world.randomTickSpeed());
        }
    }
}
