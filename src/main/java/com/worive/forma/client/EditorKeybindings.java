package com.worive.forma.client;

import java.util.List;
import java.util.function.IntSupplier;

import com.worive.forma.client.ui.workspace.Keybindings;
import com.worive.forma.client.ui.workspace.Workspace.Shortcut;

/** Lets the workspace edit {@link EditorShortcut} bindings and keeps its shortcut menus in step. */
final class EditorKeybindings implements Keybindings {

    private final EditorShortcut[] actions = EditorShortcut.actions();
    private final List<Shortcut> catalog;
    private final IntSupplier toggleKey;

    EditorKeybindings(List<Shortcut> catalog, IntSupplier toggleKey) {
        this.catalog = catalog;
        this.toggleKey = toggleKey;
    }

    private void changed() {
        EditorShortcut.refresh(catalog, toggleKey.getAsInt());
    }

    @Override
    public int size() {
        return actions.length;
    }

    @Override
    public String label(int row) {
        return actions[row].label();
    }

    @Override
    public String group(int row) {
        return actions[row].group();
    }

    @Override
    public int slots() {
        int slots = 1;
        for (EditorShortcut action : actions) slots = Math.max(slots, action.slots());
        return slots;
    }

    @Override
    public String chord(int row, int slot) {
        return slot < actions[row].slots() ? actions[row].chordName(slot) : "";
    }

    @Override
    public boolean editable(int row) {
        return actions[row].editable();
    }

    @Override
    public boolean modified(int row) {
        return actions[row].modified();
    }

    @Override
    public String conflict(int row, int code, int modifiers) {
        EditorShortcut other = actions[row].conflict(code, modifiers);
        return other == null ? null : other.label();
    }

    @Override
    public String describe(int code, int modifiers) {
        return EditorShortcut.describe(code, modifiers);
    }

    @Override
    public void assign(int row, int slot, int code, int modifiers) {
        actions[row].assign(slot, code, modifiers);
        changed();
    }

    @Override
    public void reset(int row) {
        actions[row].reset();
        changed();
    }

    @Override
    public void resetAll() {
        EditorShortcut.resetAll();
        changed();
    }

    @Override
    public String file() {
        return EditorShortcut.file();
    }
}
