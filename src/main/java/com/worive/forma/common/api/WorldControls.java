package com.worive.forma.common.api;

import com.worive.forma.common.api.WorldProperties.Weather;

/** Time, weather, environment, and physics controls for the world open in the editor. */
public interface WorldControls {

    /** Empty when the controls are permitted. Otherwise returns a reason suitable for the workspace. */
    String unavailable();

    /** The latest server snapshot, or null before the first read completes. */
    WorldProperties properties();

    String propertiesError();

    /** Whether a snapshot is available and changes are permitted. */
    boolean ready();

    void refreshProperties();

    /** The time to show, including a pending or debounced change that the server has not applied yet. */
    int displayedTime();

    void setTime(int ticks);

    void toggleDaylight();

    void setWeather(Weather weather);

    void toggleWeather();

    void toggleEnvironment();

    void toggleGravity();

    void toggleFlow();

    void toggleFire();

    /** Sets the attempts per active section per server tick. Zero pauses random block ticks. */
    void setRandomTickSpeed(int attempts);
}
