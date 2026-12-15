package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import com.worive.forma.client.editor.MaterialColors.Sample;
import com.worive.forma.client.editor.RecolorSession.Band;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** Resolve color targets to actual materials. Never treat a previous slider result as the new source. */
public final class PaletteGenerator {

    public enum Mode {
        ADJUST,
        MONOCHROMATIC,
        ANALOGOUS,
        COMPLEMENTARY,
        TRIADIC,
        NATURAL,
        RANDOM
    }

    public enum Axis {
        SHADES,
        X,
        Y,
        Z,
        BASE
    }

    public record Settings(Mode mode, int hue, int saturation, int brightness, int contrast, int warmth, long seed) {}

    private final Map<String, List<Material>> shapes = new HashMap<>();
    private final Function<BlockVariant, Material> resolve;

    public PaletteGenerator(Iterable<Material> catalog, Function<BlockVariant, Material> resolve) {
        this.resolve = resolve;
        for (Material material : catalog) {
            Sample sample = material.sample;
            if (sample != null && !material.blockEntity && !sample.falling() && sample.solid())
                shapes.computeIfAbsent(sample.shape(), k -> new ArrayList<>())
                    .add(material);
        }
    }

    private Sample sample(BlockVariant b) {
        Material m = resolve.apply(b);
        return m == null ? null : m.sample;
    }

    BlockVariant nearest(Sample from, double[] target) {
        double best = Double.POSITIVE_INFINITY;
        Material winner = null;
        for (Material m : shapes.getOrDefault(from.shape(), List.of())) {
            Sample s = m.sample;
            if (s.opaque() != from.opaque()) continue;
            double score = ColorMath.distance(target, s.lab());
            if (!s.pattern()
                .equals(from.pattern())) score += .001;
            if (s.lowContrast() != from.lowContrast()) score += .0005;
            if (score < best) {
                best = score;
                winner = m;
            }
        }
        return winner == null ? null : winner.block();
    }

    public int generate(RecolorSession draft, Settings settings) {
        Random random = new Random(settings.seed);
        double anchor = 0;
        for (Role role : draft.roles()) {
            Sample s = sample(role.bands.get(0).source);
            if (s != null && !role.excluded) {
                anchor = Math.atan2(s.lab()[2], s.lab()[1]);
                break;
            }
        }
        int index = 0, missing = 0;
        for (Role role : draft.roles()) {
            if (role.excluded) continue;
            double angle = anchor + switch (settings.mode) {
                case ANALOGOUS -> Math.toRadians(30 * ((index + 1) % 3 - 1));
                case COMPLEMENTARY -> (index == 0 ? 0 : Math.PI);
                case TRIADIC -> index % 3 * 2 * Math.PI / 3;
                case NATURAL -> Math.toRadians(65 + index % 3 * 25) - anchor;
                case RANDOM -> random.nextDouble() * Math.PI * 2;
                default -> 0;
            };
            index++;
            if (role.locked) continue;
            role.pattern(null);
            for (Band band : role.bands) {
                Sample s = sample(band.source);
                if (s == null) {
                    missing++;
                    continue;
                }
                double[] lab = s.lab();
                double hue = (settings.mode == Mode.ADJUST ? Math.atan2(lab[2], lab[1]) : angle)
                    + Math.toRadians(settings.hue);
                double chroma = Math.hypot(lab[1], lab[2]);
                if (settings.mode != Mode.ADJUST) chroma = Math.max(.09, chroma);
                if (settings.mode == Mode.NATURAL) chroma = .055;
                chroma = Math.max(0, chroma + settings.saturation * .0018);
                double lightness = (lab[0] - .5) * (1 + settings.contrast * .01) + .5 + settings.brightness * .005;
                double[] target = { Math.max(0, Math.min(1, lightness)),
                    Math.cos(hue) * chroma + settings.warmth * .00035,
                    Math.sin(hue) * chroma + settings.warmth * .001 };
                BlockVariant result = nearest(s, target);
                if (result == null) missing++;
                else band.target = result;
            }
        }
        draft.invalidate();
        return missing;
    }

