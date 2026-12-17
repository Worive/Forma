package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.common.api.BuildRequest.PlaceShape;
import com.worive.forma.common.api.BuildRequest.Sculpt;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.PathCopies;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.PathSurface;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.Terrain;

/** Saves repeatable tool settings without carrying targets, pending strokes, or selection geometry. */
final class ToolPreset {

    private ToolPreset() {}

    static String capture(EditorState state) {
        if (state.tool == Tool.DEFORM) return FormulaPreset.capture(state);
        List<String> values = new ArrayList<>();
        values.add(state.tool.name());
        Material material = state.tool == Tool.SHAPE && !state.copyPath() || state.tool == Tool.PAINT ? state.material
            : null;
        values.add(material == null ? "" : material.registry);
        values.add(material == null ? "0" : Integer.toString(material.metadata));
        if (state.tool == Tool.SHAPE) {
            Shape shape = state.shape;
            BlockPath path = state.path;
            values.addAll(
                List.of(
                    shape.type()
                        .name(),
                    shape.fill()
                        .name(),
                    shape.anchor()
                        .name(),
                    Integer.toString(shape.width()),
                    Integer.toString(shape.height()),
                    Integer.toString(shape.depth()),
                    Boolean.toString(state.separateShapeXZ),
                    Boolean.toString(state.pathMode),
                    Integer.toString(path.radius()),
                    Boolean.toString(path.smooth()),
                    Boolean.toString(path.hollow()),
                    path.curve()
                        .name(),
                    Integer.toString(path.slack()),
                    Boolean.toString(path.inverted()),
                    Boolean.toString(path.stepped())));
            if (state.deck != null && !state.groupingShape()) {
                values.add(Integer.toString(state.deck.radius()));
                values.add(Boolean.toString(state.deck.curbs()));
                values.add(state.deckEdge == null ? "" : state.deckEdge.registry);
                values.add(state.deckEdge == null ? "0" : Integer.toString(state.deckEdge.metadata));
                if (state.deck.pierSpacing() > 0) values.add(Integer.toString(state.deck.pierSpacing()));
            } else if (state.pathMode && path.surface() != null) {
                values.add("SURFACE");
                values.add(
                    Integer.toString(
                        path.surface()
                            .split()));
                values.add(
                    Integer.toString(
                        path.surface()
                            .thickness()));
            } else if (state.copyPath()) {
                values.add(
                    state.copyStyle == EditorState.PathStyle.ARRAY && state.followPath ? "ARRAY_FOLLOW"
                        : state.copyStyle.name());
                values.add(Integer.toString(state.arraySpacing));
            }
            if (shape.type()
                .repeated()) values.add(Integer.toString(shape.bays()));
            if (!state.pathMode && !ShapeRepeat.SINGLE.equals(state.shapeRepeat)) {
                values.add("REPEAT");
                values.add(Integer.toString(state.shapeRepeat.count()));
                values.add(
                    state.shapeRepeat.direction()
                        .name());
                values.add(Integer.toString(state.shapeRepeat.gap()));
                if (state.shapeRepeat.opening() != 0) {
                    values.add("OPEN");
                    values.add(Integer.toString(state.shapeRepeat.opening()));
                }
            }
            if (!state.pathMode && supportsTrim(shape.type()) && state.shapeTrim != null) {
                values.add("TRIM");
                values.add(state.shapeTrim.registry);
                values.add(Integer.toString(state.shapeTrim.metadata));
            }
        } else {
            values.addAll(
                List.of(
                    Integer.toString(state.brushSize),
                    state.brushFootprint.name(),
                    state.tool == Tool.PAINT && state.paintVolume ? "VOLUME" : Boolean.toString(state.paintBuried),
                    Integer.toString(state.smoothPasses),
                    state.sculptMode.name(),
                    Integer.toString(state.sculptStrength),
                    Boolean.toString(state.naturalTerrain)));
        }
        if (state.tool == Tool.SMOOTH) values.add(state.smoothIntent.name());
        if (state.tool == Tool.SCULPT) {
            boolean tapered = state.sculptTaper != Terrain.FULL_TAPER;
            if (tapered || state.sculptFalloff != Terrain.Falloff.ROUND) values.add(state.sculptFalloff.name());
            if (tapered) values.add(Integer.toString(state.sculptTaper));
        }
        if (state.tool == Tool.PAINT) {
            values.add(state.patternMode.name());
            values.add(Long.toString(state.patternSeed));
            values.add(Integer.toString(state.clusterScale));
            values.add(Boolean.toString(state.gradientSpherical));
            values.add(Integer.toString(state.gradientDither));
            if (state.patternMode.hasStrength()) values.add(Integer.toString(state.patternStrength()));
            values.add(Integer.toString(state.weightedFill ? state.fillMix.size() : 0));
            if (state.weightedFill) {
                for (MixEntry row : state.fillMix) {
                    values.add(row.material.registry);
                    values.add(Integer.toString(row.material.metadata));
                    values.add(Integer.toString(row.weight));
                }
            }
        }
        return String.join("|", values);
    }

