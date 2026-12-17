package com.worive.forma.client.ui.workspace;

import java.util.EnumMap;

import com.worive.forma.client.editor.MaterialColors.Filters;
import com.worive.forma.client.editor.MaterialColors.Pattern;
import com.worive.forma.client.editor.MaterialColors.Property;
import com.worive.forma.client.editor.MaterialColors.Rule;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;

/** The sidebar and the floating color picker use the same controls. Keep the results visible while editing rules. */
final class ColorFilters extends Widget {

    private static final int INCLUDE = 0xff70d59d;
    private static final int ROW = 28;
    private static final Property[] PROPERTIES = Property.values();
    private static final int[] SEGMENTS = { 0, 17, 42, 72, 100 };
    private final Button toggle, reset, shape;
    private final NumberSlider color, texture;
    private final Button[] patterns = new Button[Pattern.values().length];
    private final EnumMap<Property, Button[]> choices = new EnumMap<>(Property.class);
    private final EnumMap<Property, Button> chips = new EnumMap<>(Property.class);
    private final Runnable changed;
    private boolean expanded, reference;
    Filters filters;

    ColorFilters(Filters filters, Runnable changed) {
        this.filters = filters;
        this.changed = changed;
        color = add(new NumberSlider(0, 100, () -> this.filters.colorMatch, value -> {
            this.filters.colorMatch = value;
            changed.run();
        }, true).format(1, "%"));
        color.help = "Color match · 0% shows all colors, 100% requires an exact match";
        texture = add(new NumberSlider(0, 100, () -> this.filters.patternMatch, value -> {
            this.filters.patternMatch = value;
            changed.run();
        }, true).format(1, "%"));
        texture.help = "Pattern match · compare texture detail with the source, independently of color";
        texture.enabled = () -> reference;
        for (Pattern pattern : Pattern.values()) {
            String label = switch (pattern) {
                case ANY -> "Any";
                case SMOOTH -> "Smooth";
                case PATTERNED -> "Patterned";
                case OUTLINED -> "Outlined";
            };
            Button b = patterns[pattern.ordinal()] = button(label, () -> {
                this.filters.pattern = pattern;
                changed.run();
            });
            b.active = () -> this.filters.pattern == pattern;
        }
        shape = button("Same shape", () -> {
            this.filters.sameShape = !this.filters.sameShape;
            changed.run();
        });
        shape.enabled = () -> reference;
        shape.active = () -> reference && this.filters.sameShape;
        shape.help = "Match the shape of the source block";
        toggle = button("", () -> expanded = !expanded);
        toggle.label = () -> expanded ? "Done"
            : "Block filters" + (this.filters.count() == 0 ? "" : " (" + this.filters.count() + ")");
        toggle.active = () -> expanded || this.filters.count() > 0;
        toggle.help = "Combine block properties";
        reset = button("Clear", () -> {
            this.filters.clear();
            changed.run();
        });
        reset.help = "Clear color, pattern, shape and block filters";
        for (Property property : PROPERTIES) {
            Button[] row = new Button[3];
            choices.put(property, row);
            for (Rule rule : Rule.values()) {
                String name = switch (rule) {
                    case ANY -> "Any";
                    case ONLY -> "Only";
                    case EXCLUDE -> "Exclude";
                };
                Button b = row[rule.ordinal()] = button(name, () -> set(property, rule));
                b.active = () -> this.filters.rule(property) == rule;
                b.selectedColor = rule == Rule.ONLY ? INCLUDE : rule == Rule.EXCLUDE ? Theme.INVALID : Theme.ACCENT;
                b.help = name + " · " + label(property) + switch (property) {
                    case RECIPE -> " · Crafting table outputs";
                    case SAME_TEXTURE -> " · Same texture on every face";
                    case TRANSPARENT -> " · Textures with translucent or cutout pixels";
                    default -> "";
                };
            }
            Button chip = button("", () -> set(property, Rule.ANY));
            chip.label = () -> (this.filters.rule(property) == Rule.ONLY ? "+ " : "− ") + label(property);
            chip.active = () -> true;
            chip.help = "Remove filter · " + label(property);
            chips.put(property, chip);
        }
    }

