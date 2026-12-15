package com.worive.forma.common.api;

/**
 * Server snapshot. Time is measured in ticks since the start of the current Minecraft day. Gravity and flow report
 * whether falling blocks and liquids are held in place. Random tick speed is the number of attempts per active
 * section each server tick.
 */
public record WorldProperties(int time, boolean frozen, Weather weather, boolean weatherStopped,
    boolean environmentDisabled, boolean gravityStopped, boolean flowStopped, boolean fireStopped,
    int randomTickSpeed) {

    public static final int TICKS_PER_DAY = 24_000;
    public static final int DEFAULT_RANDOM_TICKS = 3;
    public static final int MAX_RANDOM_TICKS = 64;

    public enum Weather {
        CLEAR,
        RAIN,
        STORM
    }
}
