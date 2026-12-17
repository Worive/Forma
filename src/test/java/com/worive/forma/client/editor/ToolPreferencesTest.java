package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Terrain;

public class ToolPreferencesTest {

    @Test
    public void loadingSurfacePaintAfterVolumeDoesNotLeaveVolumeEnabled() {
        EditorState state = new EditorState();
        state.tool(Tool.PAINT);
        state.material = new Material("Air", "minecraft:air", 0, null);
        String surface = ToolPreset.capture(state);
        state.paintVolume = true;
        String sphere = ToolPreset.capture(state);
        assertEquals(Tool.PAINT, ToolPreset.apply(surface, state, List.of(state.material)));
        assertFalse(state.paintVolume);
        assertEquals(Tool.PAINT, ToolPreset.apply(sphere, state, List.of(state.material)));
        assertTrue(state.paintVolume);
        assertEquals("minecraft:air", state.material.registry);
    }

    @Test
    public void formulasKeepTheirInputsButUseTheCurrentSiteAndRejectCorruptPresets() {
        EditorState state = new EditorState();
        state.tool = Tool.DEFORM;
        state.generateExpression = "width=4; x < width || z > 0";
        state.formulaBrush = true;
        state.brushSize = 9;
        state.generateHollow = true;
        assertTrue(ToolPreferences.canSavePreset(state));
        String saved = ToolPreset.capture(state);
        EditorState other = new EditorState();
        other.formulaMode = Formula.Mode.DISTORT;
        assertNull(ToolPreset.apply(saved + "!", other, List.of()));
        assertEquals(Formula.Mode.DISTORT, other.formulaMode);
        assertEquals(Tool.DEFORM, ToolPreset.apply(saved, other, List.of()));
        assertEquals(state.generateExpression, other.generateExpression);
        assertTrue(other.generateHollow && other.formulaBrush);
        assertEquals(9, other.brushSize);
        state.generateExpression = "width=;";
        assertFalse(ToolPreferences.canSavePreset(state));
        state.formulaMode = Formula.Mode.DISTORT;
        state.distortSeed = 912;
        assertEquals(Tool.DEFORM, ToolPreset.apply(ToolPreset.capture(state), other, List.of()));
        assertEquals(912, other.distortSeed);
    }

    @Test
    public void favoritesKeepPinOrderAndDiscardStaleAndDuplicateEntries() {
        List<List<Tool>> saves = new ArrayList<>();
        ToolHints hints = new ToolHints(List.of(), seen -> {});
        ToolPreferences prefs = new ToolPreferences(
            new String[0],
            slots -> {},
            hints,
            List.of(Tool.STACK, Tool.NONE, Tool.BOX, Tool.STACK),
            saves::add);
        assertEquals(List.of(Tool.STACK, Tool.BOX), prefs.favorites());
        prefs.toggleFavorite(Tool.NONE);
        prefs.toggleFavorite(Tool.STACK);
        prefs.toggleFavorite(Tool.STACK);
        assertEquals(List.of(List.of(Tool.BOX), List.of(Tool.BOX, Tool.STACK)), saves);
        ToolPreferences restored = new ToolPreferences(new String[0], slots -> {}, hints, saves.get(1), saves::add);
        assertEquals(prefs.favorites(), restored.favorites());
        assertTrue(hints.pending(Tool.STACK));
    }

    @Test
    public void paintPresetRestoresSurfaceStrength() {
        for (var mode : List
            .of(EditorState.PatternMode.DAMP, EditorState.PatternMode.SHADE, EditorState.PatternMode.OCCLUSION))
            checkStrengthPreset(mode);
    }

    private void checkStrengthPreset(EditorState.PatternMode mode) {
        EditorState source = new EditorState();
        source.tool(Tool.PAINT);
        source.material = new Material("Panel", "example:panel", 2, null);
        source.weightedFill = true;
        source.fillMix.add(new EditorState.MixEntry(source.material));
        source.patternMode = mode;
        source.clusterScale = 4;
        source.patternStrength(63);
        String preset = ToolPreset.capture(source);
        EditorState target = new EditorState();
        target.tool(Tool.PAINT);
        assertNull(ToolPreset.apply(preset.replace("|63|", "|101|"), target, List.of(source.material)));
        assertEquals(Tool.PAINT, ToolPreset.apply(preset, target, List.of(source.material)));
        assertEquals(source.outputPattern(), target.outputPattern());
    }

