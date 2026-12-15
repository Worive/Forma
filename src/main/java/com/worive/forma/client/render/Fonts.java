package com.worive.forma.client.render;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.text.AttributedString;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.renderer.texture.DynamicTexture;

import com.worive.forma.client.ui.core.Paint.Face;

final class Fonts implements AutoCloseable {

    private static final int BASELINE = 14;
    private static final int LIMIT = 512;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    static final class Label {

        final int width;
        final int left;
        final int top;
        final double advance;
        final double lineCenterY;
        private final int right;
        private final int bottom;
        private final TextLayout layout;
        private DynamicTexture texture;
        int pixelsWide;
        int pixelsHigh;

        Label(String text, Font font) {
            layout = text.isEmpty() ? null : layout(text, font);
            Rectangle2D ink = layout == null ? new Rectangle2D.Double() : layout.getBounds();
            advance = layout == null ? 0 : layout.getAdvance();
            lineCenterY = layout == null ? BASELINE : BASELINE + (layout.getDescent() - layout.getAscent()) / 2.0;
            width = (int) Math.ceil(Math.max(advance, ink.getMaxX()));
            left = (int) Math.floor(Math.min(0, ink.getMinX())) - 1;
            top = (int) Math.floor(Math.min(0, BASELINE + ink.getMinY())) - 1;
            right = width + 1;
            bottom = (int) Math.ceil(Math.max(BASELINE, BASELINE + ink.getMaxY())) + 1;
        }

        private static TextLayout layout(String text, Font font) {
            if (font.canDisplayUpTo(text) < 0) return new TextLayout(text, font, CONTEXT);
            AttributedString runs = new AttributedString(text);
            runs.addAttribute(TextAttribute.FONT, font);
            Font fallback = new Font(Font.DIALOG, font.getStyle(), font.getSize()).deriveFont(font.getSize2D());
            for (int i = 0; i < text.length();) {
                int codePoint = text.codePointAt(i);
                int next = i + Character.charCount(codePoint);
                if (!font.canDisplay(codePoint)) runs.addAttribute(TextAttribute.FONT, fallback, i, next);
                i = next;
            }
            return new TextLayout(runs.getIterator(), CONTEXT);
        }

        DynamicTexture texture(double scaleX, double scaleY) {
            if (texture == null) {
                pixelsWide = (int) Math.ceil((right - left) * scaleX);
                pixelsHigh = (int) Math.ceil((bottom - top) * scaleY);
                BufferedImage image = new BufferedImage(pixelsWide, pixelsHigh, BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = image.createGraphics();
                try {
                    graphics.scale(scaleX, scaleY);
                    graphics.setColor(Color.WHITE);
                    graphics
                        .setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    graphics.setRenderingHint(
                        RenderingHints.KEY_FRACTIONALMETRICS,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                    layout.draw(graphics, -left, BASELINE - top);
                } finally {
                    graphics.dispose();
                }
                texture = MinecraftPaint.coverageTexture(image);
            }
            return texture;
        }

        void release() {
            if (texture != null) {
                texture.deleteGlTexture();
                texture = null;
            }
        }
    }

    private final Font body = font("Inter-Regular.ttf").deriveFont(13f);
    private final Font small = body.deriveFont(12f);
    private final Font title = font("Inter-Medium.ttf").deriveFont(13f);
    private final Font brand = font("Inter-Bold.ttf").deriveFont(14f)
        .deriveFont(Collections.singletonMap(TextAttribute.TRACKING, 0.045f));
    private final Font toolTitle = title.deriveFont(16f);
    private final Font dialogTitle = title.deriveFont(15f);
    private final Font mono = font("JetBrainsMono-Medium.ttf").deriveFont(12f);
    private final Font keycap = mono.deriveFont(11f);
    private final Map<String, Label> labels = new LinkedHashMap<String, Label>(128, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Label> entry) {
            if (size() <= LIMIT) return false;
            entry.getValue()
                .release();
            return true;
        }
    };

    private static Font font(String file) {
        try (InputStream input = Fonts.class.getResourceAsStream("/assets/forma/fonts/" + file)) {
            if (input == null) throw new IllegalStateException("Missing Forma font " + file);
            return Font.createFont(Font.TRUETYPE_FONT, input);
        } catch (IOException | FontFormatException exception) {
            throw new IllegalStateException("Unable to load Forma font " + file, exception);
        }
    }

    Label label(String text, Face face) {
        return labels.computeIfAbsent(face.name() + ':' + text, key -> new Label(text, switch (face) {
            case BODY -> body;
            case TITLE -> title;
            case TOOL_TITLE -> toolTitle;
            case DIALOG_TITLE -> dialogTitle;
            case SMALL -> small;
            case MONO -> mono;
            case BRAND -> brand;
            case KEYCAP -> keycap;
        }));
    }

    void releaseTextures() {
        labels.values()
            .forEach(Label::release);
    }

    @Override
    public void close() {
        releaseTextures();
        labels.clear();
    }
}
