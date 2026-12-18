package com.worive.forma.client;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;

import net.minecraftforge.common.config.Configuration;

import org.lwjgl.input.Keyboard;

import com.worive.forma.Forma;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.client.ui.workspace.Workspace.Shortcut;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.core.Navigation;

/** Workspace actions and the input chords that invoke them. Mouse codes use Minecraft's key binding convention. */
enum EditorShortcut {

    LOOK("Look", mouse(0), 0),
    ORBIT("Orbit view", mouse(0), EditorShortcut.CTRL),
    PAN("Pan view", mouse(1), EditorShortcut.CTRL),
    ZOOM("Zoom view", EditorShortcut.WHEEL, EditorShortcut.CTRL),
    FRAME("Frame selection", Keyboard.KEY_F),
    FRAME_BLOCK("Frame block under cursor", Keyboard.KEY_F, EditorShortcut.SHIFT),
    FOCUS("Focus mode", Keyboard.KEY_F4),
    JUMP_TO(Navigation.Move.JUMP),
    THRU(Navigation.Move.THRU),
    ASCEND(Navigation.Move.ASCEND),
    DESCEND(Navigation.Move.DESCEND),
    CEIL(Navigation.Move.CEIL),
    UNSTUCK(Navigation.Move.UNSTUCK),
    FLY_FORWARD("Fly forward", Keyboard.KEY_W),
    FLY_BACK("Fly backward", Keyboard.KEY_S),
    FLY_LEFT("Fly left", Keyboard.KEY_A),
    FLY_RIGHT("Fly right", Keyboard.KEY_D),
    FLY_UP("Fly up", Keyboard.KEY_SPACE),
    FLY_DOWN("Fly down", new Chord(Keyboard.KEY_LSHIFT, 0), new Chord(Keyboard.KEY_RSHIFT, 0)),
    SELECT("Select tool", Keyboard.KEY_B),
    SHAPE("Shape tool", Keyboard.KEY_P),
    TOOL_POLYGON(Tool.POLYGON),
    TOOL_WAND(Tool.WAND),
    TOOL_SHAPE_SELECT(Tool.SHAPE_SELECT),
    TOOL_FILL(Tool.FILL),
    TOOL_RECOLOR(Tool.RECOLOR),
    TOOL_HOLLOW(Tool.HOLLOW),
    TOOL_MOVE(Tool.MOVE),
    TOOL_STACK(Tool.STACK),
    TOOL_CLIPBOARD(Tool.CLIPBOARD),
    TOOL_PAINT(Tool.PAINT),
    TOOL_SMOOTH(Tool.SMOOTH),
    TOOL_SCULPT(Tool.SCULPT),
    TOOL_DEFORM(Tool.DEFORM),
    TOOL_ERASE(Tool.ERASE),
    TOOL_FLOOD(Tool.FLOOD),
    TOOL_SURFACE(Tool.SURFACE),
    TOOL_VEGETATION(Tool.VEGETATION),
    TOOL_LIGHTING(Tool.LIGHTING),
    TOOL_BIOME(Tool.BIOME),
    TOOL_INSPECT(Tool.INSPECT),
    TOOL_CLEANUP(Tool.CLEANUP),
    PRESET_1("Recall tool preset 1", Keyboard.KEY_6),
    PRESET_2("Recall tool preset 2", Keyboard.KEY_7),
    PRESET_3("Recall tool preset 3", Keyboard.KEY_8),
    TARGET("Set corner / pin preview", mouse(1), 0),
    EXTEND("Extend selected box to block (otherwise sample)", new Chord(mouse(2), 0, 0)),
    PICK("Sample block", mouse(0), EditorShortcut.ALT),
    SCROLL_MOVE("Move selection or shape", EditorShortcut.WHEEL, 0),
    NUDGE_FORWARD("Nudge forward", Keyboard.KEY_UP),
    NUDGE_BACK("Nudge backward", Keyboard.KEY_DOWN),
    NUDGE_LEFT("Nudge left", Keyboard.KEY_LEFT),
    NUDGE_RIGHT("Nudge right", Keyboard.KEY_RIGHT),
    NUDGE_UP("Nudge up", Keyboard.KEY_PRIOR),
    NUDGE_DOWN("Nudge down", Keyboard.KEY_NEXT),
    AXIS_X("Constrain scroll move to X", Keyboard.KEY_X),
    AXIS_Y("Constrain scroll move to Y", Keyboard.KEY_Y),
    AXIS_Z("Constrain scroll move to Z", Keyboard.KEY_Z),
    HANDLES("Cycle transform handles", Keyboard.KEY_H),
    PIVOT("Set rotation pivot", Keyboard.KEY_P, EditorShortcut.CTRL),
    LOCAL_AXES("Toggle local axes", Keyboard.KEY_L),
    ROTATE("Rotate moved or pasted blocks clockwise", Keyboard.KEY_R, EditorShortcut.CTRL),
    TILT("Tilt moved or pasted blocks around the view", Keyboard.KEY_R, EditorShortcut.CTRL | EditorShortcut.SHIFT),
    FLIP("Mirror moved or pasted blocks along the view", Keyboard.KEY_F, EditorShortcut.CTRL),
    COPY("Copy selection", Keyboard.KEY_C, EditorShortcut.CTRL),
    PASTE("Preview clipboard", Keyboard.KEY_V, EditorShortcut.CTRL),
    ORIGINAL("Hold to view original", Keyboard.KEY_O),
    HOLD_DIFFERENCES("Hold for preview differences", Keyboard.KEY_I),
    TOGGLE_DIFFERENCES("Toggle preview differences", Keyboard.KEY_I, EditorShortcut.CTRL),
    EDIT_BUILD("Edit saved build under cursor", Keyboard.KEY_G),
    CYCLE("Cycle aimed block metadata", new Chord(Keyboard.KEY_NONE, 0)),
    DELETE_PIN("Clear drawing points or remove measure pin", Keyboard.KEY_DELETE),
    CONFIRM("Apply or place", new Chord(Keyboard.KEY_RETURN, 0), new Chord(Keyboard.KEY_NUMPADENTER, 0)),
    CANCEL("Cancel or pause workspace", new Chord(Keyboard.KEY_ESCAPE, 0, 0)),
    UNDO("Undo", Keyboard.KEY_Z, EditorShortcut.CTRL),
    REDO("Redo", new Chord(Keyboard.KEY_Y, EditorShortcut.CTRL),
        new Chord(Keyboard.KEY_Z, EditorShortcut.CTRL | EditorShortcut.SHIFT)),
    SCALE_UP("Increase interface scale", new Chord(Keyboard.KEY_EQUALS, EditorShortcut.CTRL, EditorShortcut.CTRL)),
    SCALE_DOWN("Decrease interface scale", new Chord(Keyboard.KEY_MINUS, EditorShortcut.CTRL, EditorShortcut.CTRL));