    @Test
    public void paintSlotsResolveOrderedModVariantsBeforeReplacingTheActiveOutput() {
        Material light = new Material("Panel", "example:panel", 2, null);
        Material dark = new Material("Panel", "example:panel", 13, null);
        EditorState source = new EditorState();
        source.tool(Tool.PAINT);
        source.material = light;
        source.brushSize = 9;
        source.brushFootprint = Brush.Footprint.CYLINDER;
        source.paintBuried = true;
        source.weightedFill = true;
        source.fillMix.add(new EditorState.MixEntry(light));
        source.fillMix.add(new EditorState.MixEntry(dark));
        source.fillMix.get(1).weight = 17;
        source.patternMode = EditorState.PatternMode.CLUSTERED;
        source.patternSeed = Long.MIN_VALUE;
        source.clusterScale = 12;
        String[][] disk = new String[1][];
        ToolPreferences prefs = new ToolPreferences(new String[0], slots -> disk[0] = slots);
        prefs.savePreset(0, source);
        for (int weight : new int[] { 0, 1000 }) {
            source.fillMix.get(1).weight = weight;
            assertFalse(ToolPreferences.canSavePreset(source));
            prefs.savePreset(0, source);
        }
        source.weightedFill = false;
        prefs.savePreset(1, source);
        prefs = new ToolPreferences(disk[0], slots -> {});

        EditorState target = new EditorState();
        target.tool(Tool.PAINT);
        target.material = dark;
        target.weightedFill = true;
        target.fillMix.add(new EditorState.MixEntry(dark));
        target.globalMask.blocks.add(new EditorState.MatchEntry(light));
        target.gradientFrom = new BlockPos(1, 2, 3);
        target.gradientTo = new BlockPos(4, 5, 6);
        target.gradientPicking = 2;
        String before = ToolPreset.capture(target);
        assertNull(prefs.loadPreset(0, target, List.of()));
        EditorState sampled = new EditorState();
        assertEquals(Tool.PAINT, prefs.loadPreset(0, sampled, List.of(light)));
        assertEquals(dark.block(), sampled.fillMix.get(1).material.block());
        List<Material> catalog = List.of(dark, light);
        String saved = disk[0][0];
        assertNull(ToolPreset.apply(saved + "0x", target, catalog));
        assertNull(ToolPreset.apply(saved.substring(0, saved.lastIndexOf('|')), target, catalog));
        assertNull(ToolPreset.apply(saved.replace("|13|17", "|2|17"), target, catalog));
        assertEquals(before, ToolPreset.capture(target));
        assertEquals(2, target.gradientPicking);
        assertEquals(Tool.PAINT, prefs.loadPreset(0, target, catalog));
        assertEquals(saved, ToolPreset.capture(target));
        assertTrue(target.fillMixStarted);
        assertEquals(light, target.fillMix.get(0).material);
        assertEquals(dark, target.fillMix.get(1).material);
        assertEquals(17, target.fillMix.get(1).weight);
        assertNull(target.gradientFrom);
        assertNull(target.gradientTo);
        assertEquals(0, target.gradientPicking);
        assertEquals(Tool.PAINT, prefs.loadPreset(1, target, catalog));
        assertFalse(target.weightedFill);
        assertFalse(target.fillMixStarted);
        assertTrue(target.fillMix.isEmpty());
        assertEquals(light, target.material);
        assertEquals(light, target.globalMask.blocks.get(0).material);
    }

