package com.worive.forma.common.api;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Executes the editor's build requests for one world and owns that world's edit history. */
public interface BuildBackend {

    /** Empty when requests are permitted. Otherwise returns a reason suitable for the workspace. */
    String unavailable();

    boolean busy();

    /** Number of visited writes, including skipped cells. A null progress has no measurable total yet. */
    record Progress(long visited, long total) {}

    record Biome(int id, String name) {}

    /** Biomes the world can store, ordered by ID. */
    default List<Biome> biomes() {
        return Collections.emptyList();
    }

    default Progress progress() {
        return null;
    }

    /** Whether the accepted operation can still be stopped at a server-tick boundary. */
    default boolean canStop() {
        return false;
    }

    /** Request a stop. The original submit callback still reports the final result and history. */
    default boolean stop() {
        return false;
    }

    /**
     * Called on the editor thread. For an accepted request, delivers one completion or failure on that
     * thread while the world remains open. A rejected request returns false and does not invoke callbacks.
     */
    boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed);
}
