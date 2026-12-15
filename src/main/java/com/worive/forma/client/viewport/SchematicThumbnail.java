package com.worive.forma.client.viewport;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.shader.Framebuffer;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.worive.forma.Forma;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;

/** Draws the same block models in the orbit viewer and the saved isometric PNG. */
public final class SchematicThumbnail {

    public static final int SIZE = 128;
    private static final float PITCH = 30;
    private static final float YAW = 225;

    private SchematicThumbnail() {}

    /** The PNG bytes, or null when the clipboard is too large to model or framebuffers are unavailable. */
    public static byte[] render(BlockClipboard clipboard) {
        if (clipboard.cells.isEmpty() || clipboard.cells.size() > WorldViewport.MAX_MODELED_CLIPBOARD_CELLS
            || !OpenGlHelper.isFramebufferEnabled()) return null;
        PlacementPreview preview = new PlacementPreview(clipboard);
        Framebuffer target = new Framebuffer(SIZE, SIZE, true);
        int drawBuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readBuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            target.bindFramebuffer(false);
            GL11.glViewport(0, 0, SIZE, SIZE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClearDepth(1);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

            draw(preview, YAW, PITCH, 1, 1);
            GL11.glReadPixels(0, 0, SIZE, SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        } catch (RuntimeException | LinkageError exception) {
            Forma.LOG.warn("Could not render a schematic thumbnail", exception);
            return null;
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawBuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readBuffer);
            GL11.glPopAttrib();
            target.deleteFramebuffer();
            preview.close();
        }
        return png(pixels);
    }

    /** Owns one display list while the library review is open. The widget clip confines depth clears to its pane. */
    public static final class Viewer implements AutoCloseable {

        private PlacementPreview model;
        private BlockClipboard failed;

        public boolean render(BlockClipboard clipboard, Rect pixels, float yaw, float pitch, float zoom) {
            if (model != null && model.clipboard != clipboard) close();
            if (clipboard == failed || clipboard.cells.isEmpty()
                || clipboard.cells.size() > WorldViewport.MAX_MODELED_CLIPBOARD_CELLS
                || pixels.width <= 0
                || pixels.height <= 0) return false;
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPushMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPushMatrix();
            try {
                if (model == null) model = new PlacementPreview(clipboard);
                GL11.glViewport(pixels.x, pixels.y, pixels.width, pixels.height);
                GL11.glDepthMask(true);
                GL11.glClearDepth(1);
                GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
                draw(model, yaw, pitch, zoom, (double) pixels.width / pixels.height);
                return true;
            } catch (RuntimeException | LinkageError failure) {
                close();
                failed = clipboard;
                Forma.LOG.warn("Could not preview schematic", failure);
                return false;
            } finally {
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                GL11.glPopMatrix();
                GL11.glPopAttrib();
            }
        }

        @Override
        public void close() {
            if (model != null) model.close();
            model = null;
            failed = null;
        }
    }

    private static void draw(PlacementPreview preview, float yaw, float pitch, float zoom, double aspect) {
        BlockPos extent = preview.clipboard.extent;
        double radius = Math.sqrt(sq(extent.x + 1) + sq(extent.y + 1) + sq(extent.z + 1)) / 2;
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        double x = radius * Math.max(1, aspect) / zoom;
        double y = radius * Math.max(1, 1 / aspect) / zoom;
        GL11.glOrtho(-x, x, -y, y, -radius - 1, radius + 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glRotatef(pitch, 1, 0, 0);
        GL11.glRotatef(yaw, 0, 1, 0);
        GL11.glTranslated(-(extent.x + 1) / 2.0, -(extent.y + 1) / 2.0, -(extent.z + 1) / 2.0);

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        preview.draw();
        drawOutlines(preview);
    }

    /** Blocks the preview cannot model, such as GregTech machines, as cubes in their map color. */
    private static void drawOutlines(PlacementPreview preview) {
        Map<Integer, Set<BlockPos>> cubes = new HashMap<>();
        for (BlockPos offset : preview.outlines) {
            int color = preview.mapColor(offset);
            if (color >= 0) cubes.computeIfAbsent(color, c -> new HashSet<>())
                .add(offset);
        }
        if (cubes.isEmpty()) return;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        cubes.forEach((color, cells) -> WorldViewport.shadeCells(mesh, cells, color, 1));
        mesh.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static byte[] png(ByteBuffer pixels) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int at = ((SIZE - 1 - y) * SIZE + x) * 4;
                int argb = (pixels.get(at + 3) & 255) << 24 | (pixels.get(at) & 255) << 16
                    | (pixels.get(at + 1) & 255) << 8
                    | pixels.get(at + 2) & 255;
                image.setRGB(x, y, argb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException exception) {
            return null;
        }
        return out.toByteArray();
    }

    private static double sq(double value) {
        return value * value;
    }
}
