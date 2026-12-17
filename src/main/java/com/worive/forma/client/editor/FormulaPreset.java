package com.worive.forma.client.editor;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;

/** Portable operation settings. A new site supplies its own selection, mask and output palette. */
public final class FormulaPreset {

    private static final String PREFIX = "Forma/";
    private static final int MAX_CODE = 1200;

    /** Only operation settings travel. Selection, palette and world data stay at the destination. */
    public static String share(EditorState state) {
        if (state.tool != Tool.DEFORM || !valid(state)) throw new IllegalArgumentException("Invalid formula settings");
        return PREFIX + capture(state);
    }

    /** Parse into a separate draft. Require the exact versioned encoding produced by share. */
    public static EditorState preview(String code) {
        if (code == null || code.length() > MAX_CODE) return null;
        String token = code.trim();
        if (!token.startsWith(PREFIX + "DEFORM|1|")) return null;
        EditorState draft = new EditorState();
        draft.tool(Tool.DEFORM);
        try {
            if (apply(
                token.substring(PREFIX.length())
                    .split("[|]", -1),
                draft) && token.equals(share(draft))) return draft;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        return null;
    }

    public static void load(EditorState draft, EditorState state) {
        if (state.tool != Tool.DEFORM || draft.tool != Tool.DEFORM
            || !valid(draft)
            || !apply(capture(draft).split("[|]", -1), state))
            throw new IllegalArgumentException("Invalid formula settings");
    }

    private FormulaPreset() {}

    static boolean valid(EditorState state) {
        if (state.distorting()) return !state.invalidDistortSeed && state.distort()
            .valid();
        try {
            Expression.compile(state.expression());
            return true;
        } catch (Expression.SyntaxError invalid) {
            return false;
        }
    }

    static String capture(EditorState state) {
        String target = state.formulaBrush ? state.brushFootprint.name() : "SELECTION";
        String settings = state.distorting()
            ? state.distortScale + "|" + state.distortStrength + "|" + state.distortSeed
            : state.coordinates.name() + "|"
                + (state.generating() && state.generateHollow ? "1" : "0")
                + "|"
                + Base64.getEncoder()
                    .encodeToString(
                        state.expression()
                            .getBytes(StandardCharsets.UTF_8));
        return "DEFORM|1|" + state.formulaMode
            .name() + "|" + target + "|" + (state.formulaBrush ? state.brushSize : 0) + "|" + settings;
    }

    static boolean apply(String[] parts, EditorState state) {
        if (parts.length != 8 || !"1".equals(parts[1])) return false;
        Formula.Mode mode = Formula.Mode.valueOf(parts[2]);
        Brush.Footprint brush = "SELECTION".equals(parts[3]) ? null : Brush.Footprint.valueOf(parts[3]);
        int size = Integer.parseInt(parts[4]);
        if (brush == null ? size != 0 : size < 1 || size > Brush.MAX_SIZE) return false;
        if (mode == Formula.Mode.DISTORT) {
            Distort noise = new Distort(
                Integer.parseInt(parts[5]),
                Integer.parseInt(parts[6]),
                Integer.parseInt(parts[7]));
            if (!noise.valid()) return false;
            state.distortScale = noise.scale();
            state.distortStrength = noise.strength();
            state.distortSeed = noise.seed();
            state.invalidDistortSeed = false;
        } else {
            Expression.Coordinates coords = Expression.Coordinates.valueOf(parts[5]);
            if (!"0".equals(parts[6]) && !"1".equals(parts[6]) || parts[7].length() > Expression.MAX_LENGTH * 4)
                return false;
            String source = new String(
                Base64.getDecoder()
                    .decode(parts[7]),
                StandardCharsets.UTF_8);
            Expression.compile(source);
            state.coordinates = coords;
            if (mode == Formula.Mode.GENERATE) {
                state.generateExpression = source;
                state.generateHollow = "1".equals(parts[6]);
            } else state.deformExpression = source;
        }
        state.formulaControlsOnly = mode != Formula.Mode.DISTORT;
        state.formulaMode = mode;
        state.formulaBrush = brush != null;
        if (brush != null) {
            state.brushFootprint = brush;
            state.brushSize = size;
        }
        return true;
    }
}