    private static final int CTRL = 1;
    private static final int SHIFT = 2;
    private static final int ALT = 4;
    private static final int WHEEL = -101;
    private static final EditorShortcut[] ACTIONS = values();
    private static Configuration config;

    private final String label;
    private final Tool tool;
    private final Navigation.Move move;
    private final Chord[] defaults;
    private Chord[] chords;

    EditorShortcut(String label, int key) {
        this(label, key, 0);
    }

    EditorShortcut(String label, int key, int modifiers) {
        this(label, new Chord(key, modifiers));
    }

    EditorShortcut(String label, Chord... chords) {
        this(label, null, chords);
    }

    /** Switches to a tool; unbound until the player assigns a key. */
    EditorShortcut(Tool tool) {
        this(tool.title, tool, new Chord(Keyboard.KEY_NONE, 0));
    }

    /** Moves the camera; unbound until the player assigns a key. */
    EditorShortcut(Navigation.Move move) {
        this(move.label, null, move, new Chord(Keyboard.KEY_NONE, 0));
    }

    EditorShortcut(String label, Tool tool, Chord... chords) {
        this(label, tool, null, chords);
    }

    EditorShortcut(String label, Tool tool, Navigation.Move move, Chord... chords) {
        this.label = label;
        this.tool = tool;
        this.move = move;
        defaults = chords;
        this.chords = chords;
    }

    /** The tool this action selects, or null when it isn't a tool switch. */
    Tool tool() {
        if (this == SELECT) return Tool.BOX;
        if (this == SHAPE) return Tool.SHAPE;
        return tool;
    }

    int presetSlot() {
        return switch (this) {
            case PRESET_1 -> 0;
            case PRESET_2 -> 1;
            case PRESET_3 -> 2;
            default -> -1;
        };
    }

