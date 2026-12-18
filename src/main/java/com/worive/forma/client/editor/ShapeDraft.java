package com.worive.forma.client.editor;

import java.util.List;
import java.util.Set;

import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.Symmetry;

/** Rebuild the last shape preview from parameters and pins, without holding another copy of its cells. */
record ShapeDraft(Shape shape, ShapeRepeat repeat, boolean separate, BlockPos pin, BlockTransform turn,
    Material material, boolean pathMode, BlockPath path, List<EditorState.PathPin> points, int focus, PathDeck deck,
    Material edge, Symmetry symmetry, boolean clipped, long selectionRevision, Set<BlockPos> air, BuildSection section,
    Cuboid detached, Material trim) {

    ShapeDraft(EditorState state, Set<BlockPos> air) {
        this(
            state.shape,
            state.pathMode ? ShapeRepeat.SINGLE : state.shapeRepeat,
            state.separateShapeXZ,
            state.shapePin,
            state.shapeTurn,
            state.material,
            state.pathMode,
            state.path,
            List.copyOf(state.pathPoints),
            state.focusedPin,
            state.deck,
            state.deckEdge,
            state.symmetry,
            state.clipsShape() && !state.groupingShape(),
            state.selection.revision(),
            air,
            state.section(),
            state.detached,
            state.supportsTrim() ? state.shapeTrim : null);
    }

    boolean clippedSelectionChanged(EditorState state) {
        return clipped && selectionRevision != state.selection.revision();
    }

    void restore(EditorState state) {
        state.clearShape();
        restoreVisible(state);
    }

    void restoreVisible(EditorState state) {
        state.setSection(section);
        if (!pathMode) state.shapeRepeat = repeat;
        state.openedGroup = section != null || repeat.active() || detached != null;
        state.reopened = this;
        state.detached = detached;

        state.shapePin = pin;
        state.shapeTurn = turn;
        if (section == null) {
            state.shape = shape;
            state.separateShapeXZ = separate;
            state.material = material;
            state.path = path;
            state.copyStyle = null;
            state.deck = deck;
            state.deckEdge = edge;
            if (!pathMode) state.shapeTrim = trim;
        }
        state.pathMode = pathMode;
        state.pathPoints = points;
        state.focusedPin = focus;
        state.symmetry = symmetry;
        if (clipped != state.clipsShape()) state.toggleShapeClipping();
        state.revisingShape = true;
        state.revisionAir = air;
    }
}
