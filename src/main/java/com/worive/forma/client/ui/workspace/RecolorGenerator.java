package com.worive.forma.client.ui.workspace;

import java.util.function.Consumer;
import java.util.function.Supplier;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.PaletteGenerator;
import com.worive.forma.client.editor.PaletteGenerator.Axis;
import com.worive.forma.client.editor.PaletteGenerator.Mode;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;

final class RecolorGenerator extends Widget {

    private static final String[] LABELS = { "Hue", "Saturation", "Brightness", "Contrast", "Warmth" };
    private final int[] levels = new int[5];
    private final NumberSlider[] sliders = new NumberSlider[5];
    private final Button[] modes = new Button[Mode.values().length - 1];
    private final Button roll, reset, start, end, ramp, building, group;
    private static final Axis[] AXES = { Axis.Y, Axis.X, Axis.Z, Axis.BASE, Axis.SHADES };
    private final Button[] axes = new Button[AXES.length];
    private boolean gradient;
    private final EditorState state;
    private final RecolorSession draft;
    private final MaterialPalette palette;
    private final Consumer<String> notice;
    private Mode scheme = Mode.ADJUST;
    private Axis direction = Axis.Y;
    private long seed;
    private Material from, to;
    private boolean pending;

    RecolorGenerator(EditorState state, MaterialPalette palette, Consumer<String> notice, Runnable showBlocks) {
        this.state = state;
        draft = state.recolor;
        this.palette = palette;
        this.notice = notice;
        building = button("Whole building", () -> gradient = false);
        building.active = () -> !gradient;
        building.help = "Replace colors in all unlocked groups, starting from the original build";
        group = button("Group gradient", () -> gradient = true);
        group.active = () -> gradient;
        group.help = "Generate a gradient for the selected group only";
        for (Mode choice : Mode.values()) {
            if (choice == Mode.RANDOM) continue;
            String label = choice.name()
                .charAt(0)
                + choice.name()
                    .substring(1)
                    .toLowerCase(java.util.Locale.ROOT);
            Button option = modes[choice.ordinal()] = button(label, () -> {
                scheme = choice;
                generate();
            });
            option.active = () -> scheme == choice;
        }
        roll = button("Randomize", () -> {
            scheme = Mode.RANDOM;
            seed++;
            generate();
        });
        roll.active = () -> scheme == Mode.RANDOM;
        reset = button("Reset all", () -> {
            state.original = false;
            java.util.Arrays.fill(levels, 0);
            scheme = Mode.ADJUST;
            pending = false;
            draft.reset();
        });
        for (int i = 0; i < levels.length; i++) {
            int k = i, limit = i == 0 ? 180 : 100;
            sliders[i] = add(new NumberSlider(-limit, limit, () -> levels[k], v -> {
                levels[k] = v;
                pending = true;
            }, false));
            sliders[i].help = LABELS[i] + " · Generated from the original build";
        }
        start = endpoint("Gradient start", () -> from, m -> from = m);
        end = endpoint("Gradient end", () -> to, m -> to = m);
        for (int i = 0; i < axes.length; i++) {
            Axis axis = AXES[i];
            Button choice = axes[i] = button("", () -> direction = axis);
            choice.label = () -> switch (axis) {
                case SHADES -> "Shades";
                case X -> bounds.width < 384 ? "X" : "Width X";
                case BASE -> bounds.width < 445 ? "Base" : "Follow base";
                case Y -> bounds.width < 384 ? "Y" : "Height Y";
                case Z -> bounds.width < 384 ? "Z" : "Depth Z";
            };
            choice.active = () -> direction == axis;
            choice.help = switch (axis) {
                case SHADES -> "Remap dark and light source blocks in place";
                case X -> "West to east";
                case BASE -> "Start at the lowest block of this group in each column";
                case Y -> "Bottom to top";
                case Z -> "North to south";
            };
        }
        ramp = button("Map gradient", () -> {
            state.original = false;
            if (generator().gradient(draft, from, to, direction)) showBlocks.run();
            else notice.accept(
                direction == Axis.SHADES ? "Choose a group with different source shades"
                    : "This group needs indexed materials and more than one layer on " + direction);
        });
        ramp.enabled = () -> from != null && to != null
            && draft.active() != null
            && !draft.active().locked
            && !draft.active().excluded;
        ramp.primary = true;
        ramp.help = "Generate a gradient for this group and review it in Blocks";
        ramp.disabledHelp = () -> draft.active() == null ? "Choose a group"
            : draft.active().locked || draft.active().excluded ? "Unlock and include this group first"
                : "Choose both endpoint blocks";
    }

