package com.worive.forma.common.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Immutable view of the edit history, with position zero before the first retained action. */
public final class BuildTimeline {

    public static final BuildTimeline EMPTY = new BuildTimeline(Collections.emptyList(), 0, -1);

    /** Saved build descriptions travel only when requested. Only one selected build includes its original air. */
    public record Design(long id, String recipe, List<BlockPos> air) {

        public Design {
            air = List.copyOf(air);
        }
    }

    public final List<Design> designs;
    public final List<Entry> entries;
    public final int position;
    private final int interruptedAction;

    public BuildTimeline(List<Entry> entries, int position, int interruptedAction) {
        this(entries, position, interruptedAction, List.of());
    }

    public BuildTimeline(List<Entry> entries, int position, int interruptedAction, List<Design> designs) {
        this.designs = List.copyOf(designs);
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        this.position = position;
        this.interruptedAction = interruptedAction;
    }

    public int undoTarget() {
        return interruptedAction == position ? position : position - 1;
    }

    public int redoTarget() {
        return interruptedAction >= 0 && interruptedAction == position - 1 ? position : position + 1;
    }

    /** History still has work to replay in the redo direction. */
    public boolean interruptedRedo() {
        return interruptedAction >= 0 && interruptedAction == position;
    }

    public boolean interrupted() {
        return interruptedAction >= 0;
    }

    public boolean replaysForward(int target) {
        return target > position || target == position && interrupted() && !interruptedRedo();
    }

    public boolean canNavigate(int target) {
        return target >= 0 && target <= entries.size() && (target != position || interrupted());
    }

    public static final class Entry {

        // The label also travels to older clients. Session hints never enter the stored history.
        private static final String SESSION = " · Session only";

        public Entry forSession() {
            return new Entry(label + SESSION, blocks, entities, bounds);
        }

        public boolean sessionOnly() {
            return label.endsWith(SESSION);
        }

        public final String label;
        public final int blocks;
        public final int entities;
        /** World bounds of the changed blocks, or null when the entry changed none or they are unknown. */
        public final Cuboid bounds;

        public Entry(String label, int blocks) {
            this(label, blocks, 0);
        }

        public Entry(String label, int blocks, int entities) {
            this(label, blocks, entities, null);
        }

        public Entry(String label, int blocks, int entities, Cuboid bounds) {
            this.label = label;
            this.blocks = blocks;
            this.entities = entities;
            this.bounds = bounds;
        }
    }
}