    private void set(Property property, Rule rule) {
        filters.set(property, rule);
        changed.run();
    }

    private static String label(Property property) {
        return switch (property) {
            case FULL -> "Full cubes";
            case COLLIDABLE -> "Collidable";
            case TRANSPARENT -> "Transparent";
            case LOW_CONTRAST -> "Low contrast";
            case SAME_TEXTURE -> "Same texture";
            case TILE_ENTITY -> "Tile entities";
            case FALLING -> "Falling blocks";
            case RECIPE -> "Has recipe";
        };
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.padding = 2;
        b.face = Paint.Face.SMALL;
        b.centerLabel = true;
        return b;
    }

    boolean expanded() {
        return expanded;
    }

    /** Short panels exchange the two ranges for the property editor while it is open. */
    int layout(int x, int top, int w, int room, boolean hasReference, boolean recolor) {
        reference = hasReference;
        int n = PROPERTIES.length;
        int y = top;
        boolean ranges = !expanded || room >= 4 * ROW + n * 25;
        color.layout(new Rect(x + 99, y, w - 99, 24), ranges);
        texture.layout(new Rect(x + 99, y + ROW, w - 99, 24), ranges);
        for (int i = 0; i < patterns.length; i++) {
            int left = w * SEGMENTS[i] / 100;
            patterns[i].visible = ranges;
            patterns[i].bounds = new Rect(x + left, y + ROW * 2, w * SEGMENTS[i + 1] / 100 - left - 2, 24);
        }
        if (ranges) y += ROW * 3;
        int first = Math.min(110, Math.max(82, w / 3));
        shape.bounds = new Rect(x, y, first, 24);
        toggle.bounds = new Rect(x + first + 4, y, w - first - 60, 24);
        reset.bounds = new Rect(x + w - 52, y, 52, 24);
        y += ROW;
        int rowHeight = Math.min(26, Math.max(19, (room - (y - top)) / n));
        int name = Math.min(138, w - 151);
        int column = (w - name - 17) / 3;
        int columns = w >= 336 ? 3 : 2;
        int chipHeight = 24 * ((filters.count() + columns - 1) / columns);
        int slot = 0;
        for (Property property : PROPERTIES) {
            boolean fixed = recolor && property == Property.TILE_ENTITY;
            Button[] row = choices.get(property);
            for (int j = 0; j < row.length; j++) {
                row[j].visible = expanded && !fixed;
                row[j].bounds = new Rect(x + name + j * column, y, column + (j == 2 ? 17 : 0) - 2, rowHeight - 3);
            }
            if (expanded) y += rowHeight;
            Button chip = chips.get(property);
            chip.visible = !expanded && room >= 4 * ROW + chipHeight && filters.rule(property) != Rule.ANY;
            if (chip.visible) {
                chip.selectedColor = filters.rule(property) == Rule.ONLY ? INCLUDE : Theme.INVALID;
                chip.bounds = new Rect(
                    x + slot % columns * (w / columns),
                    y + slot / columns * 24,
                    w / columns - 3,
                    21);
                slot++;
            }
        }
        if (slot > 0) y += chipHeight;
        bounds = new Rect(x, top, w, y - top);
        return y;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (color.visible) {
            label(paint, "Color match", color);
            label(paint, "Pattern match", texture);
        }
        if (expanded) for (Property property : PROPERTIES) {
            Button first = choices.get(property)[0];
            label(paint, label(property), first);
            if (!first.visible) paint.label(
                "Excluded by Recolor",
                new Rect(first.bounds.x, first.bounds.y, bounds.right() - first.bounds.x, first.bounds.height),
                Theme.DISABLED,
                Paint.Face.SMALL,
                Paint.Align.CENTER);
        }
    }

    private void label(Paint paint, String label, Widget control) {
        Rect r = control.bounds;
        paint.label(
            label,
            new Rect(bounds.x, r.y, r.x - bounds.x - 3, r.height),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