    static Tool tool(String preset) {
        int separator = preset.indexOf('|');
        if (separator <= 0) return null;
        try {
            Tool tool = Tool.valueOf(preset.substring(0, separator));
            return ToolPreferences.canSavePreset(tool) ? tool : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static Tool apply(String preset, EditorState state, List<Material> materials) {
        Tool tool = tool(preset);
        if (tool == null) return null;
        String[] parts = preset.split("\\|", -1);
        try {
            if (tool == Tool.DEFORM) return FormulaPreset.apply(parts, state) ? tool : null;
            if (parts.length < 10) return null;
            int meta = integer(parts[2], 0, 15);
            Material selected = parts[1].isEmpty() ? null : resolve(materials, parts[1], meta);
            Consumer<EditorState> settings = tool == Tool.SHAPE ? shape(parts, materials) : brush(parts);
            if (tool == Tool.PAINT) {
                settings = settings.andThen(paint(parts, materials));
            } else if (tool == Tool.SCULPT && parts.length <= 12) {
                Terrain.Falloff falloff = parts.length == 10 ? Terrain.Falloff.ROUND
                    : Terrain.Falloff.valueOf(parts[10]);
                int taper = parts.length == 12 ? integer(parts[11], 1, Terrain.FULL_TAPER) : Terrain.FULL_TAPER;
                settings = settings.andThen(editor -> {
                    editor.sculptFalloff = falloff;
                    editor.sculptTaper = taper;
                });
            } else if (tool == Tool.SMOOTH && parts.length <= 11) {
                Terrain.Intent intent = parts.length == 10 ? Terrain.Intent.KEEP : Terrain.Intent.valueOf(parts[10]);
                settings = settings.andThen(editor -> editor.smoothIntent = intent);
            } else if (tool != Tool.SHAPE && parts.length != 10) return null;
            settings.accept(state);
            if (tool == Tool.SHAPE && !state.copyPath() || tool == Tool.PAINT) state.material = selected;
            return tool;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static Material resolve(List<Material> materials, String registry, int meta) {
        boolean installed = false;
        for (Material material : materials) {
            if (!material.registry.equals(registry)) continue;
            if (material.metadata == meta) return material;
            installed = true;
        }
        // Sampled orientations and powered states may be absent from the creative palette.
        if (installed) return new Material(registry + ":" + meta, registry, meta, null);
        throw new IllegalArgumentException("Unknown preset material");
    }

    private static Consumer<EditorState> paint(String[] parts, List<Material> materials) {
        // Original ten-field presets always represented a single block.
        boolean legacy = parts.length == 10;
        PatternMode mode = legacy ? PatternMode.RANDOM : PatternMode.valueOf(parts[10]);
        int start = mode.hasStrength() ? 17 : 16;
        if (!legacy && (parts.length < start || (parts.length - start) % 3 != 0))
            throw new IllegalArgumentException("Incomplete Paint preset");
        long seed = legacy ? 0 : Long.parseLong(parts[11]);
        int scale = legacy ? 6 : integer(parts[12], 1, OutputPattern.MAX_SCALE);
        boolean spherical = !legacy && flag(parts[13]);
        int dither = legacy ? 0 : integer(parts[14], 0, OutputPattern.MAX_DITHER);
        List<MixEntry> rows = new ArrayList<>();
        int strength = mode.hasStrength() ? integer(parts[15], 0, 100) : OutputPattern.DEFAULT_DAMP_STRENGTH;
        for (int i = start; i < parts.length; i += 3) {
            Material material = resolve(materials, parts[i], integer(parts[i + 1], 0, 15));
            for (MixEntry row : rows) {
                if (row.material.block()
                    .equals(material.block())) throw new IllegalArgumentException("Duplicate preset material");
            }
            MixEntry row = new MixEntry(material);
            row.weight = integer(parts[i + 2], 1, OutputPattern.MAX_WEIGHT);
            rows.add(row);
        }
        if (!legacy && Integer.parseInt(parts[start - 1]) != rows.size())
            throw new IllegalArgumentException("Incomplete Paint mix");
        return state -> {
            state.weightedFill = state.fillMixStarted = !rows.isEmpty();
            state.fillMix.clear();
            state.fillMix.addAll(rows);
            state.patternMode = mode;
            if (!legacy) state.patternSeed = seed;
            state.clusterScale = scale;
            state.gradientSpherical = spherical;
            state.gradientDither = dither;
            state.patternStrength(strength);
            state.gradientFrom = state.gradientTo = null;
            state.gradientPicking = 0;
        };
    }

    private static boolean flag(String value) {
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Invalid preset flag");
        return Boolean.parseBoolean(value);
    }

    private static boolean supportsTrim(Shape.Type type) {
        return type.arched() || type.wall();
    }

    private static Material trim(List<Material> materials, String registry, int meta) {
        for (Material material : materials) {
            if (material.registry.equals(registry) && material.metadata == meta && !material.blockEntity)
                return material;
        }
        throw new IllegalArgumentException("Invalid trim material");
    }

    private static Consumer<EditorState> shape(String[] parts, List<Material> materials) {
        // 14 legacy, 18 base, 20 copied path, 21 surface, 22 deck or 23 deck with piers. Repeated openings append a bay
        // count.
        Shape.Type type = Shape.Type.valueOf(parts[3]);
        int end = parts.length;
        boolean trimmed = end >= 21 && parts[end - 3].equals("TRIM");
        if (trimmed && (!supportsTrim(type) || flag(parts[10]))) throw new IllegalArgumentException("Invalid trim");
        Material trim = trimmed ? trim(materials, parts[end - 2], integer(parts[end - 1], 0, 15)) : null;
        if (trimmed) end -= 3;
        boolean opening = end >= 24 && parts[end - 2].equals("OPEN");
        if (opening) end -= 2;
        boolean grouped = parts[end - 4].equals("REPEAT");
        if (opening && !grouped || grouped && (end < 22 || flag(parts[10])))
            throw new IllegalArgumentException("Invalid repeat");
        ShapeRepeat repeat = grouped
            ? new ShapeRepeat(
                integer(parts[end - 3], 1, PlaceShape.MAX_REVISION_CELLS),
                ShapeRepeat.Direction.valueOf(parts[end - 2]),
                integer(parts[end - 1], 0, ShapeRepeat.MAX_GAP),
                opening ? integer(parts[end + 1], 1, PlaceShape.MAX_REVISION_CELLS) : 0)
            : ShapeRepeat.SINGLE;
        int size = end - (grouped ? 4 : 0) - (type.repeated() ? 1 : 0);
        if (size != 18 && size != 20 && size != 21 && size != 22 && size != 23 && (size != 14 || type.repeated()))
            throw new IllegalArgumentException("Invalid shape preset");
        Shape shape = new Shape(
            type,
            Shape.Fill.valueOf(parts[4]),
            Shape.Anchor.valueOf(parts[5]),
            integer(parts[6], 1, Shape.MAX_SIZE),
            integer(parts[7], 1, Shape.MAX_SIZE),
            integer(parts[8], 1, Shape.MAX_SIZE),
            type.repeated() ? integer(parts[size], 1, Shape.MAX_BAYS) : 1);
        BlockPath basic = new BlockPath(
            integer(parts[11], 0, BlockPath.MAX_RADIUS),
            Boolean.parseBoolean(parts[12]),
            Boolean.parseBoolean(parts[13]));
        BlockPath path = size == 14 ? basic
            : new BlockPath(
                basic.radius(),
                BlockPath.Curve.valueOf(parts[14]),
                basic.hollow(),
                integer(parts[15], 0, BlockPath.MAX_SLACK),
                Boolean.parseBoolean(parts[16]),
                Boolean.parseBoolean(parts[17]));
        if (size == 21 && (!parts[18].equals("SURFACE") || !flag(parts[10]) || path.stepped()))
            throw new IllegalArgumentException("Invalid surface");
        PathSurface surface = size == 21
            ? new PathSurface(
                integer(parts[19], 2, BlockPath.MAX_POINTS - 2),
                integer(parts[20], 1, PathSurface.MAX_THICKNESS))
            : null;
        boolean follow = size == 20 && "ARRAY_FOLLOW".equals(parts[18]);
        EditorState.PathStyle copyStyle = follow ? EditorState.PathStyle.ARRAY
            : size == 20 ? EditorState.PathStyle.valueOf(parts[18]) : null;
        if (size == 20 && (copyStyle != EditorState.PathStyle.ARRAY && copyStyle != EditorState.PathStyle.PROFILE
            || !flag(parts[10])
            || path.stepped())) throw new IllegalArgumentException("Invalid clipboard path");
        int spacing = size == 20 ? integer(parts[19], 1, PathCopies.MAX_SPACING) : 5;
        PathDeck deck = size >= 22
            ? new PathDeck(
                integer(parts[18], 1, BlockPath.MAX_RADIUS),
                flag(parts[19]),
                size == 23 ? integer(parts[22], 1, PathCopies.MAX_SPACING) : 0)
            : null;
        Material edge = deck == null || parts[20].isEmpty() ? null
            : resolve(materials, parts[20], integer(parts[21], 0, 15));
        return state -> {
            state.shape = shape;
            state.shapeTrim = trim;
            if (!Boolean.parseBoolean(parts[10])) state.shapeRepeat = repeat;
            state.copyStyle = copyStyle;
            state.arraySpacing = spacing;
            state.followPath = follow;
            state.deck = deck;
            state.deckEdge = edge;
            state.path = path.withSurface(surface);
            state.separateShapeXZ = type.architectural() || Boolean.parseBoolean(parts[9]);
            state.pathMode = Boolean.parseBoolean(parts[10]);
            state.clearShape();
        };
    }

    private static Consumer<EditorState> brush(String[] parts) {
        int size = integer(parts[3], 1, Brush.MAX_SIZE);
        Brush.Footprint footprint = Brush.Footprint.valueOf(parts[4]);
        boolean volume = "PAINT".equals(parts[0]) && "VOLUME".equals(parts[5]);
        boolean buried = !volume && flag(parts[5]);
        boolean natural = flag(parts[9]);
        int passes = integer(parts[6], 1, Sculpt.MAX_STRENGTH);
        Terrain.Mode mode = Terrain.Mode.valueOf(parts[7]);
        int strength = integer(parts[8], 1, Sculpt.MAX_STRENGTH);
        return state -> {
            state.brushSize = size;
            state.brushFootprint = footprint;
            state.paintBuried = buried;
            if ("PAINT".equals(parts[0])) state.paintVolume = volume;
            state.smoothPasses = passes;
            state.sculptMode = mode;
            state.sculptStrength = strength;
            state.naturalTerrain = natural;
        };
    }

    private static int integer(String value, int min, int max) {
        int parsed = Integer.parseInt(value);
        if (parsed < min || parsed > max) throw new IllegalArgumentException("Invalid preset value");
        return parsed;
    }
}