    /** The camera move this action performs, or null when it isn't a navigation. */
    Navigation.Move move() {
        return move;
    }

    static void load(File file) {
        config = new Configuration(file);
        config.load();
        config.setCategoryComment(
            "keyboard",
            "LWJGL key names. Each list keeps the default modifier and alternate slots.");
        Chord[][] bindings = new Chord[ACTIONS.length][];
        for (EditorShortcut action : ACTIONS) {
            if ((action.presetSlot() >= 0 || action.previewShortcut()
                || action == FOCUS
                || action == HANDLES
                || action == PIVOT
                || action == LOCAL_AXES)
                && !config.hasKey(
                    "keyboard",
                    action.name()
                        .toLowerCase(Locale.ROOT)))
                continue;
            bindings[action.ordinal()] = action.loadKeys(config);
        }
        // An older profile may already use a new default key. Keep the existing binding in that case.
        for (EditorShortcut action : ACTIONS) {
            if (bindings[action.ordinal()] != null) continue;
            boolean taken = Arrays.stream(bindings)
                .filter(keys -> keys != null)
                .flatMap(Arrays::stream)
                .anyMatch(action.defaults[0]::overlaps);
            if (taken) config.get(
                "keyboard",
                action.name()
                    .toLowerCase(Locale.ROOT),
                new String[] { "NONE" },
                action.label);
            bindings[action.ordinal()] = action.loadKeys(config);
        }
        if (config.hasChanged()) config.save();

        for (EditorShortcut action : ACTIONS) {
            for (int other = 0; other < action.ordinal(); other++) {
                for (Chord first : bindings[other]) {
                    for (Chord second : bindings[action.ordinal()]) {
                        if (first.code != 0 && first.overlaps(second)) {
                            Forma.LOG.warn(
                                "Using default shortcuts because {} conflicts with {}",
                                ACTIONS[other].label,
                                action.label);
                            return;
                        }
                    }
                }
            }
        }
        for (EditorShortcut action : ACTIONS) action.chords = bindings[action.ordinal()];
    }

    private Chord[] loadKeys(Configuration config) {
        if (!editable()) return defaults;
        String[] names = new String[defaults.length];
        for (int i = 0; i < defaults.length; i++) names[i] = format(defaults[i], defaults[i]);
        String property = name().toLowerCase(Locale.ROOT);
        String[] keys = config.get("keyboard", property, names, label)
            .getStringList();
        if (keys.length == defaults.length) {
            Chord[] configured = new Chord[defaults.length];
            for (int i = 0; i < keys.length; i++) {
                configured[i] = parse(keys[i], defaults[i]);
                if (configured[i] == null) {
                    Forma.LOG.warn("Using the default {} shortcut because {} is not a key name", property, keys[i]);
                    return defaults;
                }
            }
            return configured;
        }
        Forma.LOG.warn("Using the default {} shortcut because it requires {} key names", property, defaults.length);
        return defaults;
    }

    /** A bare key name keeps the default modifiers; "Ctrl+Shift+Z" or "None+Z" names them all. */
    private static Chord parse(String text, Chord base) {
        String[] parts = text.trim()
            .split("\\+", -1);
        String name = parts[parts.length - 1].trim()
            .toUpperCase(Locale.ROOT);
        int code = name.equals("NONE") ? 0 : Keyboard.getKeyIndex(name);
        if (code == Keyboard.KEY_NONE && !name.equals("NONE")) return null;
        if (parts.length == 1) return new Chord(code, base.modifiers, base.mask);
        int modifiers = 0;
        for (int i = 0; i < parts.length - 1; i++) {
            switch (parts[i].trim()
                .toLowerCase(Locale.ROOT)) {
                case "ctrl" -> modifiers |= CTRL;
                case "shift" -> modifiers |= SHIFT;
                case "alt" -> modifiers |= ALT;
                case "none" -> {}
                default -> {
                    return null;
                }
            }
        }
        return new Chord(code, modifiers);
    }

    private static String format(Chord chord, Chord base) {
        String name = chord.code == 0 ? "NONE" : Keyboard.getKeyName(chord.code);
        if (chord.equals(base) || chord.code == 0) return name;
        return ((chord.modifiers & CTRL) == 0 ? "" : "Ctrl+") + ((chord.modifiers & SHIFT) == 0 ? "" : "Shift+")
            + ((chord.modifiers & ALT) == 0 ? "" : "Alt+")
            + (chord.modifiers == 0 ? "None+" : "")
            + name;
    }

