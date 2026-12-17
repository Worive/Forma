package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.PathStyle;
import com.worive.forma.client.editor.EditorState.SurfaceMode;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Terrain;

final class ToolSearch {

    record Result(Tool tool, String id, String label, Consumer<EditorState> configure, int rank) {

        boolean specific() {
            return !id.equals(tool.name());
        }

        void activate(EditorState state, Consumer<Tool> select) {
            select.accept(tool);
            configure.accept(state);
        }
    }

    private record Action(String id, String label, List<String> aliases, Consumer<EditorState> configure) {}

    private static final Map<Tool, String> INDEX = new EnumMap<>(Tool.class);
    private static final Map<Tool, List<Action>> ACTIONS = new EnumMap<>(Tool.class);

    private static final Map<String, Result> FAVORITES = new HashMap<>();

    static Result favorite(String id) {
        return FAVORITES.get(id);
    }

    private String previous;
    private List<Result> results;

    /** Keep layout, keyboard selection and clicks on the same ordered set, even between frames. */
    List<Result> results(String query) {
        if (query.equals(previous)) return results;
        String text = normalize(query);
        String[] terms = text.split(" ");
        List<Result> matches = new ArrayList<>();
        for (Tool tool : ToolPreferences.CATALOG) {
            Result match = match(tool, text, terms);
            if (match != null) matches.add(match);
        }
        matches.sort(
            Comparator.comparingInt(Result::rank)
                .reversed());
        previous = query;
        results = List.copyOf(matches);
        return results;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT)
            .replaceAll("(?:[\\s/_&-]|\\band\\b)+", " ")
            .trim();
    }

    private static Result match(Tool tool, String text, String[] terms) {
        String title = normalize(tool.title);
        if (text.isEmpty() || title.equals(text)) return FAVORITES.get(tool.name());
        String index = INDEX.get(tool);
        for (String term : terms) if (!index.contains(term)) return null;

        // A specific mode (walls, stairs) beats the shared tool word (fill, path), in either order.
        int best = 0;
        Action chosen = null;
        for (Action action : ACTIONS.getOrDefault(tool, List.of())) {
            int score = 0;
            for (String term : terms) {
                int weight = title.contains(term) ? 1 : 3;
                if (action.aliases.contains(term)) score += weight + 1;
                else if (term.length() >= 3 && action.aliases.stream()
                    .anyMatch(word -> word.startsWith(term))) score += weight;
            }
            if (score > best) {
                chosen = action;
                best = score;
            }
        }
        int rank = title.startsWith(text) ? 2 : 0;
        if (tool.name()
            .equalsIgnoreCase(text)) rank += 4;
        if (chosen == null) return new Result(tool, tool.name(), tool.title, s -> {}, rank);
        if (normalize(chosen.label).equals(text)) rank += 4;
        return new Result(tool, chosen.id, chosen.label, chosen.configure, rank + best);
    }

    private static String buildIndex(Tool tool) {
        String keywords = switch (tool) {
            case BOX -> "cuboid pos1 pos2 box select resize";
            case POLYGON -> "poly lasso points footprint outline";
            case WAND -> "connected contiguous matching similar";
            case SHAPE_SELECT -> "sphere ellipsoid cylinder convex hull chunk radius sel";
            case RECOLOR -> "colour color palette swap replace shade roles groups mix gradient";
            case FILL -> "set material walls faces shell outline top bottom floor ceiling layer center overlay nearest volume";
            case SHAPE -> "geometry place draw build roads bridges steps paths curbs edges";
            case MOVE -> "translate offset relocate rotate turn mirror flip";
            case STACK -> "repeat selection duplicate copies";
            case CLIPBOARD -> "clipboard copy stamp import schematic library tag thumbnail rotate turn mirror flip air";
            case SMOOTH -> "terrain heightmap blur soften iterations natural erode build up weld melt";
            case SCULPT -> "terrain heightmap raise lower flatten level gravity fall";
            case DEFORM -> "expression formula math generate deform distort noise seed warp equation brush type data id metadata";
            case SURFACE -> "water lava liquid fluid pond connected remove ice";
            case VEGETATION -> "plant scatter forest trees oak birch grass flowers flora pumpkins density clipboard schematics mixed woods meadow";
            case LIGHTING -> "relight repair recalculation sky block light";
            case BIOME -> "setbiome generatebiome regen regenerate restore generator terrain column footprint formula expression";
            case INSPECT -> "target info analyze distribution registry metadata biome light chunk entity measure ruler distance pins";
            case CLEANUP -> "remove entities drops xp clear lag";
            default -> "";
        };
        StringBuilder words = new StringBuilder(tool.title).append(' ')
            .append(tool.railLabel)
            .append(' ')
            .append(tool.family.title)
            .append(' ')
            .append(ToolCatalog.description(tool))
            .append(' ')
            .append(keywords);
        for (Action action : ACTIONS.getOrDefault(tool, List.of())) {
            words.append(' ')
                .append(action.label)
                .append(' ')
                .append(String.join(" ", action.aliases));
        }
        return normalize(words.toString());
    }

    static {
        for (Mode mode : Mode.values()) {
            String aliases = switch (mode) {
                case VOLUME -> "fill volume";
                case TOP -> "top ceiling";
                case BOTTOM -> "bottom floor";
                default -> mode.name();
            };
            add(Tool.FILL, mode.name(), mode.title, aliases, s -> {
                s.replacing = false;
                s.fillMode = mode;
            });
        }
        add(Tool.FILL, "REPLACE", "Replace", "replace", s -> s.replacing = true);
        for (SurfaceMode mode : SurfaceMode.values()) {
            String aliases = switch (mode) {
                case DRAIN -> "drain remove";
                case STILL -> "still fix fixwater fixlava";
                case WATERFALL -> "waterfall pour";
                case EXTINGUISH -> "extinguish fire";
                case THAW -> "thaw melt ice remove snow";
                default -> mode.name();
            };
            add(Tool.SURFACE, mode.name(), mode.title, aliases, s -> s.surfaceMode = mode);
        }
        addLiquid("Fill water", "fill water", SurfaceMode.FILL, false);
        addLiquid("Fill lava", "fill lava", SurfaceMode.FILL, true);
        addLiquid("Waterfall", "waterfall pour water", SurfaceMode.WATERFALL, false);
        addLiquid("Lava fall", "waterfall pour lava fall", SurfaceMode.WATERFALL, true);
        for (EditorState.SolidMode mode : EditorState.SolidMode.values())
            add(Tool.SHAPE_SELECT, mode.name(), mode.title, mode.title, s -> s.setSolidMode(mode));
        for (EditorState.StackMode mode : EditorState.StackMode.values()) {
            String aliases = mode == EditorState.StackMode.LINE ? "line repeat duplicate" : mode.title;
            add(Tool.STACK, mode.name(), mode.title, aliases, s -> s.stackMode = mode);
        }
        for (BuildRequest.Formula.Mode mode : BuildRequest.Formula.Mode.values())
            add(Tool.DEFORM, mode.name(), mode.label, mode.label, s -> s.formulaMode = mode);
        for (BuildRequest.Vegetation.Plant plant : List
            .of(BuildRequest.Vegetation.Plant.WOODS, BuildRequest.Vegetation.Plant.MEADOW))
            add(
                Tool.VEGETATION,
                plant.name(),
                plant.title,
                plant == BuildRequest.Vegetation.Plant.WOODS ? "mixed woods forest" : "meadow",
                s -> {
                    s.scatter = false;
                    s.vegetation = plant;
                });
        add(
            Tool.PAINT,
            "SPHERE",
            "Sphere brush",
            "sphere brush volume ball carve terraform air",
            EditorState::sphereBrush);
        add(Tool.SMOOTH, "ERODE", "Erode", "erode erosion", s -> s.smoothIntent = Terrain.Intent.ERODE);
        add(Tool.SMOOTH, "BUILD_UP", "Build up", "up buildup", s -> s.smoothIntent = Terrain.Intent.BUILD_UP);
        add(Tool.SMOOTH, "KEEP", "Keep volume", "keep", s -> s.smoothIntent = Terrain.Intent.KEEP);
        for (Terrain.Mode mode : Terrain.Mode.values()) {
            if (mode == Terrain.Mode.SMOOTH) continue;
            String aliases = switch (mode) {
                case GRAVITY -> "gravity drop fall";
                case FLATTEN -> "flatten level plateau";
                case TERRACE -> "terrace terraces terracing step";
                case TALUS -> "talus erosion slope landslide";
                case ROUGHEN -> "roughen noise rough hills";
                case BLEND -> "blend grade grading foundation slope";
                case RIVERBED -> "riverbed river channel dry creek ravine";
                default -> mode.label;
            };
            add(Tool.SCULPT, mode.name(), mode.label, aliases, s -> s.sculptMode = mode);
        }
        for (BuildRequest.Erase.Mode mode : BuildRequest.Erase.Mode.values()) {
            String name = mode.name()
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ');
            add(Tool.ERASE, mode.name(), Character.toUpperCase(name.charAt(0)) + name.substring(1), name, s -> {
                if (s.eraseMode != mode) s.editPin = null;
                s.eraseMode = mode;
            });
        }
        for (BuildRequest.Flood.Mode mode : BuildRequest.Flood.Mode.values()) {
            String name = mode.name()
                .toLowerCase(Locale.ROOT);
            String aliases = mode == BuildRequest.Flood.Mode.MATCHING ? "matching replace connected" : name;
            String label = mode == BuildRequest.Flood.Mode.MATCHING ? "Replace connected"
                : Character.toUpperCase(name.charAt(0)) + name.substring(1);
            add(Tool.FLOOD, mode.name(), label, aliases, s -> {
                if (s.floodMode != mode) s.editPin = null;
                s.floodMode = mode;
            });
        }
        for (EditorState.LightMode mode : EditorState.LightMode.values())
            add(Tool.LIGHTING, mode.name(), mode.title + " light", mode.title, s -> s.lightMode = mode);
        add(Tool.INSPECT, "MEASURE", "Measure", "measure ruler distance pins", EditorState::startMeasuring);
        add(Tool.BIOME, "REGENERATE", "Regenerate", "regenerate restore", s -> s.regenerate = true);
        add(Tool.BIOME, "SET", "Set biome", "set setbiome", s -> s.regenerate = false);
        add(Tool.VEGETATION, "SCATTER", "Scatter", "scatter", s -> s.scatter = true);
        add(
            Tool.SHAPE,
            "ROAD",
            "Road / bridge deck",
            "road roads bridge bridges deck curbs",
            s -> s.setPathStyle(PathStyle.ROAD));
        add(
            Tool.SHAPE,
            "STAIRS",
            "Stairs and slabs",
            "stairs stair slabs slab steps stepped",
            s -> s.setPathStyle(PathStyle.STAIRS));
        add(
            Tool.SHAPE,
            "PROFILE",
            "Sweep profile",
            "profile sweep cross section",
            s -> s.setPathStyle(PathStyle.PROFILE));
        add(
            Tool.SHAPE,
            "SURFACE",
            "Ruled surface",
            "surface loft sheet profiles",
            s -> s.setPathStyle(PathStyle.SURFACE));
        add(Tool.SHAPE, "ARRAY", "Path array", "array repeat posts", s -> s.setPathStyle(PathStyle.ARRAY));
        add(Tool.SHAPE, "PIERS", "Bridge piers", "pier piers supports pillars", s -> {
            s.setPathStyle(PathStyle.ROAD);
            if (s.deck.pierSpacing() == 0) s.deck = new PathDeck(s.deck.radius(), s.deck.curbs(), 8);
        });
        add(Tool.SHAPE, "PATH", "Draw path", "path paths round", s -> s.setPathStyle(PathStyle.PATH));
        add(Tool.SHAPE, "CIRCLE", "Place circle", "circle disk disc", s -> {
            s.setPathMode(false);
            s.separateShapeXZ = false;
            s.setShapeType(Shape.Type.ELLIPSE);
            Shape shape = s.shape;
            s.shape = new Shape(
                shape.type(),
                shape.fill(),
                shape.anchor(),
                shape.width(),
                shape.height(),
                shape.width());
        });
        for (Shape.Type type : Shape.Type.values()) {
            String name = type.name()
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ');
            String aliases = switch (type) {
                case GABLE -> "gable gabled roof roofs pitched";
                case HIP -> "hip hipped roof roofs";
                case BARREL -> "barrel curved roof roofs";
                case SHED -> "shed monopitch sloped roof roofs";
                case ARCH -> "arch archway vault";
                case ARCADE -> "arcade arches viaduct aqueduct";
                case WINDOW_WALL -> "window windows wall facade openings";
                case DOOR_WALL -> "door doors doorway doorways wall facade openings";
                case SPIRAL -> "spiral staircase stairwell stairs winding";
                case SWITCHBACK -> "switchback staircase stairwell stairs landing";
                default -> name;
            };
            if (type.roof()) name += " roof";
            if (type.staircase()) name += " stairs";
            add(Tool.SHAPE, "PLACE_" + type.name(), "Place " + name, aliases, s -> {
                s.setPathMode(false);
                s.setShapeType(type);
            });
        }
        add(Tool.MOVE, "MIRROR_X", "Mirror X", "mirror flip", s -> s.moveTransform = s.moveTransform.mirrored(0));
        add(
            Tool.CLIPBOARD,
            "MIRROR_X",
            "Mirror paste X",
            "mirror flip",
            s -> s.pasteHistory.edit(() -> s.pasteTransform = s.pasteTransform.mirrored(0)));
        for (Tool tool : ToolPreferences.CATALOG) {
            INDEX.put(tool, buildIndex(tool));
            FAVORITES.put(tool.name(), new Result(tool, tool.name(), tool.title, s -> {}, Integer.MAX_VALUE));
        }
    }

    private static void addLiquid(String label, String aliases, SurfaceMode mode, boolean lava) {
        add(Tool.SURFACE, mode.name() + (lava ? "_LAVA" : "_WATER"), label, aliases, s -> {
            s.surfaceMode = mode;
            s.surfaceLava = lava;
        });
    }

    private static void add(Tool tool, String key, String label, String aliases, Consumer<EditorState> select) {
        String id = tool.name() + "." + key;
        if (FAVORITES.put(id, new Result(tool, id, label, select, 0)) != null)
            throw new IllegalStateException("Duplicate tool action " + id);
        ACTIONS.computeIfAbsent(tool, ignored -> new ArrayList<>())
            .add(new Action(id, label, List.of(normalize(aliases).split(" ")), select));
    }
}
