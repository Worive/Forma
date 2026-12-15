package com.worive.forma.client.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.item.Item;
import net.minecraft.util.IIcon;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.worive.forma.Forma;
import com.worive.forma.client.render.BlockCatalog.Icon;
import com.worive.forma.client.ui.core.Rect;

/** Caches square inventory thumbnails with a fixed lighting rig and their own depth buffer. */
final class PaletteIcons implements AutoCloseable {

    private static final int TILE = 64;
    private static final int COLUMNS = 16;
    private static final int ATLAS_SIZE = TILE * COLUMNS;
    private static final int SLOTS_PER_PAGE = COLUMNS * COLUMNS;
    private static final int NEW_ICONS_PER_FRAME = 8;

    private final Minecraft mc;
    private final RenderItem items = new RenderItem();
    private final Map<Icon, Thumbnail> slots = new LinkedHashMap<>(64, 0.75f, true);
    private final Set<Icon> failed = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Framebuffer> pages = new ArrayList<>();
    private int frame;
    private int tick;
    private int remaining;

    PaletteIcons(Minecraft mc) {
        this.mc = mc;
    }

    void beginFrame() {
        frame++;
        remaining = NEW_ICONS_PER_FRAME;
    }

    void tick() {
        tick++;
    }

    boolean waiting(Icon icon) {
        return remaining <= 0 && !slots.containsKey(icon)
            && !failed.contains(icon)
            && OpenGlHelper.isFramebufferEnabled();
    }

    void draw(Icon icon, Rect bounds, Rect pixelClip) {
        if (failed.contains(icon)) return;
        if (!OpenGlHelper.isFramebufferEnabled()) {
            drawDirect(icon, bounds, pixelClip);
            return;
        }
        Thumbnail thumbnail = slots.get(icon);
        if (thumbnail == null) {
            if (remaining <= 0) return;
            remaining--;
            thumbnail = new Thumbnail(nextSlot(), animated(icon));
            slots.put(icon, thumbnail);
            if (!bake(icon, thumbnail.index)) return;
            thumbnail.bakedTick = tick;
        } else if (thumbnail.animated && thumbnail.bakedTick != tick) {
            if (!bake(icon, thumbnail.index)) return;
            thumbnail.bakedTick = tick;
        }
        thumbnail.drawnFrame = frame;

        int index = thumbnail.index;
        float left = (float) tileX(index) / ATLAS_SIZE;
        float bottom = (float) tileY(index) / ATLAS_SIZE;
        float right = left + (float) TILE / ATLAS_SIZE;
        float top = bottom + (float) TILE / ATLAS_SIZE;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        pages.get(index / SLOTS_PER_PAGE)
            .bindFramebufferTexture();
        GL11.glColor4f(1, 1, 1, 1);
        // The inventory renderer blends translucent texels over transparent black in the atlas.
        OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(left, top);
        GL11.glVertex2i(bounds.x, bounds.y);
        GL11.glTexCoord2f(left, bottom);
        GL11.glVertex2i(bounds.x, bounds.bottom());
        GL11.glTexCoord2f(right, bottom);
        GL11.glVertex2i(bounds.right(), bounds.bottom());
        GL11.glTexCoord2f(right, top);
        GL11.glVertex2i(bounds.right(), bounds.y);
        GL11.glEnd();
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }

    private int nextSlot() {
        if (slots.size() >= pages.size() * SLOTS_PER_PAGE && !slots.isEmpty()) {
            var oldest = slots.values()
                .iterator();
            Thumbnail thumbnail = oldest.next();
            // Keep the previous frame's working set until all of this frame's icons have been drawn.
            if (thumbnail.drawnFrame < frame - 1) {
                oldest.remove();
                return thumbnail.index;
            }
        }
        return slots.size();
    }

    private static boolean animated(Icon icon) {
        try {
            if (animatedSprite(icon.stack.getIconIndex())) return true;
            if (icon.stack.getItemSpriteNumber() == 0) {
                for (int side = 0; side < 6; side++) {
                    if (animatedSprite(icon.block.getIcon(side, icon.metadata))) return true;
                }
            }
            Item item = icon.stack.getItem();
            if (item.requiresMultipleRenderPasses()) {
                int count = item.getRenderPasses(icon.stack.getItemDamage());
                for (int pass = 0; pass < count; pass++) {
                    if (animatedSprite(item.getIcon(icon.stack, pass))) return true;
                }
            }
        } catch (RuntimeException | LinkageError exception) {
            Forma.LOG.debug("Could not inspect animation for palette icon {}", icon.stack, exception);
        }
        return false;
    }

    private static boolean animatedSprite(IIcon icon) {
        return icon instanceof TextureAtlasSprite sprite && sprite.hasAnimationMetadata();
    }

    private static int tileX(int slot) {
        return slot % COLUMNS * TILE;
    }

    private static int tileY(int slot) {
        return slot / COLUMNS % COLUMNS * TILE;
    }

    private boolean bake(Icon icon, int slot) {
        int drawBuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readBuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glPushAttrib(
            GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT
                | GL11.GL_ENABLE_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_CURRENT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, TILE, TILE, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslatef(0, 0, -2000);

        try {
            if (slot / SLOTS_PER_PAGE == pages.size()) {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                Framebuffer page = new Framebuffer(ATLAS_SIZE, ATLAS_SIZE, true);
                // Filter when drawing to the screen so the cached texture keeps its full detail.
                page.setFramebufferFilter(GL11.GL_LINEAR);
                pages.add(page);
            }
            pages.get(slot / SLOTS_PER_PAGE)
                .bindFramebuffer(false);
            int x = tileX(slot);
            int y = tileY(slot);
            GL11.glViewport(x, y, TILE, TILE);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(x, y, TILE, TILE);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            return render(icon, new Rect(3, 3, TILE - 6, TILE - 6));
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawBuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readBuffer);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopAttrib();
        }
    }

    private void drawDirect(Icon icon, Rect bounds, Rect pixelClip) {
        GL11.glPushAttrib(
            GL11.GL_SCISSOR_BIT | GL11.GL_ENABLE_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_CURRENT_BIT);
        try {
            GL11.glScissor(pixelClip.x, pixelClip.y, pixelClip.width, pixelClip.height);
            GL11.glDepthMask(true);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            render(icon, bounds);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private boolean render(Icon icon, Rect bounds) {
        GL11.glPushMatrix();
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glColor4f(1, 1, 1, 1);
            RenderHelper.enableGUIStandardItemLighting();
            GL11.glTranslatef(bounds.x, bounds.y, 0);
            GL11.glScalef(bounds.width / 16f, bounds.height / 16f, bounds.width / 16f);
            items.renderItemIntoGUI(mc.fontRenderer, mc.getTextureManager(), icon.stack, 0, 0);
            return true;
        } catch (RuntimeException | LinkageError exception) {
            failed.add(icon);
            Forma.LOG.debug("Could not draw palette icon {}", icon.stack, exception);
            return false;
        } finally {
            RenderHelper.disableStandardItemLighting();
            GL11.glPopMatrix();
        }
    }

    @Override
    public void close() {
        for (Framebuffer page : pages) page.deleteFramebuffer();
        pages.clear();
        slots.clear();
        failed.clear();
    }

    private static final class Thumbnail {

        final int index;
        final boolean animated;
        int drawnFrame;
        int bakedTick;

        Thumbnail(int index, boolean animated) {
            this.index = index;
            this.animated = animated;
        }
    }
}
