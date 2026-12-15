package com.worive.forma.common.api;

import com.worive.forma.common.core.BlockClipboard;

/**
 * Returns the current timeline even when an operation is refused. A null clipboard keeps the previous copy.
 * The changed flag reports whether an edit wrote any world state, including a partial edit.
 */
public record BuildResult(String message, BuildTimeline timeline, BlockClipboard clipboard, boolean placementChanged,
    Outcome outcome) {

    public enum Outcome {
        COMPLETED,
        UNCHANGED,
        BLOCKED,
        STOPPED,
        PARTIAL
    }

    public BuildResult(String message, BuildTimeline timeline, BlockClipboard clipboard, boolean placementChanged) {
        this(message, timeline, clipboard, placementChanged, Outcome.COMPLETED);
    }

    public BuildResult(String message, BuildTimeline timeline, BlockClipboard clipboard) {
        this(message, timeline, clipboard, false);
    }
}
