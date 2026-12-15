package com.worive.forma.client.editor;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.worive.forma.client.editor.EditorState.Operation;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;
import com.worive.forma.common.core.SelectionShapes;

/** A held Wand samples the stroke and combines against the untouched selection. */
public final class WandGesture {

    @FunctionalInterface
    public interface Search {

        Set<BlockPos> find(Set<BlockPos> seeds, int range, int gap);
    }

    private final Set<BlockPos> samples = new LinkedHashSet<>();
    private final int range;
    private final Operation initialOperation;
    private final Search search;
    private int gap;
    private Operation operation;
    private int searchedSamples, searchedGap, matches;
    private Operation combined;
    private long combinedRevision;
    private List<Cuboid> boxes;
    private Selection preview;
    private List<BlockVariant> materials;

    public WandGesture(EditorState state, BlockPos seed, Search search) {
        samples.add(seed);
        this.search = search;
        range = state.wandRange;
        gap = state.wandGap;
        initialOperation = operation = state.operation;
    }

    public void sample(BlockPos point) {
        if (point != null && samples.size() < SelectionShapes.MAX_CONNECTED && samples.add(point)) materials = null;
    }

    public void scroll(int wheelSteps) {
        gap = Math.max(0, Math.min(SelectionShapes.MAX_GAP, gap + wheelSteps));
    }

    public void modifiers(boolean shift, boolean alt) {
        operation = shift ? alt ? Operation.INTERSECT : Operation.ADD : alt ? Operation.SUBTRACT : initialOperation;
    }

    /** Coalesce motion until the next frame or release. Modifier changes reuse the connected component. */
    public void refresh(Selection original) {
        if (boxes == null || samples.size() != searchedSamples || gap != searchedGap) {
            Set<BlockPos> found = search.find(samples, range, gap);
            matches = found.size();
            boxes = SelectionShapes.merge(found);
            searchedSamples = samples.size();
            searchedGap = gap;
            combined = null;
        }
        if (combined == operation && combinedRevision == original.revision()) return;
        preview = new Selection();
        if (operation != Operation.REPLACE) preview.copyFrom(original);
        operation.apply(preview, boxes);
        combined = operation;
        combinedRevision = original.revision();
    }

    public Selection preview() {
        return preview;
    }

    public List<BlockVariant> materials(Function<BlockPos, BlockVariant> read) {
        if (materials == null) {
            Set<BlockVariant> unique = new LinkedHashSet<>();
            for (BlockPos point : samples) {
                BlockVariant block = read.apply(point);
                if (block != null) unique.add(block);
            }
            materials = List.copyOf(unique);
        }
        return materials;
    }

    public int samples() {
        return samples.size();
    }

    public int range() {
        return range;
    }

    public int gap() {
        return gap;
    }

    public Operation operation() {
        return operation;
    }

    public int matches() {
        return matches;
    }
}
