package com.worive.forma.client.render;

/** Chooses a real texel close to the visible face's mean, so patterned blocks keep a color from their palette. */
final class FaceColor {

    private FaceColor() {}

    static int sample(int[] pixels, int tint, int fallback) {
        long red = 0, green = 0, blue = 0;
        int count = 0;
        for (int pixel : pixels) {
            if ((pixel >>> 24) < 128) continue;
            red += pixel >> 16 & 255;
            green += pixel >> 8 & 255;
            blue += pixel & 255;
            count++;
        }
        if (count == 0) return fallback;
        int r = (int) (red / count), g = (int) (green / count), b = (int) (blue / count);
        int nearest = 0, best = Integer.MAX_VALUE;
        for (int pixel : pixels) {
            if ((pixel >>> 24) < 128) continue;
            int dr = (pixel >> 16 & 255) - r, dg = (pixel >> 8 & 255) - g, db = (pixel & 255) - b;
            int distance = dr * dr + dg * dg + db * db;
            if (distance < best) {
                nearest = pixel;
                best = distance;
            }
        }
        return 0xFF000000 | (nearest >> 16 & 255) * (tint >> 16 & 255) / 255 << 16
            | (nearest >> 8 & 255) * (tint >> 8 & 255) / 255 << 8
            | (nearest & 255) * (tint & 255) / 255;
    }
}
