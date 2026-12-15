package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.widget.Theme;

/** The illustration is optional. Keep the guidance readable in short windows. */
enum EmptyList {

    VIEWS("views", "No views yet", "Aim the camera and choose Save camera."),
    SCHEMATICS("schematics", "No schematics yet", "Save the clipboard or add .schematic or .schem files.");

    private final Paint.PixelArt art;
    private final String title;
    private final String hint;

    EmptyList(String asset, String title, String hint) {
        art = new Paint.PixelArt("empty/" + asset);
        this.title = title;
        this.hint = hint;
    }

    void draw(Paint paint, Rect area) {
        int width = area.width - 20;
        List<String> lines = Paint.wrap(hint, width, 2, paint::smallWidth);
        int height = 24 + lines.size() * 18;
        boolean illustrate = width >= 200 && area.height >= height + 128;
        int y = area.y + Math.max(0, (area.height - height - (illustrate ? 88 : 0)) / 2);
        if (illustrate) {
            paint.image(art, new Rect(area.x + area.width / 2 - 64, y, 128, 72));
            y += 88;
        }
        paint.label(title, new Rect(area.x + 10, y, width, 22), Theme.TEXT, Face.TITLE, Align.CENTER);
        y += 24;
        for (String line : lines) {
            paint.label(line, new Rect(area.x + 10, y, width, 18), Theme.MUTED, Face.SMALL, Align.CENTER);
            y += 18;
        }
    }
}
