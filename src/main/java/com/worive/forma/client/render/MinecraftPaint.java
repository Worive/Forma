package com.worive.forma.client.render;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.worive.forma.client.render.BlockCatalog.Icon;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;

public final class MinecraftPaint implements Paint, AutoCloseable {

    private final Fonts fonts = new Fonts();
    private final PaletteIcons icons;
    private final Map<Icon, Integer> materialColors = new IdentityHashMap<>();
    private final Map<String, DynamicTexture> artwork = new HashMap<>();
    private final Map<PixelArt, DynamicTexture> pixelArt = new HashMap<>();
    private final Map<int[][], DynamicTexture> toolIcons = new IdentityHashMap<>();
    private final Map<CornerSize, DynamicTexture> corners = new HashMap<>();
    private final ThumbnailCache<DynamicTexture> pictures = new ThumbnailCache<>(128, DynamicTexture::deleteGlTexture);
    private final Deque<Rect> clips = new ArrayDeque<>();
    private ScreenMetrics screen;
    private Framebuffer antialiasLayer;
    private int maxTextureSize;
    private boolean drawingAntialiasLayer;
    private double textScaleX;
    private double textScaleY;

    public MinecraftPaint(Minecraft mc) {
        icons = new PaletteIcons(mc);
    }

    public void tick() {
        icons.tick();
    }

