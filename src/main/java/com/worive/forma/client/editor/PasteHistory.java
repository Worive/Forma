package com.worive.forma.client.editor;

import java.util.ArrayDeque;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;

/** Local to one placement. The floating preview is a valid destination for Undo. */
public final class PasteHistory {

    private static final int LIMIT = 64;
    private final EditorState state;
    private final ArrayDeque<Pose> previous = new ArrayDeque<>();
    private final ArrayDeque<Pose> next = new ArrayDeque<>();
    private Pose gesture;
    private long revision;

    record Pose(BlockPos anchor, BlockTransform turn, BlockPos pivot) {}

    PasteHistory(EditorState state) {
        this.state = state;
    }

    Pose pose() {
        return new Pose(state.pasteAnchor, state.pasteTransform, state.frame.pivot());
    }

    void restore(Pose pose) {
        state.pasteReview = null;
        state.pasteAnchor = pose.anchor;
        state.pasteTransform = pose.turn;
        state.frame.restorePivot(pose.pivot);
    }

    public long revision() {
        return revision;
    }

    public void clear() {
        revision++;
        previous.clear();
        next.clear();
        gesture = null;
    }

    public void move(BlockPos anchor) {
        edit(() -> state.pasteAnchor = anchor);
    }

    public void edit(Runnable change) {
        Pose before = pose();
        change.run();
        if (gesture == null) remember(before);
    }

    /** Live ring turns and coordinate edits can publish many intermediate poses. */
    public void begin() {
        if (gesture == null) gesture = pose();
    }

    public void finish(boolean cancel) {
        if (gesture == null) return;
        Pose before = gesture;
        gesture = null;
        if (cancel) restore(before);
        else remember(before);
    }

    private void remember(Pose before) {
        if (before.equals(pose())) return;
        state.pasteReview = null;
        revision++;
        if (previous.size() == LIMIT) previous.removeFirst();
        previous.addLast(before);
        next.clear();
    }

    public boolean canNavigate(boolean undo) {
        return gesture == null && !(undo ? previous : next).isEmpty();
    }

    public void navigate(boolean undo) {
        if (!canNavigate(undo)) return;
        (undo ? next : previous).addLast(pose());
        restore((undo ? previous : next).removeLast());
        revision++;
    }
}
