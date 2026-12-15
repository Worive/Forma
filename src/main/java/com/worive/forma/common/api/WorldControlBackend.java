package com.worive.forma.common.api;

import java.util.function.Consumer;

/** Exchanges world-property commands and snapshots with the logical server. */
public interface WorldControlBackend {

    enum Operation {
        READ,
        DAYLIGHT,
        SET_WEATHER,
        WEATHER,
        ENVIRONMENT,
        GRAVITY,
        FLOW,
        FIRE,
        RANDOM_TICKS
    }

    /** A debounced time edit can be sent together with the next control action. */
    record Change(int time, Operation operation, int value) {}

    String controlsUnavailable();

    boolean idle();

    boolean busy();

    boolean submit(Change change, boolean refresh, Consumer<WorldProperties> complete, Runnable failed);
}
