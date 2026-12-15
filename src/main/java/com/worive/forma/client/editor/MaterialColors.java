package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public final class MaterialColors {

    private MaterialColors() {}

    public interface Texture {

        double distance(Texture other);
    }

    public record Sample(int rgb, double[] lab, String shape, String pattern, boolean opaque, boolean uniform,
        boolean lowContrast, boolean solid, boolean falling, Texture texture) {}

    public enum Rule {
        ANY,
        ONLY,
        EXCLUDE
    }

    public enum Property {

        FULL,
        COLLIDABLE,
        TRANSPARENT,
        LOW_CONTRAST,
        SAME_TEXTURE,
        TILE_ENTITY,
        FALLING,
        RECIPE;

        boolean matches(Material material) {
            Sample s = material.sample;
            return switch (this) {
                case FULL -> s.shape.equals("cube");
                case COLLIDABLE -> s.solid;
                case TRANSPARENT -> !s.opaque;
                case LOW_CONTRAST -> s.lowContrast;
                case SAME_TEXTURE -> s.uniform;
                case TILE_ENTITY -> material.blockEntity;
                case FALLING -> s.falling;
                case RECIPE -> material.hasRecipe;
            };
        }
    }

    public enum Pattern {
        ANY,
        SMOOTH,
        PATTERNED,
        OUTLINED
    }

    /** Zero match strength leaves the range open. At 100 only an exact match is shown. */
    public static final class Filters {

        private final EnumMap<Property, Rule> rules = new EnumMap<>(Property.class);
        public Pattern pattern = Pattern.ANY;
        public int colorMatch, patternMatch;
        public boolean sameShape;

        public Rule rule(Property property) {
            return rules.getOrDefault(property, Rule.ANY);
        }

        public void set(Property property, Rule rule) {
            if (rule == Rule.ANY) rules.remove(property);
            else rules.put(property, rule);
        }

        public int count() {
            return rules.size();
        }

        public void clear() {
            rules.clear();
            sameShape = false;
            pattern = Pattern.ANY;
            colorMatch = patternMatch = 0;
        }

        private boolean accepts(Material m, Sample from) {
            Sample sample = m.sample;
            if (sameShape && from != null && !sample.shape.equals(from.shape)) return false;
            if (pattern != Pattern.ANY && !sample.pattern.equalsIgnoreCase(pattern.name())) return false;
            for (var entry : rules.entrySet()) {
                if (entry.getKey()
                    .matches(m) != (entry.getValue() == Rule.ONLY)) return false;
            }
            return patternMatch == 0 || from == null
                || from.texture.distance(sample.texture) <= (100 - patternMatch) / 100.0;
        }
    }

    public static Integer parse(String text) {
        String value = text.trim()
            .toLowerCase(Locale.ROOT);
        Integer hex = ColorMath.parseHex(value);
        if (hex != null) return hex;
        boolean hsb = value.startsWith("hsb ");
        String[] parts = value.replaceFirst("^(rgb|hsb) +", "")
            .split("[, ]+");
        if (parts.length != 3) return null;
        try {
            int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[1]), c = Integer.parseInt(parts[2]);
            if (a < 0 || b < 0 || c < 0) return null;
            if (hsb) return a <= 360 && b <= 100 && c <= 100 ? ColorMath.hsb(a / 360f, b / 100f, c / 100f) : null;
            return a <= 255 && b <= 255 && c <= 255 ? ColorMath.rgb(a, b, c) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static double[] mix(double[] a, double[] b, double t) {
        return new double[] { a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t };
    }

    /** Display the same nine OKLab targets used to rank the actual blocks. */
    public static int shade(int start, int end, int step) {
        double[] lab = mix(ColorMath.lab(start), ColorMath.lab(end), step / 8.0);
        double l = Math.pow(lab[0] + .3963377774 * lab[1] + .2158037573 * lab[2], 3);
        double m = Math.pow(lab[0] - .1055613458 * lab[1] - .0638541728 * lab[2], 3);
        double s = Math.pow(lab[0] - .0894841775 * lab[1] - 1.291485548 * lab[2], 3);
        return ColorMath.rgb(
            channel(4.0767416621 * l - 3.3077115913 * m + .2309699292 * s),
            channel(-1.2684380046 * l + 2.6097574011 * m - .3413193965 * s),
            channel(-.0041960863 * l - .7034186147 * m + 1.707614701 * s));
    }

    private static int channel(double linear) {
        double v = linear <= .0031308 ? 12.92 * linear : 1.055 * Math.pow(linear, 1 / 2.4) - .055;
        return (int) Math.round(255 * Math.max(0, Math.min(1, v)));
    }

    public static List<Material> search(Iterable<Material> all, Predicate<Material> available, Sample from, int rgb,
        int step, Filters filters) {
        double tolerance = filters.colorMatch == 0 ? 2 : (100 - filters.colorMatch) / 100.0;
        double[] end = ColorMath.lab(rgb);
        double[] target = from == null ? end : mix(from.lab, end, step / 8.0);
        List<Material> matches = new ArrayList<>();
        for (Material m : all) {
            Sample s = m.sample;
            if (s != null && ColorMath.distance(s.lab, target) <= tolerance * tolerance
                && available.test(m)
                && filters.accepts(m, from)) matches.add(m);
        }
        matches.sort(Comparator.comparingDouble(m -> ColorMath.distance(m.sample.lab, target)));
        return matches;
    }
}