    boolean editable() {
        return defaults[0].code >= 0;
    }

    boolean previewShortcut() {
        return this == ORIGINAL || this == HOLD_DIFFERENCES || this == TOGGLE_DIFFERENCES;
    }

    String label() {
        return label;
    }

    /** The keybindings editor category this action is listed under. */
    String group() {
        if (tool() != null || presetSlot() >= 0) return "Tools";
        if (ordinal() <= FLY_DOWN.ordinal() || this == SCALE_UP || this == SCALE_DOWN) return "Camera";
        if (ordinal() <= PICK.ordinal()) return "Selection";
        if (ordinal() <= FLIP.ordinal()) return "Transform";
        return "Edit";
    }

    int slots() {
        return defaults.length;
    }

    String chordName(int slot) {
        return chords[slot].display();
    }

    boolean modified() {
        return !Arrays.equals(chords, defaults);
    }

    static EditorShortcut[] actions() {
        return ACTIONS.clone();
    }

    static String describe(int code, int modifiers) {
        return new Chord(code, modifiers).display();
    }

    /** The other action that already uses this chord, or null. */
    EditorShortcut conflict(int code, int modifiers) {
        Chord chord = new Chord(code, modifiers);
        for (EditorShortcut action : ACTIONS) {
            if (action == this) continue;
            for (Chord used : action.chords) {
                if (used.code != 0 && chord.overlaps(used)) return action;
            }
        }
        return null;
    }

    /** Binds one slot to a key chord and unbinds that chord everywhere else, then saves. */
    void assign(int slot, int code, int modifiers) {
        put(slot, new Chord(code, modifiers));
        save();
    }

    void reset() {
        for (int slot = 0; slot < defaults.length; slot++) put(slot, defaults[slot]);
        save();
    }

    static void resetAll() {
        for (EditorShortcut action : ACTIONS) {
            if (action.editable()) action.chords = action.defaults;
        }
        save();
    }

    private void put(int slot, Chord chord) {
        for (EditorShortcut action : ACTIONS) {
            for (int i = 0; i < action.chords.length; i++) {
                if ((action != this || i != slot) && action.editable()
                    && action.chords[i].code != 0
                    && chord.overlaps(action.chords[i])) {
                    action.chords = action.chords.clone();
                    action.chords[i] = new Chord(0, 0);
                }
            }
        }
        chords = chords.clone();
        chords[slot] = chord;
    }

    /** Writes every editable action back to the file the bindings were loaded from. */
    static void save() {
        if (config == null) return;
        for (EditorShortcut action : ACTIONS) {
            if (!action.editable()) continue;
            String[] names = new String[action.chords.length];
            for (int i = 0; i < names.length; i++) names[i] = format(action.chords[i], action.defaults[i]);
            config.get(
                "keyboard",
                action.name()
                    .toLowerCase(Locale.ROOT),
                names,
                action.label)
                .set(names);
        }
        config.save();
    }

    static String file() {
        return config == null ? "forma-shortcuts.cfg"
            : config.getConfigFile()
                .getName();
    }

    static void refresh(List<Shortcut> into, int toggleKey) {
        List<Shortcut> latest = catalog(toggleKey);
        into.clear();
        into.addAll(latest);
    }

    static int mouse(int button) {
        return button - 100;
    }

    static EditorShortcut key(int code, boolean control, boolean shift) {
        return key(code, control, shift, false);
    }

    static EditorShortcut key(int code, boolean control, boolean shift, boolean alt) {
        return code <= 0 ? null : match(code, (control ? CTRL : 0) | (shift ? SHIFT : 0) | (alt ? ALT : 0));
    }

    /** Routes a key press to an open rebind capture; true when the editor must ignore the key. */
    static boolean capture(Workspace workspace, int code, boolean control, boolean shift) {
        if (!workspace.capturingKey()) return false;
        if (code == Keyboard.KEY_ESCAPE) workspace.cancelCapture();
        else if (code != Keyboard.KEY_NONE && code != Keyboard.KEY_LSHIFT
            && code != Keyboard.KEY_RSHIFT
            && code != Keyboard.KEY_LCONTROL
            && code != Keyboard.KEY_RCONTROL
            && code != Keyboard.KEY_LMENU
            && code != Keyboard.KEY_RMENU) workspace.captureKey(code, control, shift, altDown());
        return true;
    }

