package com.worive.forma.client;

import java.util.ArrayDeque;
import java.util.Deque;

import com.worive.forma.common.api.WorldControlBackend;
import com.worive.forma.common.api.WorldControlBackend.Change;
import com.worive.forma.common.api.WorldControlBackend.Operation;
import com.worive.forma.common.api.WorldControls;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.api.WorldProperties.Weather;

/** Keeps the world controls in sync and debounces time changes on the client thread. */
public final class EditorWorldControls implements WorldControls {

    private static final long TIME_DEBOUNCE_NANOS = 250_000_000L;

    private final WorldControlBackend session;
    private final Deque<Change> changes = new ArrayDeque<>();
    private WorldProperties properties;
    private String propertiesError = "";
    private long nextPropertiesRead;
    private int draftTime = -1;
    private int pendingTime = -1;
    private long applyTimeAfter;

    public EditorWorldControls(WorldControlBackend session) {
        this.session = session;
    }

    @Override
    public String unavailable() {
        return session.controlsUnavailable();
    }

    @Override
    public WorldProperties properties() {
        return properties;
    }

    @Override
    public boolean ready() {
        return properties != null && unavailable().isEmpty();
    }

    @Override
    public String propertiesError() {
        return propertiesError;
    }

    @Override
    public void refreshProperties() {
        if (unavailable().isEmpty() && session.idle()
            && changes.isEmpty()
            && (nextPropertiesRead == 0 || System.nanoTime() - nextPropertiesRead >= 0)) {
            submitProperties(new Change(-1, Operation.READ, 0), true);
        }
    }

    @Override
    public int displayedTime() {
        if (draftTime >= 0) return draftTime;
        if (!changes.isEmpty()) {
            for (var pending = changes.descendingIterator(); pending.hasNext();) {
                int ticks = pending.next()
                    .time();
                if (ticks >= 0) return ticks;
            }
        }
        if (pendingTime >= 0) return pendingTime;
        return properties == null ? 0 : properties.time();
    }

    @Override
    public void setTime(int ticks) {
        draftTime = ticks;
        applyTimeAfter = System.nanoTime() + TIME_DEBOUNCE_NANOS;
    }

    @Override
    public void toggleDaylight() {
        changeProperties(Operation.DAYLIGHT, 0);
    }

    @Override
    public void setWeather(Weather weather) {
        changeProperties(Operation.SET_WEATHER, weather.ordinal());
    }

    @Override
    public void toggleWeather() {
        changeProperties(Operation.WEATHER, 0);
    }

    @Override
    public void toggleEnvironment() {
        changeProperties(Operation.ENVIRONMENT, 0);
    }

    @Override
    public void toggleGravity() {
        changeProperties(Operation.GRAVITY, 0);
    }

    @Override
    public void toggleFlow() {
        changeProperties(Operation.FLOW, 0);
    }

    @Override
    public void toggleFire() {
        changeProperties(Operation.FIRE, 0);
    }

    @Override
    public void setRandomTickSpeed(int attempts) {
        changeProperties(Operation.RANDOM_TICKS, attempts);
    }

    private void changeProperties(Operation operation, int value) {
        if (!ready()) return;
        changes.addLast(new Change(draftTime, operation, value));
        draftTime = -1;
        submitNextChange();
    }

    private void submitNextChange() {
        Change next = changes.peekFirst();
        if (next == null || session.busy()) return;
        if (submitProperties(next, false)) {
            pendingTime = next.time();
            changes.removeFirst();
        }
    }

    private boolean submitProperties(Change change, boolean refresh) {
        nextPropertiesRead = System.nanoTime() + 500_000_000L;
        boolean submitted = session.submit(change, refresh, result -> {
            pendingTime = -1;
            properties = result;
            propertiesError = "";
        }, () -> {
            pendingTime = -1;
            propertiesError = "Could not update world properties";
        });
        if (!submitted) propertiesError = "World is busy";
        return submitted;
    }

    public void update() {
        if (draftTime < 0 && changes.isEmpty()) return;
        if (!unavailable().isEmpty()) {
            draftTime = -1;
            changes.clear();
        } else if (!changes.isEmpty()) {
            submitNextChange();
        } else if (!session.busy() && System.nanoTime() - applyTimeAfter >= 0) {
            changeProperties(Operation.READ, 0);
        }
    }
}
