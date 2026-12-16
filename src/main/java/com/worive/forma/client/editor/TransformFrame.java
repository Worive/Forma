package com.worive.forma.client.editor;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;

/** Client transform controls. Commits still use an ordinary center turn and an integer translation. */
public final class TransformFrame {

    private static final BlockPos ZERO = new BlockPos(0, 0, 0);
    public boolean local;
    public boolean picking;
    /** Source-relative, so a moving or mirrored piece carries its pivot with it. Null keeps the geometric center. */
    private BlockPos pivot;

    public void center() {
        picking = false;
        pivot = null;
    }

    BlockPos pivot() {
        return pivot;
    }

    void restorePivot(BlockPos value) {
        picking = false;
        pivot = value;
    }

    public boolean custom() {
        return pivot != null;
    }

    public void pick(Cuboid source, BlockTransform turn, BlockPos landed) {
        BlockPos cell = turn.source(landed, source);
        if (!source.contains(cell.x, cell.y, cell.z)) return;
        pivot = cell.add(source.min.times(-1));
        picking = false;
    }

    public BlockPos landed(Cuboid source, BlockTransform turn) {
        if (pivot == null) return null;
        BlockPos cell = source.min.add(pivot);
        if (!source.contains(cell.x, cell.y, cell.z)) return null;
        return turn.apply(cell, source);
    }

    /** Keep a picked world cell until the drag cuts it away. */
    public void resized(Cuboid before, Cuboid after, BlockTransform turn) {
        BlockPos fixed = landed(before, turn);
        center();
        if (fixed != null) pick(after, turn, fixed);
    }

    /** Exact integer compensation also when swapping axes with different parity. */
    private BlockPos compensation(Cuboid source, BlockTransform before, BlockTransform after) {
        if (pivot == null || source == null) return ZERO;
        BlockPos fixed = landed(source, before);
        return fixed == null ? ZERO : fixed.add(landed(source, after).times(-1));
    }

    public void turn(EditorState state, BlockClipboard paste, BlockTransform next) {
        if (paste != null) {
            state.pasteHistory.edit(() -> {
                if (state.pasteAnchor != null && pivot != null) {
                    Cuboid span = paste.span(state.pasteAnchor);
                    state.pasteAnchor = state.pasteAnchor.add(compensation(span, state.pasteTransform, next));
                }
                state.pasteTransform = next;
            });
        } else if (state.tool == Tool.SHAPE && !state.editingSection() && state.shapePin != null && !state.pathMode) {
            if (pivot != null) {
                Cuboid span = state.shape.bounds(state.shapePin);
                state.shapePin = state.shapePin.add(compensation(span, state.shapeTurn, next));
            }
            state.shapeTurn = next;
        } else if (state.tool == Tool.MOVE) {
            if (pivot != null && state.selection.count() > 0) {
                Cuboid span = Cuboid.span(state.selection.outlines());
                BlockPos delta = compensation(span, state.moveTransform, next);
                BlockPos shifted = state.moveOffset == null ? delta : state.moveOffset.add(delta);
                state.moveOffset = ZERO.equals(shifted) ? null : shifted;
            }
            state.moveTransform = next;
        }
    }

    /** Signed, one-based local axis corresponding to this world axis. */
    public static int component(BlockTransform axes, int world) {
        return world == 0 ? axes.x() : world == 1 ? axes.y() : axes.z();
    }

    public int worldAxis(BlockTransform turn, int axis) {
        if (!local) return axis;
        for (int i = 0; i < 3; i++) if (Math.abs(component(turn, i)) == axis + 1) return i;
        throw new IllegalArgumentException("Invalid axis");
    }

    public int direction(BlockTransform turn, int world) {
        return local ? Integer.signum(component(turn, world)) : 1;
    }

    public BlockTransform rotated(BlockTransform turn, int axis, int sign) {
        int world = worldAxis(turn, axis);
        return turn.rotated(world, sign * direction(turn, world));
    }
}
