package com.worive.forma.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.junit.Test;
import org.lwjgl.input.Keyboard;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.workspace.Workspace.Shortcut;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockPos;

public class EditorShortcutTest {

    @Test
    public void footerTracksTheGestureAndOnlyOffersValidPinActions() {
        EditorState state = new EditorState();
        BuildActions builds = new BuildActions(state, new BuildBackend() {

            @Override
            public String unavailable() {
                return "";
            }

            @Override
            public boolean busy() {
                return false;
            }

            @Override
            public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
                throw new AssertionError("Hints must never submit edits");
            }
        }, () -> 256);
        state.tool(Tool.PAINT);
        assertEquals(List.of("Drag to paint", "Sample block", "Look"), footer(state, builds, false));
        assertEquals(List.of("Cancel stroke"), footer(state, builds, true));
        state.tool(Tool.FLOOD);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        assertEquals(List.of("Pin target", "Look"), footer(state, builds, false));
        state.editPin = new BlockPos(0, 64, 0);
        assertEquals(List.of("Apply", "Unpin", "Move pin", "Look"), footer(state, builds, false));
        state.tool(Tool.ERASE);
        state.eraseMode = BuildRequest.Erase.Mode.REGION;
        assertEquals(List.of("Look"), footer(state, builds, false));
        state.tool(Tool.SHAPE_SELECT);
        state.solidMode = EditorState.SolidMode.CHUNK;
        assertEquals(List.of("Select chunks", "Look"), footer(state, builds, false));
        state.tool(Tool.CLEANUP);
        state.cleanupRadiusMode = false;
        assertEquals(List.of("Look"), footer(state, builds, false));
        state.cleanupRadiusMode = true;
        assertEquals(List.of("Pin center", "Look"), footer(state, builds, false));
    }

    private static List<String> footer(EditorState state, BuildActions builds, boolean painting) {
        return EditorShortcut.footer(state, builds, false, painting, Keyboard.KEY_RSHIFT)
            .stream()
            .map(Shortcut::action)
            .collect(Collectors.toList());
    }

    @Test
    public void modifiersDistinguishActionsOnTheSameKey() {
        assertEquals(EditorShortcut.HANDLES, EditorShortcut.key(Keyboard.KEY_H, false, false));
        assertEquals(EditorShortcut.SHAPE, EditorShortcut.key(Keyboard.KEY_P, false, false));
        assertEquals(EditorShortcut.PIVOT, EditorShortcut.key(Keyboard.KEY_P, true, false));
        assertEquals(EditorShortcut.LOCAL_AXES, EditorShortcut.key(Keyboard.KEY_L, false, false));
        assertEquals(EditorShortcut.AXIS_Z, EditorShortcut.key(Keyboard.KEY_Z, false, false));
        assertEquals(EditorShortcut.UNDO, EditorShortcut.key(Keyboard.KEY_Z, true, false));
        assertEquals(EditorShortcut.REDO, EditorShortcut.key(Keyboard.KEY_Z, true, true));
        assertEquals(EditorShortcut.REDO, EditorShortcut.key(Keyboard.KEY_Y, true, false));
        assertNull(EditorShortcut.key(Keyboard.KEY_Y, true, true));
        assertEquals(EditorShortcut.FRAME, EditorShortcut.key(Keyboard.KEY_F, false, false));
        assertEquals(EditorShortcut.FRAME_BLOCK, EditorShortcut.key(Keyboard.KEY_F, false, true));
        assertEquals(EditorShortcut.FLIP, EditorShortcut.key(Keyboard.KEY_F, true, false));
        assertEquals(EditorShortcut.ROTATE, EditorShortcut.key(Keyboard.KEY_R, true, false));
        assertEquals(EditorShortcut.TILT, EditorShortcut.key(Keyboard.KEY_R, true, true));
        assertNull(EditorShortcut.key(Keyboard.KEY_R, false, false));
    }

    @Test
    public void alternateKeysAndModifierExceptionsStillResolve() {
        assertEquals(EditorShortcut.CONFIRM, EditorShortcut.key(Keyboard.KEY_RETURN, false, false));
        assertEquals(EditorShortcut.CONFIRM, EditorShortcut.key(Keyboard.KEY_NUMPADENTER, false, false));
        assertEquals(EditorShortcut.CANCEL, EditorShortcut.key(Keyboard.KEY_ESCAPE, true, true));
        assertEquals(EditorShortcut.SCALE_UP, EditorShortcut.key(Keyboard.KEY_EQUALS, true, true));
        assertNull(EditorShortcut.key(Keyboard.KEY_NONE, false, false));
    }

    @Test
    public void pointerEventsAndScrollKeepTheirOwnBindings() {
        assertEquals(EditorShortcut.LOOK, EditorShortcut.pointer(0, false));
        assertEquals(EditorShortcut.ORBIT, EditorShortcut.pointer(0, true));
        assertEquals(EditorShortcut.TARGET, EditorShortcut.pointer(1, false));
        assertEquals(EditorShortcut.PAN, EditorShortcut.pointer(1, true));
        assertEquals(EditorShortcut.EXTEND, EditorShortcut.pointer(2, true));
        assertEquals(EditorShortcut.PICK, EditorShortcut.pointer(0, false, true));
        assertNull(EditorShortcut.pointer(0, true, true));
        assertEquals(EditorShortcut.SCROLL_MOVE, EditorShortcut.wheel(false));
        assertEquals(EditorShortcut.ZOOM, EditorShortcut.wheel(true));
        assertNull(EditorShortcut.pointer(-1, false));
    }

    @Test
    public void numberKeysAreAvailableForRebinding() {
        EditorKeybindings bindings = new EditorKeybindings(java.util.List.of(), () -> 0);
        assertEquals(false, bindings.reserved(Keyboard.KEY_1, 0));
        assertEquals(false, bindings.reserved(Keyboard.KEY_5, 0));
        assertEquals(false, bindings.reserved(Keyboard.KEY_6, 0));
        assertEquals(false, bindings.reserved(Keyboard.KEY_1, 1));
    }

    @Test
    public void helpBindingsMatchTheFooter() {
        org.junit.Assert.assertTrue(EditorShortcut.shortcutsKey(Keyboard.KEY_SLASH, false, true));
    }

    @Test
    public void originalHoldReflectsRebindingAndLeavesExistingShortcutsAlone() {
        EditorShortcut original = EditorShortcut.ORIGINAL;
        assertEquals(original, EditorShortcut.key(Keyboard.KEY_O, false, false));
        assertEquals("", original.binding(Keyboard.KEY_O));
        try {
            original.assign(0, Keyboard.KEY_W, 1);
            assertNull(EditorShortcut.key(Keyboard.KEY_O, false, false));
            assertEquals(EditorShortcut.FLY_FORWARD, EditorShortcut.key(Keyboard.KEY_W, false, false));
            assertEquals(original, EditorShortcut.key(Keyboard.KEY_W, true, false));
            EditorShortcut.FRAME.assign(0, Keyboard.KEY_W, 1);
            assertEquals("", original.binding(Keyboard.KEY_RSHIFT));
            assertEquals(EditorShortcut.FRAME, EditorShortcut.key(Keyboard.KEY_W, true, false));
        } finally {
            EditorShortcut.resetAll();
        }
    }

    @Test
    public void differenceHoldAndToggleCanBeReboundIndependently() {
        EditorShortcut hold = EditorShortcut.HOLD_DIFFERENCES;
        EditorShortcut toggle = EditorShortcut.TOGGLE_DIFFERENCES;
        assertEquals(hold, EditorShortcut.key(Keyboard.KEY_I, false, false));
        assertEquals(toggle, EditorShortcut.key(Keyboard.KEY_I, true, false));
        assertEquals(toggle, hold.conflict(Keyboard.KEY_I, 1));
        try {
            hold.assign(0, Keyboard.KEY_J, 0);
            toggle.assign(0, Keyboard.KEY_I, 0);
            assertEquals(hold, EditorShortcut.key(Keyboard.KEY_J, false, false));
            assertEquals(toggle, EditorShortcut.key(Keyboard.KEY_I, false, false));
            assertNull(EditorShortcut.key(Keyboard.KEY_I, true, false));
            assertEquals(EditorShortcut.ORIGINAL, EditorShortcut.key(Keyboard.KEY_O, false, false));
        } finally {
            EditorShortcut.resetAll();
        }
    }

    @Test
    public void presetKeysAreListedAndRebindThroughTheNormalConflictRules() {
        for (int i = 0; i < 3; i++) {
            EditorShortcut action = EditorShortcut.key(Keyboard.KEY_6 + i, false, false);
            assertEquals(i, action.presetSlot());
            assertEquals("Tools", action.group());
            assertEquals("Recall tool preset " + (i + 1), action.label());
            assertNull(EditorShortcut.key(Keyboard.KEY_6 + i, true, false));
        }
        try {
            assertEquals(EditorShortcut.PRESET_2, EditorShortcut.PRESET_1.conflict(Keyboard.KEY_7, 0));
            EditorShortcut.PRESET_1.assign(0, Keyboard.KEY_7, 0);
            assertNull(EditorShortcut.key(Keyboard.KEY_6, false, false));
            assertEquals(EditorShortcut.PRESET_1, EditorShortcut.key(Keyboard.KEY_7, false, false));
            assertEquals("Unbound", EditorShortcut.PRESET_2.chordName(0));
        } finally {
            EditorShortcut.resetAll();
        }
    }

    @Test
    public void rebindingUnbindsTheChordOnTheActionThatHeldIt() {
        try {
            assertEquals(EditorShortcut.UNDO, EditorShortcut.COPY.conflict(Keyboard.KEY_Z, 1));
            EditorShortcut.COPY.assign(0, Keyboard.KEY_Z, 1);
            assertEquals(EditorShortcut.COPY, EditorShortcut.key(Keyboard.KEY_Z, true, false, false));
            assertNull(EditorShortcut.key(Keyboard.KEY_C, true, false, false));
            org.junit.Assert.assertEquals("Unbound", EditorShortcut.UNDO.chordName(0));
            EditorShortcut.COPY.assign(0, Keyboard.KEY_C, 1 | 4);
            assertEquals(EditorShortcut.COPY, EditorShortcut.key(Keyboard.KEY_C, true, false, true));
            assertNull(EditorShortcut.key(Keyboard.KEY_C, true, false, false));
        } finally {
            EditorShortcut.resetAll();
        }
        assertEquals(EditorShortcut.UNDO, EditorShortcut.key(Keyboard.KEY_Z, true, false));
        assertEquals(EditorShortcut.COPY, EditorShortcut.key(Keyboard.KEY_C, true, false));
    }
}
