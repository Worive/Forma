package com.worive.forma.client.ui.core;

/** What a pointer drag carries and how its ghost looks. {@code click} runs when the press ends without a drag. */
public record Drag(Object payload, Object icon, String label, Runnable click) {

    public Drag(Object payload, Object icon, String label) {
        this(payload, icon, label, null);
    }
}