    private static boolean indexed(Material material) {
        return !material.blockEntity && material.sample != null;
    }

    private Button endpoint(String title, Supplier<Material> current, Consumer<Material> choose) {
        return add(
            MaterialPalette.pickerButton(
                () -> palette.open(title, current, choose, RecolorGenerator::indexed),
                current,
                title + " · Pick or drop a block here",
                RecolorGenerator::indexed,
                choose));
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.centerLabel = true;
        b.face = Paint.Face.SMALL;
        b.padding = 4;
        return b;
    }

    private PaletteGenerator generator() {
        return new PaletteGenerator(palette.catalog(), palette::resolve);
    }

    private void generate() {
        state.original = false;
        pending = false;
        int missing = generator().generate(
            draft,
            new PaletteGenerator.Settings(scheme, levels[0], levels[1], levels[2], levels[3], levels[4], seed));
        if (missing > 0) notice.accept(missing + " shades have no indexed match");
    }

    boolean droppingEndpoints() {
        return gradient;
    }

    int height() {
        return gradient ? 252 : 360;
    }

    void layout(int x, int y, int w) {
        bounds = new Rect(x, y, w, height());
        if (pending) generate();
        int half = (w - 4) / 2;
        building.bounds = new Rect(x, y, half, 30);
        group.bounds = new Rect(x + half + 4, y, half, 30);
        roll.visible = reset.visible = !gradient;
        for (int i = 0; i < modes.length; i++) {
            modes[i].visible = !gradient;
            modes[i].bounds = new Rect(x + i % 2 * (half + 4), y + 65 + i / 2 * 31, half, 27);
        }
        roll.bounds = new Rect(x, y + 158, half, 27);
        reset.bounds = new Rect(x + half + 4, y + 158, half, 27);
        for (int i = 0; i < sliders.length; i++)
            sliders[i].layout(new Rect(x + 84, y + 199 + i * 31, w - 84, 25), !gradient);
        for (int i = 0; i < axes.length; i++) {
            int left = (w + 4) * i / axes.length;
            axes[i].visible = gradient;
            axes[i].bounds = new Rect(x + left, y + 70, (w + 4) * (i + 1) / axes.length - left - 4, 28);
        }
        start.visible = end.visible = ramp.visible = gradient;
        // Put the top endpoint above the base, matching the order in Blocks.
        start.bounds = new Rect(x + 68, y + (direction == Axis.Y || direction == Axis.BASE ? 148 : 107), w - 68, 36);
        end.bounds = new Rect(x + 68, y + (direction == Axis.Y || direction == Axis.BASE ? 107 : 148), w - 68, 36);
        ramp.bounds = new Rect(x, y + 211, w, 32);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x, w = bounds.width, y = bounds.y;
        if (!gradient) {
            paint.label(
                w < 310 ? "Replaces unlocked groups" : "Replaces unlocked groups from the original build",
                new Rect(x, y + 34, w, 24),
                Theme.MUTED,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            paint.fill(new Rect(x, y + 192, w, 1), Theme.LINE);
            for (int i = 0; i < sliders.length; i++) paint.label(
                LABELS[i],
                new Rect(x, sliders[i].bounds.y, 82, 25),
                Theme.TEXT,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            return;
        }
        paint.label(
            draft.active() == null ? "Choose a group" : "Group  ·  " + draft.active().name,
            new Rect(x, y + 35, w, 28),
            Theme.TEXT,
            Paint.Face.TOOL_TITLE,
            Paint.Align.LEFT);
        String first = switch (direction) {
            case X -> "West";
            case Y, BASE -> "Bottom";
            case Z -> "North";
            case SHADES -> "Dark";
        };
        String last = switch (direction) {
            case X -> "East";
            case Y, BASE -> "Top";
            case Z -> "South";
            case SHADES -> "Light";
        };
        paint.label(first, new Rect(x, start.bounds.y, 66, 36), Theme.TEXT, Paint.Face.SMALL, Paint.Align.LEFT);
        paint.label(last, new Rect(x, end.bounds.y, 66, 36), Theme.TEXT, Paint.Face.SMALL, Paint.Align.LEFT);
        String hint = direction == Axis.SHADES ? "Preserves original shading" : "Pick or drag blocks into both slots";
        paint.label(
            ramp.enabled.getAsBoolean() ? "Review the result in Blocks"
                : from == null || to == null ? hint : ramp.disabledHelp.get(),
            new Rect(x, y + 185, w, 24),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