    public void begin(ScreenMetrics metrics) {
        screen = metrics;
        double scaleX = (double) metrics.pixelsWide / metrics.width;
        double scaleY = (double) metrics.pixelsHigh / metrics.height;
        if (scaleX != textScaleX || scaleY != textScaleY) {
            fonts.releaseTextures();
            textScaleX = scaleX;
            textScaleY = scaleY;
        }
        icons.beginFrame();
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LINE_BIT
                | GL11.GL_SCISSOR_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_LIGHTING_BIT);
        GL11.glViewport(0, 0, screen.pixelsWide, screen.pixelsHigh);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, screen.width, screen.height, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslatef(0, 0, -2000);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        flat();
        pushClip(new Rect(0, 0, screen.width, screen.height));
    }

    private static void flat() {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }

    public void end() {
        clips.clear();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopAttrib();
    }

    @Override
    public void pushClip(Rect bounds) {
        Rect clip = clips.isEmpty() ? bounds
            : clips.peek()
                .intersect(bounds);
        clips.push(clip);
        scissor(clip);
    }

    @Override
    public void popClip() {
        clips.pop();
        scissor(clips.peek());
    }

    private void scissor(Rect clip) {
        Rect pixels = screen.framebuffer(clip);
        GL11.glScissor(pixels.x, pixels.y, pixels.width, pixels.height);
    }

    @Override
    public void fill(Rect bounds, int argb) {
        if (bounds.width <= 0 || bounds.height <= 0) return;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        color(argb);
        quad(bounds);
    }

    @Override
    public void roundedFill(Rect bounds, int radius, int argb) {
        rounded(bounds, radius, argb, false);
    }

    @Override
    public void roundedStroke(Rect bounds, int radius, int argb) {
        rounded(bounds, radius, argb, true);
    }

    private void rounded(Rect bounds, int radius, int argb, boolean outline) {
        if (bounds.width <= 0 || bounds.height <= 0) return;
        Rect pixels = screen.framebuffer(bounds);
        double unitsX = (double) screen.width / screen.pixelsWide;
        double unitsY = (double) screen.height / screen.pixelsHigh;
        int corner = Math.min(radius, Math.min(bounds.width, bounds.height) / 2);
        int cornerX = Math.min((int) Math.round(corner / unitsX), pixels.width / 2);
        int cornerY = Math.min((int) Math.round(corner / unitsY), pixels.height / 2);
        if (cornerX <= 0 || cornerY <= 0) {
            if (outline) border(bounds, argb);
            else fill(bounds, argb);
            return;
        }
        int left = pixels.x;
        int right = pixels.right();
        int top = screen.pixelsHigh - pixels.bottom();
        int bottom = top + pixels.height;
        int edgeX = outline ? Math.max(1, (int) Math.round(1 / unitsX)) : 0;
        int edgeY = outline ? Math.max(1, (int) Math.round(1 / unitsY)) : 0;
        DynamicTexture mask = corners
            .computeIfAbsent(new CornerSize(cornerX, cornerY, edgeX, edgeY), MinecraftPaint::rasterizeCorner);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glPushMatrix();
        GL11.glScaled(unitsX, unitsY, 1);
        GL11.glBegin(GL11.GL_QUADS);
        color(argb);
        if (outline) {
            solidQuad(left, top + cornerY, left + edgeX, bottom - cornerY);
            solidQuad(right - edgeX, top + cornerY, right, bottom - cornerY);
            solidQuad(left + cornerX, top, right - cornerX, top + edgeY);
            solidQuad(left + cornerX, bottom - edgeY, right - cornerX, bottom);
        } else {
            solidQuad(left, top + cornerY, right, bottom - cornerY);
            solidQuad(left + cornerX, top, right - cornerX, top + cornerY);
            solidQuad(left + cornerX, bottom - cornerY, right - cornerX, bottom);
        }
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, mask.getGlTextureId());
        GL11.glBegin(GL11.GL_QUADS);
        texturedQuad(left, top, left + cornerX, top + cornerY);
        texturedQuad(right, top, right - cornerX, top + cornerY);
        texturedQuad(left, bottom, left + cornerX, bottom - cornerY);
        texturedQuad(right, bottom, right - cornerX, bottom - cornerY);
        GL11.glEnd();
        GL11.glPopMatrix();
    }

    private record CornerSize(int width, int height, int edgeX, int edgeY) {}

    private static DynamicTexture rasterizeCorner(CornerSize size) {
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size.height; y++) {
            double dy = size.height - y - 0.5;
            for (int x = 0; x < size.width; x++) {
                double dx = size.width - x - 0.5;
                double coverage = cornerCoverage(dx, dy, size.width, size.height);
                if (size.edgeX > 0)
                    coverage -= cornerCoverage(dx, dy, size.width - size.edgeX, size.height - size.edgeY);
                int alpha = (int) Math.round(255 * Math.max(0, coverage));
                image.setRGB(x, y, alpha << 24);
            }
        }
        return coverageTexture(image);
    }

    private static double cornerCoverage(double dx, double dy, int width, int height) {
        if (width <= 0 || height <= 0) return 0;
        double distance = Math.hypot(dx / width, dy / height);
        return Math.max(0, Math.min((1 - distance) * Math.min(width, height) + 0.5, 1));
    }

    @Override
    public void text(String text, int x, int y, int argb, boolean strong) {
        if (text.isEmpty()) return;
        drawLabel(fonts.label(text, strong ? Face.TITLE : Face.BODY), x, y, argb);
    }

    @Override
    public void smallText(String text, int x, int y, int argb) {
        if (text.isEmpty()) return;
        drawLabel(fonts.label(text, Face.SMALL), x, y - 2, argb);
    }

    @Override
    public int smallWidth(String text) {
        return measure(text, Face.SMALL);
    }

    @Override
    public void monoText(String text, int x, int y, int argb) {
        if (text.isEmpty()) return;
        drawLabel(fonts.label(text, Face.MONO), x, y - 2, argb);
    }

    @Override
    public int monoWidth(String text) {
        return measure(text, Face.MONO);
    }

    @Override
    public int measure(String value, Face face) {
        return value.isEmpty() ? 0 : fonts.label(value, face).width;
    }

    @Override
    public void drawLabelIn(String value, Rect bounds, int argb, Face face, Align align) {
        if (value.isEmpty()) return;
        Fonts.Label label = fonts.label(value, face);
        double x = switch (align) {
            case LEFT -> bounds.x;
            case CENTER -> bounds.x + (bounds.width - label.advance) / 2.0;
            case RIGHT -> bounds.right() - label.advance;
        };
        drawLabel(label, x, bounds.y + bounds.height / 2.0 - label.lineCenterY, argb);
    }

    private void drawLabel(Fonts.Label label, double x, double y, int argb) {
        int left = (int) Math.round((x + label.left) * textScaleX);
        int top = (int) Math.round((y + label.top) * textScaleY);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(
            GL11.GL_TEXTURE_2D,
            label.texture(textScaleX, textScaleY)
                .getGlTextureId());
        color(argb);
        // Draw the grayscale glyph texture one-to-one on framebuffer pixels at every UI scale.
        GL11.glPushMatrix();
        GL11.glScaled(1 / textScaleX, 1 / textScaleY, 1);
        quad(new Rect(left, top, label.pixelsWide, label.pixelsHigh));
        GL11.glPopMatrix();
    }

    @Override
    public int width(String text, boolean strong) {
        return measure(text, strong ? Face.TITLE : Face.BODY);
    }

    @Override
    public int materialColor(Object handle) {
        if (!(handle instanceof Icon icon)) return Paint.super.materialColor(handle);
        return materialColors.computeIfAbsent(icon, this::sampleColor);
    }

    private int sampleColor(Icon icon) {
        int fallback = Paint.super.materialColor(icon);
        try {
            fallback = 0xFF000000 | icon.block.getMapColor(icon.metadata).colorValue;
            IIcon face = icon.block.getIcon(1, icon.metadata);
            int tint = icon.block.getRenderColor(icon.metadata);
            if (face instanceof TextureAtlasSprite sprite && sprite.getFrameCount() > 0) {
                int[][] frame = sprite.getFrameTextureData(0);
                if (frame != null) return FaceColor.sample(frame[0], tint, fallback);
            }
            // Minecraft discards static sprite pixels after stitching. Read the active pack once per variant.
            ResourceLocation name = new ResourceLocation(face.getIconName());
            ResourceLocation file = new ResourceLocation(
                name.getResourceDomain(),
                "textures/blocks/" + name.getResourcePath() + ".png");
            try (InputStream stream = Minecraft.getMinecraft()
                .getResourceManager()
                .getResource(file)
                .getInputStream()) {
                BufferedImage image = ImageIO.read(stream);
                if (image != null) {
                    int width = image.getWidth();
                    int height = Math.min(width, image.getHeight());
                    return FaceColor.sample(image.getRGB(0, 0, width, height, null, 0, width), tint, fallback);
                }
            }
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            // Generated sprites and custom renderers may have no corresponding PNG.
        }
        return fallback;
    }

    @Override
    public void materialFace(Object handle, Rect bounds) {
        if (!(handle instanceof Icon icon)) {
            Paint.super.materialFace(handle, bounds);
            return;
        }
        float u, v, right, bottom;
        int tint;
        try {
            IIcon face = icon.block.getIcon(1, icon.metadata);
            u = face.getMinU();
            v = face.getMinV();
            right = face.getMaxU();
            bottom = face.getMaxV();
            tint = icon.block.getRenderColor(icon.metadata);
        } catch (RuntimeException | LinkageError unavailable) {
            Paint.super.materialFace(handle, bounds);
            return;
        }
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        color(0xFF000000 | tint);
        GL11.glBegin(GL11.GL_QUADS);
        texturedQuad(bounds.x, bounds.y, bounds.right(), bounds.bottom(), u, v, right, bottom);
        GL11.glEnd();
    }

    @Override
    public void image(Object handle, Rect bounds) {
        if (handle instanceof PixelArt art) {
            DynamicTexture texture = pixelArt.computeIfAbsent(art, key -> new DynamicTexture(loadPng(key.asset())));
            drawIcon(texture, bounds, 0xFFFFFFFF);
            return;
        }
        if (handle instanceof Path picture) {
            DynamicTexture texture = picture(picture);
            if (texture != null) drawIcon(texture, bounds, 0xFFFFFFFF);
            return;
        }
        if (!(handle instanceof Icon icon)) return;
        Rect clip = clips.peek()
            .intersect(bounds);
        if (clip.width > 0 && clip.height > 0) {
            if (icons.waiting(icon)) {
                int center = bounds.x + bounds.width / 2;
                for (int i = -1; i <= 1; i++)
                    fill(new Rect(center + i * 5 - 1, bounds.y + bounds.height / 2, 3, 3), 0xFF9198A2);
            } else icons.draw(icon, bounds, screen.framebuffer(clip));
        }
    }

    @Override
    public void icon(int[][] paths, Rect bounds, int argb) {
        drawIcon(toolIcons.computeIfAbsent(paths, MinecraftPaint::rasterizeIcon), bounds, argb);
    }

    @Override
    public void icon(String asset, Rect bounds, int argb) {
        drawIcon(artwork.computeIfAbsent(asset, MinecraftPaint::loadIcon), bounds, argb);
    }

    private static void drawIcon(DynamicTexture texture, Rect bounds, int argb) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
        color(argb);
        quad(bounds);
    }

    /** A PNG file as a texture, reloaded when the file changes; null when it cannot be read. */
    private DynamicTexture picture(Path file) {
        long modified = file.toFile()
            .lastModified();
        return pictures.get(file, modified, () -> {
            try {
                BufferedImage image = ImageIO.read(file.toFile());
                return image == null ? null : new DynamicTexture(image);
            } catch (IOException exception) {
                return null;
            }
        });
    }

    private static BufferedImage loadPng(String asset) {
        try (InputStream input = MinecraftPaint.class.getResourceAsStream("/assets/forma/icons/" + asset + ".png")) {
            if (input == null) throw new IOException("Missing image");
            BufferedImage source = ImageIO.read(input);
            if (source == null) throw new IOException("Invalid image");
            return source;
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to load Forma icon " + asset, exception);
        }
    }

    private static DynamicTexture loadIcon(String asset) {
        BufferedImage source = loadPng(asset);
        // The workspace mark carries its own colors. Tool icons use only the alpha channel.
        if ("revolve".equals(asset)) return filteredTexture(source);
        BufferedImage mask = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        mask.setRGB(
            0,
            0,
            mask.getWidth(),
            mask.getHeight(),
            source.getRGB(0, 0, mask.getWidth(), mask.getHeight(), null, 0, mask.getWidth()),
            0,
            mask.getWidth());
        return coverageTexture(mask);
    }

    private static DynamicTexture rasterizeIcon(int[][] paths) {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.scale(2, 2);
            graphics.translate(1, 1);
            graphics.scale(14.0 / 16, 14.0 / 16);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.setColor(Color.WHITE);
            Path2D path = new Path2D.Float();
            for (int[] points : paths) {
                path.moveTo(points[0], points[1]);
                for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
            }
            graphics.draw(path);
        } finally {
            graphics.dispose();
        }
        return coverageTexture(image);
    }

    static DynamicTexture coverageTexture(BufferedImage image) {
        // Linear filtering must interpolate coverage without darkening the tint at transparent texels.
        int[] pixels = ((DataBufferInt) image.getRaster()
            .getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) pixels[i] |= 0x00ffffff;
        return filteredTexture(image);
    }

    private static DynamicTexture filteredTexture(BufferedImage image) {
        DynamicTexture texture = new DynamicTexture(image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return texture;
    }

    public void antialias(Rect bounds, Runnable draw) {
        Rect pixels = screen.framebuffer(bounds.intersect(clips.peek()));
        if (pixels.width == 0 || pixels.height == 0) return;
        if (maxTextureSize == 0) maxTextureSize = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        int width = 2 * pixels.width;
        int height = 2 * pixels.height;
        if (!OpenGlHelper.isFramebufferEnabled() || width > maxTextureSize || height > maxTextureSize) {
            draw.run();
            return;
        }

        double unitsX = (double) screen.width / screen.pixelsWide;
        double unitsY = (double) screen.height / screen.pixelsHigh;
        double left = pixels.x * unitsX;
        double right = pixels.right() * unitsX;
        double top = (screen.pixelsHigh - pixels.bottom()) * unitsY;
        double bottom = (screen.pixelsHigh - pixels.y) * unitsY;
        int drawBuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readBuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glPushAttrib(
            GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT
                | GL11.GL_ENABLE_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            ensureAntialiasLayer(width, height);
            antialiasLayer.bindFramebuffer(false);
            GL11.glViewport(0, 0, width, height);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(0, 0, width, height);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glColorMask(true, true, true, true);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPushMatrix();
            GL11.glLoadIdentity();
            GL11.glOrtho(left, right, bottom, top, 1000, 3000);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            try {
                flat();
                // Store premultiplied RGB and accumulated alpha so neighboring samples resolve cleanly.
                OpenGlHelper.glBlendFunc(
                    GL11.GL_SRC_ALPHA,
                    GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE,
                    GL11.GL_ONE_MINUS_SRC_ALPHA);
                drawingAntialiasLayer = true;
                draw.run();
            } finally {
                drawingAntialiasLayer = false;
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawBuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readBuffer);
            GL11.glPopAttrib();
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        antialiasLayer.bindFramebufferTexture();
        GL11.glColor4f(1, 1, 1, 1);
        OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        double u = (double) width / antialiasLayer.framebufferTextureWidth;
        double v = (double) height / antialiasLayer.framebufferTextureHeight;
        // At exactly 2x, linear sampling averages the four samples for each destination pixel.
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2d(0, v);
        GL11.glVertex2d(left, top);
        GL11.glTexCoord2d(0, 0);
        GL11.glVertex2d(left, bottom);
        GL11.glTexCoord2d(u, 0);
        GL11.glVertex2d(right, bottom);
        GL11.glTexCoord2d(u, v);
        GL11.glVertex2d(right, top);
        GL11.glEnd();
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }

    private void ensureAntialiasLayer(int width, int height) {
        if (antialiasLayer != null && width <= antialiasLayer.framebufferTextureWidth
            && height <= antialiasLayer.framebufferTextureHeight) return;
        int targetWidth = Math.min(maxTextureSize, (width + 127) / 128 * 128);
        int targetHeight = Math.min(maxTextureSize, (height + 127) / 128 * 128);
        if (antialiasLayer == null) {
            antialiasLayer = new Framebuffer(targetWidth, targetHeight, false);
        } else {
            antialiasLayer.createBindFramebuffer(
                Math.max(targetWidth, antialiasLayer.framebufferTextureWidth),
                Math.max(targetHeight, antialiasLayer.framebufferTextureHeight));
        }
        antialiasLayer.setFramebufferFilter(GL11.GL_LINEAR);
    }

    @Override
    public void line(int x0, int y0, int x1, int y1, int argb) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        color(argb);
        if (drawingAntialiasLayer) {
            double unitsX = (double) screen.width / screen.pixelsWide;
            double unitsY = (double) screen.height / screen.pixelsHigh;
            double dx = (x1 - x0) / unitsX;
            double dy = (y1 - y0) / unitsY;
            double length = Math.hypot(dx, dy);
            if (length == 0) return;
            double sx = -dy * unitsX / (2 * length);
            double sy = dx * unitsY / (2 * length);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex2d(x0 + 0.5 + sx, y0 + 0.5 + sy);
            GL11.glVertex2d(x0 + 0.5 - sx, y0 + 0.5 - sy);
            GL11.glVertex2d(x1 + 0.5 - sx, y1 + 0.5 - sy);
            GL11.glVertex2d(x1 + 0.5 + sx, y1 + 0.5 + sy);
            GL11.glEnd();
            return;
        }
        GL11.glLineWidth(1);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex2d(x0 + 0.5, y0 + 0.5);
        GL11.glVertex2d(x1 + 0.5, y1 + 0.5);
        GL11.glEnd();
    }

    @Override
    public void triangle(int x0, int y0, int x1, int y1, int x2, int y2, int argb) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        color(argb);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex2d(x0 + 0.5, y0 + 0.5);
        GL11.glVertex2d(x1 + 0.5, y1 + 0.5);
        GL11.glVertex2d(x2 + 0.5, y2 + 0.5);
        GL11.glEnd();
    }

    private static void color(int argb) {
        GL11.glColor4ub((byte) (argb >> 16), (byte) (argb >> 8), (byte) argb, (byte) (argb >>> 24));
    }

    private static void solidQuad(int left, int top, int right, int bottom) {
        GL11.glVertex2i(left, top);
        GL11.glVertex2i(left, bottom);
        GL11.glVertex2i(right, bottom);
        GL11.glVertex2i(right, top);
    }

    private static void quad(Rect bounds) {
        GL11.glBegin(GL11.GL_QUADS);
        texturedQuad(bounds.x, bounds.y, bounds.right(), bounds.bottom());
        GL11.glEnd();
    }

    private static void texturedQuad(int left, int top, int right, int bottom) {
        texturedQuad(left, top, right, bottom, 0, 0, 1, 1);
    }

    private static void texturedQuad(int left, int top, int right, int bottom, float u, float v, float u1, float v1) {
        GL11.glTexCoord2f(u, v);
        GL11.glVertex2i(left, top);
        GL11.glTexCoord2f(u, v1);
        GL11.glVertex2i(left, bottom);
        GL11.glTexCoord2f(u1, v1);
        GL11.glVertex2i(right, bottom);
        GL11.glTexCoord2f(u1, v);
        GL11.glVertex2i(right, top);
    }

    @Override
    public void close() {
        if (antialiasLayer != null) {
            antialiasLayer.deleteFramebuffer();
            antialiasLayer = null;
        }
        fonts.close();
        icons.close();
        materialColors.clear();
        artwork.values()
            .forEach(DynamicTexture::deleteGlTexture);
        artwork.clear();
        pixelArt.values()
            .forEach(DynamicTexture::deleteGlTexture);
        pixelArt.clear();
        toolIcons.values()
            .forEach(DynamicTexture::deleteGlTexture);
        toolIcons.clear();
        corners.values()
            .forEach(DynamicTexture::deleteGlTexture);
        corners.clear();
        pictures.clear();
    }
}
