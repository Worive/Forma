package com.worive.forma.client.ui.widget;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;

public enum Icon {

    BOX("select", 20),
    BRUSH("brush", 20),
    SMOOTH("smooth", 20),
    POLYGON("polygon", 20),
    WAND("wand", 20),
    FLOOD("flood", 20),
    SURFACE("surface-liquids", 20),
    VEGETATION("vegetation", 20),
    LIGHTING("lighting", 20),
    BIOME("biome", 20),
    CLIPBOARD("clipboard", 20),
    SHAPE_SELECT(new int[] { 2, 6, 2, 3, 5, 3 }, new int[] { 8, 3, 10, 3 }, new int[] { 12, 3, 14, 3, 14, 6 },
        new int[] { 14, 9, 14, 13, 11, 13 }, new int[] { 8, 13, 6, 13 }, new int[] { 4, 13, 2, 13, 2, 9 },
        new int[] { 6, 8, 8, 6, 10, 8, 8, 10, 6, 8 }),
    SHAPE("shape", 20),
    ELLIPSOID(new int[] { 1, 8, 2, 5, 5, 3, 8, 2, 11, 3, 14, 5, 15, 8, 14, 11, 11, 13, 8, 14, 5, 13, 2, 11, 1, 8 },
        new int[] { 1, 8, 4, 10, 8, 11, 12, 10, 15, 8 }, new int[] { 8, 2, 6, 4, 5, 8, 6, 12, 8, 14 }),
    CYLINDER(new int[] { 2, 4, 4, 2, 8, 1, 12, 2, 14, 4, 12, 6, 8, 7, 4, 6, 2, 4 },
        new int[] { 2, 4, 2, 12, 4, 14, 8, 15, 12, 14, 14, 12, 14, 4 }),
    PYRAMID(new int[] { 8, 1, 1, 11, 8, 15, 15, 11, 8, 1 }, new int[] { 8, 1, 8, 15 }),
    ARCH(new int[] { 2, 14, 2, 8, 3, 5, 5, 3, 8, 2, 11, 3, 13, 5, 14, 8, 14, 14 },
        new int[] { 5, 14, 5, 8, 6, 6, 8, 5, 10, 6, 11, 8, 11, 14 }),
    ARCADE(new int[] { 1, 14, 1, 7, 2, 5, 4, 4, 6, 4, 8, 7, 10, 4, 12, 4, 14, 5, 15, 7, 15, 14 },
        new int[] { 8, 7, 8, 14 }),
    GABLE(new int[] { 1, 12, 8, 4, 15, 12 }),
    HIP(new int[] { 1, 12, 5, 4, 11, 4, 15, 12, 1, 12 }, new int[] { 5, 4, 8, 12, 11, 4 }),
    BARREL(new int[] { 1, 12, 2, 8, 4, 5, 8, 4, 12, 5, 14, 8, 15, 12 }),
    SHED(new int[] { 1, 12, 15, 4 }, new int[] { 14, 5, 14, 12 }),
    RECTANGLE(new int[] { 1, 8, 8, 4, 15, 8, 8, 12, 1, 8 }),
    ELLIPSE(new int[] { 1, 8, 3, 5, 8, 4, 13, 5, 15, 8, 13, 11, 8, 12, 3, 11, 1, 8 }),
    RECOLOR(new int[] { 2, 2, 6, 2, 6, 14, 2, 14, 2, 2 }, new int[] { 6, 7, 10, 3, 13, 6, 6, 13 },
        new int[] { 10, 9, 14, 9, 14, 14, 6, 14 }),
    FILL("fill", 20),
    TRANSFORM("move", 20),
    STACK("stack", 20),
    WALLS("walls", 20),
    HOLLOW("hollow", 20),
    ERASE("erase", 20),
    SCULPT("terrain", 20),
    GENERATE("generate", 20),
    UNDO(new int[] { 5, 2, 1, 6, 5, 10 }, new int[] { 1, 6, 10, 6, 13, 7, 15, 10, 13, 13, 9, 14, 6, 14 }),
    REDO(new int[] { 11, 2, 15, 6, 11, 10 }, new int[] { 15, 6, 6, 6, 3, 7, 1, 10, 3, 13, 7, 14, 10, 14 }),
    FRAME(new int[] { 8, 0, 8, 5 }, new int[] { 8, 11, 8, 16 }, new int[] { 0, 8, 5, 8 }, new int[] { 11, 8, 16, 8 },
        new int[] { 8, 2, 12, 4, 14, 8, 12, 12, 8, 14, 4, 12, 2, 8, 4, 4, 8, 2 }),
    CUBE(new int[] { 8, 0, 15, 4, 15, 12, 8, 16, 1, 12, 1, 4, 8, 0 }, new int[] { 1, 4, 8, 8, 15, 4 },
        new int[] { 8, 8, 8, 16 }),
    COPY(new int[] { 4, 4, 14, 4, 14, 15, 4, 15, 4, 4 }, new int[] { 1, 11, 1, 1, 11, 1 }),
    STAR(new int[] { 8, 1, 10, 5, 15, 6, 12, 10, 13, 15, 8, 12, 3, 15, 4, 10, 1, 6, 6, 5, 8, 1 }),
    STAR_FILLED("star-filled", 16),
    KEYS(new int[] { 1, 3, 15, 3, 15, 13, 1, 13, 1, 3 }, new int[] { 4, 6, 5, 6 }, new int[] { 8, 6, 9, 6 },
        new int[] { 11, 6, 12, 6 }, new int[] { 4, 10, 12, 10 }),
    RIGHT_PANEL(new int[] { 1, 2, 15, 2, 15, 14, 1, 14, 1, 2 }, new int[] { 10, 2, 10, 14 }),
    WEATHER(new int[] { 8, 0, 8, 2 }, new int[] { 8, 14, 8, 16 }, new int[] { 0, 8, 2, 8 }, new int[] { 14, 8, 16, 8 },
        new int[] { 2, 2, 4, 4 }, new int[] { 12, 12, 14, 14 }, new int[] { 2, 14, 4, 12 }, new int[] { 12, 4, 14, 2 },
        new int[] { 8, 4, 11, 5, 12, 8, 11, 11, 8, 12, 5, 11, 4, 8, 5, 5, 8, 4 }),
    SAMPLE(new int[] { 3, 10, 11, 2, 14, 2, 14, 5, 6, 13, 2, 14, 3, 10 }, new int[] { 8, 4, 12, 8 }),
    CLEAR(new int[] { 1, 5, 1, 1, 5, 1 }, new int[] { 11, 1, 15, 1, 15, 5 }, new int[] { 1, 11, 1, 15, 5, 15 },
        new int[] { 11, 15, 15, 15, 15, 11 }, new int[] { 6, 6, 10, 10 }, new int[] { 6, 10, 10, 6 }),
    CATALOG(new int[] { 2, 2, 6, 2, 6, 6, 2, 6, 2, 2 }, new int[] { 10, 2, 14, 2, 14, 6, 10, 6, 10, 2 },
        new int[] { 2, 10, 6, 10, 6, 14, 2, 14, 2, 10 }, new int[] { 10, 10, 14, 10, 14, 14, 10, 14, 10, 10 }),
    CAMERA(new int[] { 1, 5, 5, 5, 6, 3, 11, 3, 12, 5, 15, 5, 15, 14, 1, 14, 1, 5 },
        new int[] { 7, 7, 10, 7, 11, 9, 10, 12, 7, 12, 5, 9, 7, 7 }),
    STOP(new int[] { 4, 4, 12, 4, 12, 12, 4, 12, 4, 4 }),
    BLOCKED(new int[] { 8, 1, 15, 14, 1, 14, 8, 1 }, new int[] { 8, 5, 8, 9 }, new int[] { 8, 11, 8, 12 }),
    CHECK(new int[] { 3, 8, 6, 11, 13, 4 }),
    CHEVRON("expand", 12),
    DISCLOSE(new int[] { 6, 4, 10, 8, 6, 12 }),
    PREVIOUS(new int[] { 10, 4, 6, 8, 10, 12 }),
    STEP(new int[] { 1, 5, 15, 5, 15, 12, 1, 12, 1, 5 }, new int[] { 5, 5, 5, 9 }, new int[] { 8, 5, 8, 7 },
        new int[] { 11, 5, 11, 9 }),
    THROUGH(new int[] { 8, 1, 8, 5 }, new int[] { 8, 11, 8, 15 }, new int[] { 1, 8, 15, 8 },
        new int[] { 11, 4, 15, 8, 11, 12 }),
    UP(new int[] { 2, 8, 8, 2, 14, 8 }, new int[] { 8, 2, 8, 15 }),
    DOWN(new int[] { 2, 8, 8, 14, 14, 8 }, new int[] { 8, 1, 8, 14 }),
    CEILING(new int[] { 1, 1, 15, 1 }, new int[] { 3, 10, 8, 5, 13, 10 }, new int[] { 8, 5, 8, 15 }),
    UNSTUCK(new int[] { 8, 2, 2, 2, 2, 14, 8, 14 }, new int[] { 6, 8, 15, 8 }, new int[] { 11, 4, 15, 8, 11, 12 }),
    CLOCK(new int[] { 8, 1, 13, 3, 15, 8, 13, 13, 8, 15, 3, 13, 1, 8, 3, 3, 8, 1 }, new int[] { 8, 4, 8, 8, 11, 10 }),
    SETTINGS(new int[] { 1, 3, 15, 3 }, new int[] { 1, 8, 15, 8 }, new int[] { 1, 13, 15, 13 },
        new int[] { 5, 1, 5, 5 }, new int[] { 11, 6, 11, 10 }, new int[] { 6, 11, 6, 15 }),
    RAIN(new int[] { 3, 9, 1, 7, 2, 4, 5, 4, 7, 1, 11, 1, 13, 4, 15, 5, 15, 8, 12, 9, 3, 9 },
        new int[] { 5, 11, 3, 15 }, new int[] { 9, 11, 7, 15 }, new int[] { 13, 11, 11, 15 }),
    STORM(new int[] { 3, 9, 1, 7, 2, 4, 5, 4, 7, 1, 11, 1, 13, 4, 15, 5, 15, 8, 12, 9, 3, 9 },
        new int[] { 8, 9, 6, 12, 10, 12, 8, 16 }),
    PREVIEW(new int[] { 8, 3, 13, 8, 8, 13, 3, 8, 8, 3 }),
    SEARCH(new int[] { 1, 5, 3, 2, 7, 1, 10, 3, 11, 7, 9, 10, 5, 11, 2, 9, 1, 5 }, new int[] { 9, 10, 14, 15 }),
    CLOSE(new int[] { 4, 4, 12, 12 }, new int[] { 12, 4, 4, 12 });

    private final int[][] paths;
    private final String asset;
    private final int size;

    Icon(int[]... paths) {
        this.paths = paths;
        asset = null;
        size = 16;
    }

    Icon(String asset, int size) {
        this.asset = asset;
        this.size = size;
        paths = null;
    }

    public int size() {
        return size;
    }

    public void draw(Paint paint, int x, int y, int color) {
        draw(paint, x, y, size, color);
    }

    public void draw(Paint paint, int x, int y, int size, int color) {
        Rect bounds = new Rect(x, y, size, size);
        if (asset == null) paint.icon(paths, bounds, color);
        else paint.icon(asset, bounds, color);
    }
}
