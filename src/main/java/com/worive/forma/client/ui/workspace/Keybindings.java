package com.worive.forma.client.ui.workspace;

/** The rebindable workspace actions, as rows of key chords the keybindings editor can show and change. */
public interface Keybindings {

    int size();

    String label(int row);

    /** Category the editor lists the row under. */
    String group(int row);

    /** Chord slots per row; more than one means the editor shows an alternate column. */
    int slots();

    /** Display name of the chord, or empty when the row has no such slot. */
    String chord(int row, int slot);

    /** Mouse and wheel chords are shown but cannot be rebound. */
    boolean editable(int row);

    boolean modified(int row);

    /** Label of the other action that already uses this chord, or null. */
    String conflict(int row, int code, int modifiers);

    /** Fixed workspace shortcuts cannot be replaced. */
    default boolean reserved(int code, int modifiers) {
        return false;
    }

    String describe(int code, int modifiers);

    /** Binds the chord to the slot and unbinds it from any other action. */
    void assign(int row, int slot, int code, int modifiers);

    void reset(int row);

    void resetAll();

    String file();
}