    private static int coordinate(BlockPos p, Axis axis) {
        return switch (axis) {
            case X -> p.x;
            case Y -> p.y;
            case Z -> p.z;
            default -> 0;
        };
    }

    /** Shades keep the artist's original distribution. Spatial ramps split only the active role. */
    public boolean gradient(RecolorSession draft, Material start, Material end, Axis axis) {
        Role role = draft.active();
        if (role == null || role.locked
            || role.excluded
            || start == null
            || end == null
            || start.sample == null
            || end.sample == null
            || start.blockEntity
            || end.blockEntity) return false;
        ToIntFunction<BlockPos> offset = axis == Axis.BASE ? GroupPattern.fromBase(role) : p -> coordinate(p, axis);
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (Band band : role.bands) {
            Sample s = sample(band.source);
            if (s == null) return false;
            if (axis == Axis.SHADES) {
                min = Math.min(min, s.lab()[0]);
                max = Math.max(max, s.lab()[0]);
            } else for (BlockPos p : band.cells) {
                int value = offset.applyAsInt(p);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
        }
        if (max == min) return false;
        if (axis == Axis.BASE) max = Math.min(max, GroupPattern.DEFAULT_FADE - 1);
        // An ordinary single-material wall can use the same editable, transferable recipe as Blocks.
        // Mixed shapes still resolve each source independently below.
        if (axis != Axis.SHADES && role.bands.size() == 1) {
            Sample source = sample(role.bands.get(0).source);
            int steps = Math.min(9, (int) (max - min) + 1);
            List<GroupPattern.Stop> stops = new ArrayList<>();
            for (int i = 0; i < steps; i++) {
                Material endpoint = i == 0 ? start : i == steps - 1 ? end : null;
                BlockVariant block = endpoint != null && source.shape()
                    .equals(endpoint.sample.shape())
                        ? endpoint.block()
                        : nearest(
                            source,
                            MaterialColors.mix(start.sample.lab(), end.sample.lab(), (double) i / (steps - 1)));
                if (block == null) return false;
                int weight = 1;
                if (!stops.isEmpty() && stops.get(stops.size() - 1)
                    .block()
                    .equals(block)) {
                    weight += stops.remove(stops.size() - 1)
                        .weight();
                }
                stops.add(new GroupPattern.Stop(block, weight));
            }
            draft.pattern(
                new GroupPattern(
                    stops,
                    GroupPattern.Direction.valueOf(axis.name()),
                    false,
                    0,
                    3,
                    axis == Axis.BASE ? steps : GroupPattern.DEFAULT_FADE),
                0);
            return true;
        }
        record Stop(BlockVariant source, int step) {}
        Map<Stop, Band> ramp = new LinkedHashMap<>();
        for (Band band : role.bands) {
            Sample s = sample(band.source);
            for (BlockPos p : band.cells) {
                double value = axis == Axis.SHADES ? s.lab()[0] : Math.min(max, offset.applyAsInt(p));
                int step = (int) Math.round(8 * (value - min) / (max - min));
                Stop stop = new Stop(band.source, step);
                Band result = ramp.get(stop);
                if (result == null) {
                    result = new Band(band.source);
                    Material endpoint = step == 0 ? start : step == 8 ? end : null;
                    result.target = endpoint != null && s.shape()
                        .equals(endpoint.sample.shape()) ? endpoint.block()
                            : nearest(s, MaterialColors.mix(start.sample.lab(), end.sample.lab(), step / 8.0));
                    if (result.target == null) return false;
                    ramp.put(stop, result);
                }
                result.cells.add(p);
            }
        }
        role.pattern(null);
        role.bands.clear();
        role.bands.addAll(ramp.values());
        draft.replaceBands();
        return true;
    }
}
