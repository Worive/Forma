package com.worive.forma.client;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.gtnewhorizons.horizonqa.api.client.ClickTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientScenario;
import com.gtnewhorizons.horizonqa.api.client.ClientTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientWindow;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.client.viewport.EditorCamera;
import com.worive.forma.client.viewport.WorldViewport;
import com.worive.forma.common.core.BlockPos;

final class FormaUi {

    private static final int BLOCK_SEARCH_STEP = 4;

    private FormaUi() {}

    static ClientScenario openWithoutSelection(ClientScenario scenario) {
        return scenario.client("press the workspace key", c -> pressWorkspaceKey())
            .awaitScreen(EditorScreen.class)
            .resizeWindow(1920, 1080)
            .client("start from Select with default panels and no selection", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                workspace(screen).restoreInterface(com.worive.forma.client.editor.ToolPreferences.Interface.DEFAULT);
                state(screen).clearSelection();
                workspace(screen).selectTool(Tool.BOX);
            });
    }

    static void pressWorkspaceKey() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null) throw new AssertionError("Expected no screen, found " + mc.currentScreen);
        // ClientTest.key needs an open screen, so it cannot press a world keybinding.
        KeyBinding.onTick(Keyboard.KEY_RSHIFT);
    }

    static void assertClosed(GuiScreen screen) {
        if (screen != null) throw new AssertionError("Screen still open: " + screen);
    }

    static void flyTo(WorldServer world, double x, double y, double z, float yaw, float pitch) {
        if (world.playerEntities.size() != 1) {
            throw new IllegalStateException("Expected one player, found " + world.playerEntities.size());
        }
        EntityPlayerMP player = (EntityPlayerMP) world.playerEntities.get(0);
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, pitch);
    }

    static EditorScreen editor(ClientWindow window) {
        GuiScreen screen = window.screen();
        return screen instanceof EditorScreen ? (EditorScreen) screen : null;
    }

    static Workspace workspace(EditorScreen screen) {
        return screen.workspace();
    }

    static EditorState state(EditorScreen screen) {
        return screen.state();
    }

    static EditorCamera camera(EditorScreen screen) {
        return screen.camera();
    }

    static ClientTarget button(String description, Predicate<Button> match) {
        return widget(description, widget -> widget instanceof Button && match.test((Button) widget));
    }

    static ClientTarget label(String label) {
        return button("button " + label, b -> label.equals(b.label.get()));
    }

    static void assertSelected(ClientWindow window, String label) {
        ClickTarget selected = resolve(
            window,
            "selected " + label,
            widget -> widget instanceof Button button && label.equals(button.label.get())
                && button.active.getAsBoolean());
        if (selected == null) throw new AssertionError("Expected " + label + " to be selected");
    }

    static ClientTarget help(String description, String prefix) {
        return button(description, b -> b.help.startsWith(prefix));
    }

    static ClientTarget widget(String description, Predicate<Widget> match) {
        return ClientTarget.of(description, window -> resolve(window, description, match));
    }

    static ClientTarget catalogRow(Tool tool) {
        String description = "catalog row " + tool.title;
        Predicate<Widget> match = widget -> widget instanceof Button button
            && button.help.startsWith(tool.title + "\t");
        return ClientTarget.of(description, window -> resolve(window, description, match));
    }

    static ClientTarget member(String description, Function<Workspace, Widget> member) {
        return ClientTarget.of(description, window -> {
            EditorScreen screen = editor(window);
            if (screen == null) return null;
            Widget target = member.apply(workspace(screen));
            return resolve(window, description, widget -> widget == target);
        });
    }

    private static ClickTarget resolve(ClientWindow window, String description, Predicate<Widget> match) {
        EditorScreen screen = editor(window);
        if (screen == null) return null;
        Workspace workspace = workspace(screen);
        List<Widget> found = new ArrayList<>();
        List<Rect> areas = new ArrayList<>();
        collect(workspace.input.clickable(), workspace.input.screen(), match, found, areas);
        if (found.isEmpty()) return null;
        if (found.size() > 1) {
            throw new IllegalStateException(found.size() + " widgets match " + description);
        }
        int last = found.size() - 1;
        Widget widget = found.get(last);
        if (widget instanceof Button button && !button.enabled.getAsBoolean()) return null;
        Rectangle area = toScreen(screen, workspace, areas.get(last));
        return area == null ? null : new ClickTarget(widget, area, () -> workspace.input.hovered(widget));
    }

    static Point viewportCenter(ClientWindow window) {
        EditorScreen screen = editor(window);
        if (screen == null) return null;
        Workspace workspace = workspace(screen);
        Rectangle viewport = toScreen(screen, workspace, workspace.viewport());
        return viewport == null ? null : new Point(viewport.x + viewport.width / 2, viewport.y + viewport.height / 2);
    }

    /** The screen point at the middle of the one visible widget whose help starts with the prefix. */
    static Function<ClientWindow, Point> centerOfHelp(String prefix) {
        return window -> {
            EditorScreen screen = editor(window);
            if (screen == null) return null;
            Workspace workspace = workspace(screen);
            List<Widget> found = new ArrayList<>();
            List<Rect> areas = new ArrayList<>();
            collect(
                workspace.input.clickable(),
                workspace.input.screen(),
                widget -> widget instanceof Button button && button.help.startsWith(prefix),
                found,
                areas);
            if (found.size() != 1) return null;
            Rectangle area = toScreen(screen, workspace, areas.get(0));
            return area == null ? null : new Point(area.x + area.width / 2, area.y + area.height / 2);
        };
    }

    static ClientTarget block(String description, BlockPos block) {
        Point[] cached = { null };
        return ClientTarget.of(description, window -> {
            EditorScreen screen = editor(window);
            if (screen == null) return null;
            WorldViewport scene = screen.viewport();
            if (cached[0] == null || !block.equals(pickAtScreenPoint(scene, screen, cached[0]))) {
                cached[0] = pointNearestCenterOf(scene, screen, block);
                if (cached[0] == null) return null;
            }
            return new ClickTarget(
                block,
                new Rectangle(cached[0].x, cached[0].y, 1, 1),
                () -> block.equals(scene.pick(Mouse.getX(), Mouse.getY())));
        });
    }

    static Point pointNearestCenterOf(WorldViewport scene, GuiScreen screen, BlockPos block) {
        List<Point> matches = new ArrayList<>();
        long sumX = 0;
        long sumY = 0;
        for (int y = 0; y < screen.height; y += BLOCK_SEARCH_STEP) {
            for (int x = 0; x < screen.width; x += BLOCK_SEARCH_STEP) {
                Point point = new Point(x, y);
                if (block.equals(pickAtScreenPoint(scene, screen, point))) {
                    matches.add(point);
                    sumX += x;
                    sumY += y;
                }
            }
        }
        if (matches.isEmpty()) return null;
        Point center = new Point((int) (sumX / matches.size()), (int) (sumY / matches.size()));
        Point best = matches.get(0);
        for (Point point : matches) if (point.distanceSq(center) < best.distanceSq(center)) best = point;
        return best;
    }

    private static BlockPos pickAtScreenPoint(WorldViewport scene, GuiScreen screen, Point point) {
        Minecraft mc = Minecraft.getMinecraft();
        // Horizon-QA maps a GUI point to the first native pixel it covers.
        int pixelX = (int) -Math.floorDiv(-(long) point.x * mc.displayWidth, screen.width);
        int pixelY = (int) -Math.floorDiv(-(long) (screen.height - point.y - 1) * mc.displayHeight, screen.height);
        return scene.pick(pixelX, pixelY);
    }

    static Rectangle toScreen(GuiScreen screen, Workspace workspace, Rect formaArea) {
        Minecraft mc = Minecraft.getMinecraft();
        ScreenMetrics metrics = new ScreenMetrics(
            mc.displayWidth,
            mc.displayHeight,
            workspace.scale(mc.displayWidth, mc.displayHeight));
        double sx = (double) screen.width / metrics.width;
        double sy = (double) screen.height / metrics.height;
        int x0 = (int) Math.ceil(formaArea.x * sx);
        int y0 = (int) Math.ceil(formaArea.y * sy);
        int x1 = (int) Math.floor(formaArea.right() * sx);
        int y1 = (int) Math.floor(formaArea.bottom() * sy);
        return x1 <= x0 || y1 <= y0 ? null : new Rectangle(x0, y0, x1 - x0, y1 - y0);
    }

    private static void collect(Widget widget, Rect clip, Predicate<Widget> match, List<Widget> found,
        List<Rect> areas) {
        if (!widget.visible) return;
        Rect area = clip.intersect(widget.bounds);
        if (area.width == 0 || area.height == 0) return;
        if (match.test(widget)) {
            found.add(widget);
            areas.add(area);
        }
        for (Widget child : widget.childrenView()) collect(child, area, match, found, areas);
    }
}