    @Test
    public void sculptPresetsRememberFalloffAndLoadLegacyRound() {
        EditorState state = new EditorState();
        state.tool(Tool.SCULPT);
        String legacy = ToolPreset.capture(state);
        state.sculptFalloff = Terrain.Falloff.LINEAR;
        String preset = ToolPreset.capture(state);
        state.sculptTaper = 36;
        String tapered = ToolPreset.capture(state);
        assertEquals(Tool.SCULPT, ToolPreset.apply(legacy, state, List.of()));
        assertEquals(100, state.sculptTaper);
        assertEquals(Tool.SCULPT, ToolPreset.apply(tapered, state, List.of()));
        assertEquals(36, state.sculptTaper);
        assertNull(ToolPreset.apply(legacy + "|SOFT|0", state, List.of()));
        assertNull(ToolPreset.apply(legacy + "|SOFT|101", state, List.of()));
        assertEquals(36, state.sculptTaper);
        assertEquals(Terrain.Falloff.LINEAR, state.sculptFalloff);
        assertEquals(Tool.SCULPT, ToolPreset.apply(legacy, state, List.of()));
        assertEquals(Terrain.Falloff.ROUND, state.sculptFalloff);
        state.sculptTaper = 23;
        assertEquals(Tool.SCULPT, ToolPreset.apply(preset, state, List.of()));
        assertEquals(100, state.sculptTaper);
        assertEquals(Terrain.Falloff.LINEAR, state.sculptFalloff);
        assertNull(ToolPreset.apply(legacy + "|unknown", state, List.of()));
        assertEquals(Terrain.Falloff.LINEAR, state.sculptFalloff);
    }

    @Test
    public void smoothIntentRoundTripsAndOldBrushPresetsHavePredictableDefaults() {
        EditorState state = new EditorState();
        state.tool(Tool.SMOOTH);
        state.smoothIntent = Terrain.Intent.BUILD_UP;
        String smooth = ToolPreset.capture(state);
        state.smoothIntent = Terrain.Intent.ERODE;
        assertEquals(Tool.SMOOTH, ToolPreset.apply(smooth, state, List.of()));
        assertEquals(Terrain.Intent.BUILD_UP, state.smoothIntent);
        assertEquals(Tool.SMOOTH, ToolPreset.apply(smooth.substring(0, smooth.lastIndexOf('|')), state, List.of()));
        assertEquals(Terrain.Intent.KEEP, state.smoothIntent);
        Material block = new Material("Panel", "example:panel", 9, null);
        state.weightedFill = true;
        state.fillMix.add(new EditorState.MixEntry(block));
        String old = "PAINT|example:panel|9|3|SPHERE|true|4|RAISE|2|false";
        assertEquals(Tool.PAINT, ToolPreset.apply(old, state, List.of(block)));
        assertFalse(state.weightedFill);
        assertTrue(state.fillMix.isEmpty());
        assertEquals(block, state.material);
        assertEquals(Brush.Footprint.SPHERE, state.brushFootprint);
    }