    static boolean altDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
    }

    static EditorShortcut pointer(int button, boolean control) {
        return pointer(button, control, false);
    }

    static EditorShortcut pointer(int button, boolean control, boolean alt) {
        return button < 0 ? null : match(mouse(button), (control ? CTRL : 0) | (alt ? ALT : 0));
    }

    static boolean shortcutsKey(int code, boolean control, boolean shift) {
        return code == Keyboard.KEY_SLASH && !control && shift;
    }

    static EditorShortcut wheel(boolean control) {
        return match(WHEEL, control ? CTRL : 0);
    }

    private static EditorShortcut match(int code, int modifiers) {
        for (EditorShortcut action : ACTIONS) {
            for (Chord chord : action.chords) {
                if (chord.code == code && (modifiers & chord.mask) == chord.modifiers) return action;
            }
        }
        return null;
    }

    boolean held(Set<Integer> keys) {
        for (Chord chord : chords) {
            if (keys.contains(chord.code)) return true;
        }
        return false;
    }

    boolean down() {
        return Keyboard.isKeyDown(chords[0].code);
    }

    static List<Shortcut> footer(EditorState state, BuildActions builds, boolean placing, boolean painting,
        int toggleKey) {
        Tool tool = state.tool;
        Shortcut look = LOOK.hint(toggleKey, "Look");
        if (painting) return List.of(CANCEL.hint(toggleKey, "Cancel stroke"));
        if (state.wand != null) return List.of(
            new Shortcut("Shift", "Add"),
            new Shortcut("Alt", "Subtract"),
            new Shortcut("Shift+Alt", "Intersect"),
            CANCEL.hint(toggleKey, "Cancel pick"));
        if (state.guides.pickingPlane)
            return List.of(TARGET.hint(toggleKey, "Choose plane"), CANCEL.hint(toggleKey, "Cancel"));
        if (state.frame.picking) return List.of(
            LOOK.hint(toggleKey, "Pick pivot"),
            PIVOT.hint(toggleKey, "Use center"),
            CANCEL.hint(toggleKey, "Cancel"));
        if (placing && state.pasteAnchor != null) return List.of(
            CONFIRM.hint(toggleKey, "Paste"),
            ROTATE.hint(toggleKey, "Rotate"),
            FLIP.hint(toggleKey, "Mirror"),
            PIVOT.hint(toggleKey, "Pivot"),
            LOCAL_AXES.hint(toggleKey, state.frame.local ? "World axes" : "Local axes"),
            CANCEL.hint(toggleKey, "Cancel paste"));
        if (placing) {
            return Arrays.asList(
                TARGET.hint(toggleKey, state.stamping() ? "Stamp" : "Pin paste"),
                CANCEL.hint(toggleKey, state.repeatPaste() ? "Stop placing" : "Cancel paste"),
                ROTATE.hint(toggleKey, "Rotate"),
                FLIP.hint(toggleKey, "Mirror"));
        }
        if (state.detaching()) return List.of(CONFIRM.hint(toggleKey, "Detach bay"), CANCEL.hint(toggleKey, "Cancel"));
        List<Shortcut> hints = new ArrayList<>();
        boolean box = tool == Tool.BOX && state.selection.activeBox() != null && state.first == null;
        boolean shape = tool == Tool.SHAPE && !state.editingSection() && !state.pathMode && state.shapePin != null;
        boolean resizing = (box || shape) && state.handles == EditorState.Handles.RESIZE;
        if (resizing) {
            hints.add(LOOK.hint(toggleKey, "Drag face or edge"));
            hints.add(HANDLES.hint(toggleKey, "Move handles"));
        } else if (box || shape && state.handles == EditorState.Handles.ALL) {
            hints.add(HANDLES.hint(toggleKey, state.handles == EditorState.Handles.ALL ? "Resize" : "All handles"));
        }
        if (box && state.handles != EditorState.Handles.ROTATE
            && state.selection.parts()
                .size() == 1) {
            hints.add(new Shortcut("LShift + drag", resizing ? "Extrude face" : "Duplicate box"));
        }
        if (shape || tool == Tool.MOVE && state.selection.count() > 0) {
            hints.add(PIVOT.hint(toggleKey, "Pivot"));
            hints.add(LOCAL_AXES.hint(toggleKey, state.frame.local ? "World axes" : "Local axes"));
        }
        switch (tool) {
            case BOX -> {
                hints.add(TARGET.hint(toggleKey, "Set corner"));
                hints.add(EDIT_BUILD.hint(toggleKey, "Edit saved build"));
                hints.add(EXTEND.hint(toggleKey, "Extend box"));
                hints.add(PICK.hint(toggleKey, PICK.label));
            }
            case POLYGON -> {
                hints.add(TARGET.hint(toggleKey, "Add point"));
                if (state.polygon.size() >= 3) hints.add(CONFIRM.hint(toggleKey, "Select polygon"));
                if (!state.polygon.isEmpty()) {
                    hints.add(CANCEL.hint(toggleKey, "Undo point"));
                    hints.add(DELETE_PIN.hint(toggleKey, "Clear points"));
                }
            }
            case SHAPE_SELECT -> {
                String pick = switch (state.solidMode) {
                    case CONVEX -> "Add hull point";
                    case CHUNK -> "Select chunks";
                    default -> state.solidCenter == null ? "Pick center" : "Set radius";
                };
                hints.add(TARGET.hint(toggleKey, pick));
                if (state.solidMode != EditorState.SolidMode.CHUNK
                    && (state.solidCenter != null || !state.polygon.isEmpty())) {
                    hints.add(CONFIRM.hint(toggleKey, "Select shape"));
                    hints.add(CANCEL.hint(toggleKey, state.polygon.isEmpty() ? "Clear picks" : "Undo point"));
                    if (!state.polygon.isEmpty()) hints.add(DELETE_PIN.hint(toggleKey, "Clear points"));
                }
            }
            case WAND -> {
                hints.add(TARGET.hint(toggleKey, "Drag to sample blocks"));
                hints.add(new Shortcut("Wheel", "Gap while held"));
                hints.add(PICK.hint(toggleKey, PICK.label));
            }
            case SHAPE -> {
                if (state.detaching()) {
                    hints.add(TARGET.hint(toggleKey, "Pick bay"));
                    hints.add(CONFIRM.hint(toggleKey, "Detach bay"));
                    hints.add(CANCEL.hint(toggleKey, "Cancel"));
                    break;
                }
                if (!state.shapePinned()) hints.add(EDIT_BUILD.hint(toggleKey, "Edit saved build"));
                if (state.revisingShape && state.openingBounds() != null)
                    hints.add(TARGET.hint(toggleKey, "Move opening"));
                else if (state.pathMode) hints.add(TARGET.hint(toggleKey, "Add pin"));
                else if (!state.shapeReady()) {
                    hints.add(TARGET.hint(toggleKey, "Pin shape"));
                    hints.add(PICK.hint(toggleKey, PICK.label));
                }
                if (builds.canPlaceShape()) hints.add(
                    CONFIRM.hint(
                        toggleKey,
                        state.revisingShape ? "Apply revision" : state.pathMode ? "Place path" : "Place"));
                if (state.shapePinned()) {
                    if (!state.pathMode && !state.editingSection()) hints.add(ROTATE.hint(toggleKey, "Rotate"));
                    hints.add(
                        CANCEL.hint(
                            toggleKey,
                            state.editingSection() ? "Cancel" : state.pathMode ? "Undo point" : "Unpin"));
                    if (state.pathMode) hints.add(DELETE_PIN.hint(toggleKey, "Clear pins"));
                    else hints.add(SCROLL_MOVE.hint(toggleKey, "Move"));
                }
            }
            case PAINT -> {
                hints.add(TARGET.hint(toggleKey, "Drag to paint"));
                hints.add(PICK.hint(toggleKey, PICK.label));
            }
            case SMOOTH, SCULPT -> hints
                .add(TARGET.hint(toggleKey, tool == Tool.SMOOTH ? "Drag to smooth" : "Drag to sculpt"));
            case ERASE, FLOOD, SURFACE -> {
                if (builds.canEditTarget()) hints.add(CONFIRM.hint(toggleKey, "Apply"));
                if (tool != Tool.ERASE || state.eraseMode != Erase.Mode.REGION) {
                    if (state.editPin != null) hints.add(CANCEL.hint(toggleKey, "Unpin"));
                    hints.add(TARGET.hint(toggleKey, state.editPin == null ? "Pin target" : "Move pin"));
                }
            }
            case RECOLOR -> {
                hints.add(TARGET.hint(toggleKey, "Pick group"));
                hints.add(PICK.hint(toggleKey, "Sample or drag to group"));
                hints.add(ORIGINAL.hint(toggleKey, "Hold for original"));
                if (builds.canRecolor()) hints.add(CONFIRM.hint(toggleKey, "Apply"));
            }
            case FILL, HOLLOW, DEFORM -> {
                if (tool == Tool.DEFORM && state.formulaBrush) hints.add(TARGET.hint(toggleKey, "Drag brush"));
                else {
                    if (tool == Tool.FILL || builds.canHollow() || builds.canFormula()) hints
                        .add(CONFIRM.hint(toggleKey, tool == Tool.FILL && state.original ? "Show result" : "Apply"));
                    hints.add(PICK.hint(toggleKey, PICK.label));
                }
            }
            case STACK -> {
                if (builds.canStack()) hints.add(CONFIRM.hint(toggleKey, "Stack"));
                if (state.reviewingCopies()) {
                    hints.add(SCROLL_MOVE.hint(toggleKey, "Copies"));
                    hints.add(CANCEL.hint(toggleKey, "Cancel"));
                }
                if (state.stackAround()) {
                    hints.add(TARGET.hint(toggleKey, "Pin axis"));
                    if (state.stackPivot != null) hints.add(CANCEL.hint(toggleKey, "Unpin"));
                } else if (state.selection.count() > 0) hints.add(TARGET.hint(toggleKey, "Distribute to point"));
            }
            case MOVE -> {
                if ((state.guides.snap || state.guides.plane != null) && state.selection.count() > 0)
                    hints.add(TARGET.hint(toggleKey, "Set destination"));
                if (builds.canMove()) hints.add(CONFIRM.hint(toggleKey, "Move blocks"));
                if (state.movePending()) hints.add(CANCEL.hint(toggleKey, "Cancel move"));
                if (state.selection.count() > 0) {
                    hints.add(ROTATE.hint(toggleKey, "Rotate"));
                    hints.add(FLIP.hint(toggleKey, "Mirror"));
                }
            }
            case INSPECT -> {
                hints.add(TARGET.hint(toggleKey, state.measuring ? "Add pin" : "Pin block"));
                if (state.measuring && state.measureFocus >= 0) hints.add(DELETE_PIN.hint(toggleKey, "Remove pin"));
                if (state.measuring && !state.measurePins.isEmpty()) hints.add(CANCEL.hint(toggleKey, "Clear pins"));
                if (!state.measuring && state.editPin != null) hints.add(CANCEL.hint(toggleKey, "Unpin"));
            }
            case BIOME, VEGETATION, LIGHTING, CLEANUP -> {
                if (tool == Tool.CLEANUP && state.cleanupRadiusMode) hints.add(TARGET.hint(toggleKey, "Pin center"));
                if (tool == Tool.BIOME && !state.regenerate && state.biomeTarget == EditorState.BiomeTarget.COLUMN)
                    hints.add(TARGET.hint(toggleKey, "Pin column"));
                if (state.editPin != null) hints.add(CANCEL.hint(toggleKey, "Unpin"));
                if (builds.canCleanup() || builds.canRelight()) hints.add(CONFIRM.hint(toggleKey, "Review"));
                if (builds.canBiome() || builds.canPlant()) hints.add(CONFIRM.hint(toggleKey, "Apply"));
            }
            case CLIPBOARD -> {
                if (builds.canCopy()) hints.add(COPY.hint(toggleKey, "Copy"));
                if (builds.canPaste()) hints.add(PASTE.hint(toggleKey, "Preview paste"));
            }
            case NONE -> {}
        }
        if (!resizing) hints.add(look);
        return hints;
    }

    /** One line on how to use a tool, built from the current bindings. */
    static String toolHint(Tool tool, int toggleKey) {
        String pin = TARGET.keys(toggleKey);
        String apply = CONFIRM.keys(toggleKey);
        return switch (tool) {
            case BOX -> pin + " two corners to set the box, " + EXTEND.keys(toggleKey) + " extends it to a block";
            case POLYGON -> pin + " adds points, then " + apply + " selects the polygon";
            case SHAPE_SELECT -> pin + " picks the center or points, then " + apply + " selects the shape";
            case WAND -> pin + " selects connected blocks · Drag to sample more blocks · Scroll for gap while held";
            case RECOLOR -> pin + " picks a group · "
                + PICK.keys(toggleKey)
                + " to sample or drag · Hold "
                + ORIGINAL.binding(toggleKey)
                + " to compare";
            case FILL -> "Select a region and choose blocks, then " + apply + " to apply";
            case HOLLOW -> "Select a region, then " + apply + " to hollow it";
            case SHAPE -> pin + " pins the shape, then " + apply + " places it";
            case MOVE -> "Drag the gizmo or enter an offset, then " + apply + " to move";
            case STACK -> "Select blocks, drag the handle to repeat them, then " + apply + " to stack";
            case CLIPBOARD -> "Copy a selection, " + pin + " pins the paste, " + apply + " pastes";
            case PAINT -> "Hold " + pin + " and drag to paint";
            case SMOOTH -> "Hold " + pin + " and drag to smooth";
            case SCULPT -> "Hold " + pin + " and drag to sculpt";
            case DEFORM -> "Select a region, then " + apply + " to apply";
            case ERASE, FLOOD, SURFACE -> pin + " pins a target, then " + apply + " to apply";
            case VEGETATION, LIGHTING, BIOME -> "Select a region, then " + apply + " to apply";
            case INSPECT -> pin + " pins a block to inspect or measure";
            case CLEANUP -> pin + " pins the center, then " + apply + " to clean";
            case NONE -> "";
        };
    }

    String keys(int toggleKey) {
        return hint(toggleKey, "").keys()
            .isEmpty() ? label : hint(toggleKey, "").keys();
    }

    String binding(int toggleKey) {
        return chords[0].code == 0 ? "" : hint(toggleKey, "").keys();
    }

    private Shortcut hint(int toggleKey, String description) {
        for (Chord chord : chords) {
            if (chord.code != toggleKey || this == CANCEL) return new Shortcut(chord.display(), description);
        }
        return new Shortcut("", description);
    }

    static List<Shortcut> catalog(int toggleKey) {
        List<Shortcut> shortcuts = new ArrayList<>();
        shortcuts.add(new Shortcut(keyName(toggleKey), "Toggle workspace"));
        shortcuts.add(new Shortcut("Ctrl+Tab", "All tools"));
        shortcuts.add(new Shortcut("?", "Workspace shortcuts"));
        for (EditorShortcut action : ACTIONS) {
            StringJoiner bindings = new StringJoiner(" / ").setEmptyValue("Unbound");
            for (Chord chord : action.chords) {
                if (chord.code != toggleKey || action == CANCEL) bindings.add(chord.display());
            }
            shortcuts.add(new Shortcut(bindings.toString(), action.label));
        }
        return shortcuts;
    }

    private static String keyName(int code) {
        return switch (code) {
            case WHEEL -> "Scroll";
            case -100 -> "LMB";
            case -99 -> "RMB";
            case -98 -> "MMB";
            case Keyboard.KEY_NONE -> "Unbound";
            case Keyboard.KEY_ESCAPE -> "Esc";
            case Keyboard.KEY_RETURN -> "Enter";
            case Keyboard.KEY_NUMPADENTER -> "Numpad Enter";
            case Keyboard.KEY_PRIOR -> "Page Up";
            case Keyboard.KEY_NEXT -> "Page Down";
            case Keyboard.KEY_LSHIFT -> "Left Shift";
            case Keyboard.KEY_RSHIFT -> "Right Shift";
            case Keyboard.KEY_EQUALS -> "=";
            case Keyboard.KEY_MINUS -> "−";
            default -> code < 0 ? "Mouse " + (code + 101) : Keyboard.getKeyName(code);
        };
    }

    private record Chord(int code, int modifiers, int mask) {

        Chord(int code, int modifiers) {
            this(code, modifiers, CTRL | SHIFT | ALT);
        }

        boolean overlaps(Chord other) {
            return code == other.code && ((modifiers ^ other.modifiers) & mask & other.mask) == 0;
        }

        String display() {
            if (code == Keyboard.KEY_NONE) return keyName(code);
            if (code == mouse(0) && modifiers == ALT) return "Alt+Click";
            return ((modifiers & CTRL) == 0 ? "" : "Ctrl+") + ((modifiers & SHIFT) == 0 ? "" : "Shift+")
                + ((modifiers & ALT) == 0 ? "" : "Alt+")
                + keyName(code);
        }
    }
}
