package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.MaterialColors;
import com.worive.forma.client.editor.MaterialColors.Sample;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** Shared HSB controls and nine selectable shades for both block browsers. */
final class ColorControls {

    private static final String[] CHANNELS = { "Hue", "Sat", "Bright" };
    private final NumberSlider[] sliders = new NumberSlider[3];
    private final int[] levels = new int[3];
    private final Button[] ramp = new Button[9];
    private final int[] shades = new int[9];
    private Sample source;
    private int step = 8;
    private boolean valid;

    ColorControls(Widget owner, TextField color, Runnable refresh) {
        for (int i = 0; i < 3; i++) {
            int channel = i;
            NumberSlider slider = sliders[i] = owner
                .add(new NumberSlider(0, i == 0 ? 360 : 100, () -> levels[channel], value -> {
                    levels[channel] = value;
                    color.set(ColorMath.hex(rgb(-1, 0)));
                    step = source != null && source.rgb() == rgb(-1, 0) ? 4 : 8;
                    refresh.run();
                }, true));
            slider.rail = (p, x, y, w, filled, tint) -> {
                for (int j = 0; j < w; j += 3)
                    p.fill(new Rect(x + j, y - 6, Math.min(3, w - j), 12), 0xff000000 | rgb(channel, (float) j / w));
                p.border(new Rect(x + filled - 5, y - 8, 11, 16), Theme.WELL);
                p.border(new Rect(x + filled - 4, y - 7, 9, 14), Theme.TEXT);
            };
            slider.help = i == 0 ? "Hue" : i == 1 ? "Saturation" : "Brightness";
        }
        for (int i = 0; i < ramp.length; i++) {
            int index = i;
            ramp[i] = owner.add(new Button("", null, () -> {
                step = index;
                refresh.run();
            }) {

                @Override
                protected void draw(Paint paint, Input in) {
                    paint.fill(bounds, 0xff000000 | shades[index]);
                    if (step == index || in.hovered(this) || in.focusVisible(this)) {
                        paint.border(bounds, Theme.WELL);
                        paint.border(
                            new Rect(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2),
                            Theme.TEXT);
                    }
                }
            });
        }
    }

    private int rgb(int channel, float position) {
        float h = channel == 0 ? position : levels[0] / 360f;
        float s = channel == 1 ? position : levels[1] / 100f;
        float b = channel == 2 ? position : levels[2] / 100f;
        return ColorMath.hsb(h, channel == 0 ? 1 : s, channel == 0 ? 1 : b);
    }

    void read(TextField color, Sample source) {
        step = 8;
        Integer rgb = MaterialColors.parse(color.value());
        if (rgb != null) {
            if (source != null && rgb == source.rgb()) step = 4;
            float[] hsb = ColorMath.toHsb(rgb, levels[0] / 360f);
            for (int i = 0; i < 3; i++) levels[i] = Math.round(hsb[i] * (i == 0 ? 360 : 100));
        }
    }

    int match(Sample source, Integer target) {
        this.source = source;
        valid = target != null;
        if (!valid) return 0;
        boolean tonal = source != null && target == source.rgb();
        for (int i = 0; i < 9; i++) {
            shades[i] = source == null ? target
                : tonal
                    ? (i < 4 ? MaterialColors.shade(0, target, i * 2)
                        : MaterialColors.shade(target, 0xffffff, (i - 4) * 2))
                    : MaterialColors.shade(source.rgb(), target, i);
            ramp[i].help = "Match " + ColorMath.hex(shades[i]) + (tonal ? " · Dark to light" : " · Source to target");
        }
        return shades[step];
    }

    int[] shades() {
        return shades.clone();
    }

    int layout(int x, int y, int w, boolean compact) {
        for (NumberSlider slider : sliders) {
            slider.layout(new Rect(x + 40, y, w - 40, 25), !compact);
            if (!compact) y += 29;
        }
        boolean gradient = !compact && source != null && valid;
        for (int i = 0; i < 9; i++) {
            int u = w * i / 9;
            ramp[i].bounds = new Rect(x + u, y + 3, w * (i + 1) / 9 - u - 1, 21);
            ramp[i].visible = gradient;
        }
        if (!compact) y += 31;
        return y;
    }

    void draw(Paint paint, int x) {
        if (sliders[0].visible) for (int i = 0; i < 3; i++) paint.label(
            CHANNELS[i],
            new Rect(x, sliders[i].bounds.y, 40, 25),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
