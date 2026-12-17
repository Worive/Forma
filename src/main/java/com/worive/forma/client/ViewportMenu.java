package com.worive.forma.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.worive.forma.client.ui.core.Rect;

/** Hosts Minecraft's menu tree while the editor remains the world renderer and input owner. */
final class ViewportMenu {

    private GuiScreen screen;
    private Rect pixels;
    private boolean dispatching;
    private boolean navigating;
    private GuiScreen next;

    GuiScreen screen() {
        return screen;
    }

    boolean active() {
        return screen != null;
    }

    boolean pausesGame() {
        return active() && screen.doesGuiPauseGame();
    }

    void open(Minecraft game, Rect viewport) {
        screen = new GuiIngameMenu();
        resize(game, viewport);
    }

    void resize(Minecraft game, Rect viewport) {
        pixels = viewport;
        int scale = new ScaledResolution(game, pixels.width, pixels.height).getScaleFactor();
        // Keep even a narrow split pane large enough for two columns of settings.
        double factor = Math.min(scale, Math.min(pixels.width / 360.0, pixels.height / 240.0));
        if (factor <= 0) {
            close();
            return;
        }
        int width = (int) Math.round(pixels.width / factor);
        int height = (int) Math.round(pixels.height / factor);
        if (screen.width != width || screen.height != height)
            dispatch(game, () -> screen.setWorldAndResolution(game, width, height));
    }

    // Only claim transitions initiated by the hosted GUI. Death, disconnect and unrelated
    // screens must still be able to replace the editor and run its normal cleanup.
    boolean navigate(GuiScreen target) {
        if (!dispatching || target instanceof GuiGameOver || target instanceof GuiMainMenu) return false;
        navigating = true;
        next = target;
        return true;
    }

    void input(Minecraft game, boolean mouse) {
        if (mouse && Mouse.getEventButtonState() && !pixels.contains(Mouse.getEventX(), Mouse.getEventY())) return;
        dispatch(game, mouse ? screen::handleMouseInput : screen::handleKeyboardInput);
    }

    private void dispatch(Minecraft game, Runnable action) {
        dispatching = true;
        try {
            action.run();
            // Angelica replaces vanilla Video Settings during InitGuiEvent.Pre.
            while (navigating) {
                navigating = false;
                int width = screen.width, height = screen.height;
                screen.onGuiClosed();
                screen = next;
                next = null;
                if (screen == null) {
                    // Vanilla explicitly grabs the cursor after displayGuiScreen(null).
                    game.setIngameNotInFocus();
                    Keyboard.enableRepeatEvents(true);
                    return;
                }
                screen.setWorldAndResolution(game, width, height);
            }
        } finally {
            dispatching = false;
        }
    }

    int eventCoordinate(int original, boolean horizontal) {
        if (!dispatching || !active()) return original;
        return horizontal ? x(Mouse.getEventX()) : y(Mouse.getEventY());
    }

    private int x(int raw) {
        return Math.floorDiv((raw - pixels.x) * screen.width, pixels.width);
    }

    private int y(int raw) {
        return screen.height - 1 - Math.floorDiv((raw - pixels.y) * screen.height, pixels.height);
    }

    void tick(Minecraft game) {
        if (active()) dispatch(game, screen::updateScreen);
    }

    void draw(Minecraft game, int rawX, int rawY, float partialTicks) {
        if (!active()) return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glViewport(pixels.x, pixels.y, pixels.width, pixels.height);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(pixels.x, pixels.y, pixels.width, pixels.height);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, screen.width, screen.height, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslated(0, 0, -2000);
        try {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            dispatch(game, () -> screen.drawScreen(x(rawX), y(rawY), partialTicks));
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    void close() {
        if (active()) screen.onGuiClosed();
        screen = null;
        navigating = false;
        next = null;
    }
}