    @Test
    public void deckPresetsResolveBothMaterialsBeforeApplyingAndLegacyPathsStayRound() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        String round = ToolPreset.capture(state);
        state.deck = new PathDeck(3, true);
        state.deckEdge = new Material("Spruce", "minecraft:planks", 1, null);
        String deck = ToolPreset.capture(state);
        EditorState restored = new EditorState();
        assertNull(ToolPreset.apply(deck, restored, List.of(state.material)));
        assertNull(restored.deck);
        assertEquals(Tool.SHAPE, ToolPreset.apply(deck, restored, List.of(state.material, state.deckEdge)));
        assertEquals(state.deck, restored.deck);
        assertEquals(state.deckEdge, restored.deckEdge);
        assertEquals(Tool.SHAPE, ToolPreset.apply(round, restored, List.of(state.material)));
        assertNull(restored.deck);
        assertNull(restored.deckEdge);
    }

    @Test
    public void roofPresetsPreserveTheSpanAndIndependentRidgeLength() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        for (Shape.Type type : List.of(Shape.Type.GABLE, Shape.Type.HIP, Shape.Type.BARREL, Shape.Type.SHED)) {
            state.setShapeType(type);
            EditorState restored = new EditorState();
            assertEquals(Tool.SHAPE, ToolPreset.apply(ToolPreset.capture(state), restored, List.of()));
            assertEquals(state.shape, restored.shape);
            assertTrue(restored.separateShapeXZ);
        }
    }

    @Test
    public void wallSettingsRoundTripIncludingASingleOpening() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        for (Shape.Type type : List.of(Shape.Type.WINDOW_WALL, Shape.Type.DOOR_WALL)) {
            state.setShapeType(type);
            for (int count : new int[] { 1, Shape.MAX_BAYS }) {
                state.shape = state.shape.withBays(count);
                EditorState restored = new EditorState();
                String preset = ToolPreset.capture(state);
                assertEquals(Tool.SHAPE, ToolPreset.apply(preset, restored, List.of()));
                assertEquals(state.shape, restored.shape);
                assertTrue(restored.separateShapeXZ);
                assertNull(ToolPreset.apply(preset.substring(0, preset.lastIndexOf('|')), restored, List.of()));
                assertEquals(state.shape, restored.shape);
            }
        }
    }

    @Test
    public void arcadeBaysRoundTripWithAndWithoutDeckSettingsAndLegacySlotsStillLoad() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setShapeType(Shape.Type.ARCADE);
        state.shape = state.shape.withBays(7);
        EditorState restored = new EditorState();
        for (boolean deck : new boolean[] { false, true }) {
            state.deck = deck ? new PathDeck(2, true) : null;
            String saved = ToolPreset.capture(state);
            assertEquals(Tool.SHAPE, ToolPreset.apply(saved, restored, List.of()));
            assertEquals(state.shape, restored.shape);
            assertEquals(state.deck, restored.deck);
            assertNull(ToolPreset.apply(saved.substring(0, saved.length() - 1) + "0", restored, List.of()));
            assertEquals(state.shape, restored.shape);
        }
        String old = "SHAPE||0|BOX|SOLID|BASE_CENTER|3|3|3|false|false|0|false|false";
        assertEquals(Tool.SHAPE, ToolPreset.apply(old, restored, List.of()));
        assertEquals(Shape.Type.BOX, restored.shape.type());
    }

    @Test
    public void presetsRoundTripWithoutTargetsAndPreserveSettingsWhenTheMaterialIsMissing() {
        EditorState state = new EditorState();
        Material glass = new Material("Glass", "minecraft:glass", 0, null);
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.path = new BlockPath(4, BlockPath.Curve.SAG, true, 40, true, true);
        state.pathPoints = List.of(new EditorState.PathPin(new BlockPos(2, 3, 5)));
        state.material = glass;
        String preset = ToolPreset.capture(state);
        EditorState restored = new EditorState();
        restored.brushSize = 14;
        assertNull(ToolPreset.apply(preset, restored, List.of()));
        assertFalse(restored.pathMode);
        assertEquals(14, restored.brushSize);
        assertEquals(Tool.SHAPE, ToolPreset.apply(preset, restored, List.of(glass)));
        assertEquals(state.path, restored.path);
        assertEquals(glass, restored.material);
        assertTrue(restored.pathPoints.isEmpty());
    }

    @Test
    public void copiedPathAndPierPresetsCarrySettingsWithoutTheClipboard() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        EditorState restored = new EditorState();
        for (EditorState.PathStyle style : List
            .of(EditorState.PathStyle.PROFILE, EditorState.PathStyle.ARRAY, EditorState.PathStyle.ROAD)) {
            state.setPathStyle(style);
            if (state.deck != null) state.deck = new PathDeck(2, true, 11);
            state.arraySpacing = 7;
            state.followPath = style == EditorState.PathStyle.ARRAY;
            assertEquals(Tool.SHAPE, ToolPreset.apply(ToolPreset.capture(state), restored, List.of()));
            assertEquals(style, restored.pathStyle());
            assertEquals(state.deck, restored.deck);
            if (restored.copyPath()) assertEquals(7, restored.arraySpacing);
            assertEquals(state.followPath, restored.followPath);
            assertNull(restored.pathSource);
        }
    }
}
