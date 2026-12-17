package com.worive.forma.client.ui.workspace;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.StackMode;
import com.worive.forma.client.editor.PlacementSnap;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildRequest.Move;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Revolve;

final class TransformInspector extends Widget {

    private static final int LINK_HEIGHT = 30;
    private static final int STACK_HEIGHT = 278 + LINK_HEIGHT;
    private static final int MODE_HEIGHT = 34;
    private static final int ESTIMATE_HEIGHT = 22;
    private static final int FIELD_WIDTH = 78;
    private static final int MOVE_HEIGHT = 200;
    private static final int PASTE_HEIGHT = 284;
    private static final int EMPTY_HEIGHT = 30;
    private static final int ERROR_HEIGHT = 16;
    /** The block entity label and buttons under the other options. */
    private static final int BLOCK_ENTITY_HEIGHT = 48;
    private static final String[] AXES = { "X", "Y", "Z" };

    private final EditorState state;
    private final BuildActions builds;
    private final Supplier<String> placementStatus;
    private final Input input;
    private final Workspace.Host host;
    private final Consumer<String> notice;
    private final Slider copies;
    private final Slider rise;
    private final Slider sweep;
    private final SweepDial dial;
    private final TextField copiesField;
    private final Button[] stackAxes = new Button[3];
    private final Button[] stackModes = new Button[StackMode.values().length];
    private final TextField riseField;
    private final TextField sweepField;
    private final TextField gapField;
    private StackSpacing spacing;
    private final Button[] directions = new Button[6];
    private final TextField[] offsets = new TextField[3];
    private boolean typingPosition;
    private boolean steppingPosition;
    private final Button[] turns = new Button[3];
    private final Button[] mirrors = new Button[3];
    private final Button link;
    private final Button bothSides;
    private final Button skipAir;
    private final Button pasteAir;
    private final Button keepPlacing;
    private final Button stampGrid, followGround, cycleTurn;
    private final Button[] blockEntities = new Button[BlockEntities.values().length];
    private final Button[] entities = new Button[Entities.values().length];
    private final Button snap;
    private final Button selectResult;
    private final Button selectRegion;
    private final Button reset;
    private final Button apply;

    TransformInspector(EditorState state, BuildActions builds, Supplier<String> placementStatus, Widget actions,
        Input input, TextEdit.Clipboard clipboard, Consumer<Tool> selectTool, Workspace.Host host,
        Consumer<String> notice, Runnable linkStack, Supplier<String> sectionProblem) {
        this.state = state;
        this.builds = builds;
        this.placementStatus = placementStatus;
        this.input = input;
        this.host = host;
        this.notice = notice;
        link = add(new Button("Keep copies editable…", Icon.SHAPE, linkStack));
        link.help = "Edit spacing and materials together later. The original stays independent.";
        link.disabledHelp = () -> {
            String reason = builds.linkStackProblem();
            return reason.isEmpty() ? sectionProblem.get() : reason;
        };
        link.enabled = () -> link.disabledHelp.get()
            .isEmpty();
        for (StackMode mode : StackMode.values()) {
            Button button = add(new Button(mode.title, null, () -> state.stackMode = mode));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.active = () -> state.stackMode == mode;
            button.help = switch (mode) {
                case LINE -> "Right-click to distribute copies from the minimum corner to a face. "
                    + "Change the count to refit. Drag the first copy to release the end.";
                case ROTATE -> "Space copies around the pinned axis. The source occupies the first position.";
                case REVOLVE -> "Sweep the selection around the pinned axis to make a continuous arc";
            };
            stackModes[mode.ordinal()] = button;
        }
        for (Revolve.Axis axis : Revolve.Axis.values()) {
            Button button = add(new Button(axis.name(), null, () -> state.stackAxis = axis));
            button.centerLabel = true;
            button.active = () -> state.stackAxis == axis;
            button.help = axis == Revolve.Axis.Y ? "Horizontal ring around Y" : "Upright wheel around " + axis;
            stackAxes[axis.ordinal()] = button;
        }
        riseField = add(
            numberField(
                -Revolve.MAX_RISE,
                Revolve.MAX_RISE,
                () -> state.stackRise,
                rise -> state.stackRise = rise,
                clipboard,
                "Step along the rotation axis in blocks per copy. Negative values reverse the step."));
        sweepField = add(
            numberField(
                1,
                360,
                () -> state.revolveDegrees,
                degrees -> state.revolveDegrees = degrees,
                clipboard,
                "Clockwise sweep angle, in degrees. Use 360 for a full turn."));
        rise = add(
            new Slider(
                -Revolve.MAX_RISE,
                Revolve.MAX_RISE,
                () -> state.stackRise,
                value -> state.stackRise = value,
                false));
        dial = add(new SweepDial(state));
        sweep = add(new Slider(360, () -> state.revolveDegrees, value -> state.revolveDegrees = value));
        copies = add(new Slider(Stack.MAX_COPIES, () -> state.stackCopies, state::setStackCopies));
        gapField = add(
            numberField(
                0,
                () -> spacing == null ? 0 : spacing.maxGap(),
                () -> spacing == null ? 0 : spacing.gap,
                gap -> {
                    if (spacing != null) {
                        state.setStackStep(spacing.step(gap));
                        spacing = StackSpacing.from(stackSource(), state.stackStep());
                    }
                },
                clipboard,
                "Blocks left untouched between sections. Zero places them edge to edge."));
        // Presets that put the first copy right next to the source; the step fields then fine-tune it.
        for (int i = 0; i < directions.length; i++) {
            int axis = i / 2;
            boolean negative = i % 2 == 1;
            String label = (negative ? "−" : "+") + AXES[axis];
            Button button = add(
                new Button(label, null, () -> state.setStackStep(Stack.adjacent(stackSource(), axis, negative))));
            button.centerLabel = true;
            button.active = () -> spacing != null && spacing.axis == axis && spacing.negative == negative;
            button.help = "Place copies edge to edge toward " + label + " and reset the other two axes";
            directions[i] = button;
        }
        copiesField = add(
            numberField(
                1,
                Stack.MAX_COPIES,
                () -> state.stackCopies,
                state::setStackCopies,
                clipboard,
                "Arrow keys adjust the number of copies by one."));
        // The fields edit the same pending offset or paste position the viewport gizmo drags, so both stay in step.
        for (int i = 0; i < offsets.length; i++) {
            int axis = i;
            offsets[i] = add(NumberText.showResult(new NumberField(NumberText.edit(0, clipboard), "0", value -> {
                if (!validOffset(value)) return;
                if (pasting()) {
                    typingPosition = true;
                    state.pasteHistory.begin();
                }
                setOffset(axis, NumberText.value(value));
            }, () -> {
                finishTypingPosition();
                offsets[axis].set(Integer.toString(offset(axis)));
            }, this::validOffset)));
            offsets[i].enter = () -> { if (validOffset(offsets[axis].value())) input.focus(null); };
            offsets[i].step = amount -> {
                if (pasting()) {
                    finishTypingPosition();
                    steppingPosition = true;
                    state.pasteHistory.begin();
                }
                setOffset(axis, Math.max(-30_000_000, Math.min(30_000_000, offset(axis) + amount)));
                offsets[axis].set(Integer.toString(offset(axis)));
            };
        }
        // Clockwise seen from above for Y, as Ctrl+R turns, and seen looking toward +X or +Z otherwise.
        int[][] turnAxes = { { 1, -1 }, { 0, 1 }, { 2, 1 } };
        String[] turnNames = { "Y", "X", "Z" };
        for (int i = 0; i < turns.length; i++) {
            int[] turn = turnAxes[i];
            Button button = add(
                new Button("Turn " + turnNames[i], null, () -> setTurn(state.frame.rotated(turn(), turn[0], turn[1]))));
            button.centerLabel = true;
            button.help = i == 0 ? "Quarter turn clockwise seen from above (Ctrl+R)"
                : "Quarter turn around " + turnNames[i] + ". Ctrl+Shift+R turns around the axis you face.";
            turns[i] = button;
        }
        for (int i = 0; i < mirrors.length; i++) {
            int axis = i;
            Button button = add(
                new Button(AXES[i], null, () -> setTurn(turn().mirrored(state.frame.worldAxis(turn(), axis)))));
            button.centerLabel = true;
            button.help = "Mirror across the " + AXES[i] + " axis. Ctrl+F mirrors along the axis you face.";
            mirrors[i] = button;
        }
        reset = add(new Button("Reset", null, () -> {
            if (pasting()) {
                state.pasteHistory.begin();
                setTurn(BlockTransform.NONE);
                state.frame.center();
                state.pasteHistory.finish(false);
            } else state.clearMove();
        }));
        reset.quiet = true;
        reset.centerLabel = true;
        reset.face = Face.SMALL;
        reset.disabledHelp = () -> pasting() ? "No turns or mirrors to reset" : "No pending move to reset";
        reset.enabled = () -> state.frame.custom()
            || (pasting() ? !state.pasteTransform.identity() : state.movePending());
        bothSides = add(new Button("Both sides", null, () -> state.stackBothSides = !state.stackBothSides));
        bothSides.checkbox = true;
        bothSides.active = () -> state.stackBothSides;
        bothSides.help = "Repeat the same number of copies in the opposite direction too";
        skipAir = add(new Button("Skip air", null, () -> {
            if (moving()) state.moveSkipAir = !state.moveSkipAir;
            else state.stackSkipAir = !state.stackSkipAir;
        }));
        skipAir.checkbox = true;
        skipAir.active = () -> moving() ? state.moveSkipAir : state.stackSkipAir;
        skipAir.help = "Keep destination blocks where the source is air";
        pasteAir = add(new Button("Paste air", null, () -> state.pasteAir = !state.pasteAir));
        pasteAir.checkbox = true;
        pasteAir.enabled = () -> !state.followGround;
        pasteAir.active = () -> state.pasteAir;
        pasteAir.help = "Clear destination blocks where the copied region was air";
        keepPlacing = add(new Button("Keep placing", null, () -> state.keepPlacing = !state.keepPlacing));
        keepPlacing.checkbox = true;
        keepPlacing.active = state::repeatPaste;
        keepPlacing.enabled = () -> !state.stampGrid && !state.followGround;
        followGround = add(new Button("Follow ground", null, () -> state.groundMode(!state.followGround)));
        followGround.enabled = () -> state.followGround || !state.pasteAir && state.pasteAnchor == null;
        followGround.disabledHelp = () -> state.pasteAir ? "Turn off Paste air first" : "Start with a floating preview";
        followGround.active = () -> state.followGround;
        followGround.help = "Right-click to repeat on solid ground in empty space. No devices or entities. Esc stops.";
        cycleTurn = add(new Button("Turn 90°", null, () -> state.cycleTurn = !state.cycleTurn));
        cycleTurn.enabled = () -> state.followGround && state.pasteTransform.y() == 2;
        cycleTurn.active = () -> state.cycleTurn && state.pasteTransform.y() == 2;
        cycleTurn.help = "Turn the next preview around Y after each successful ground stamp";
        cycleTurn.disabledHelp = () -> "Enable Follow ground with an upright preview";
        followGround.checkbox = cycleTurn.checkbox = true;
        followGround.face = cycleTurn.face = Face.SMALL;
        stampGrid = add(new Button("Stamp grid", null, () -> state.stampMode(!state.stampGrid)));
        stampGrid.active = () -> state.stampGrid;
        stampGrid.checkbox = true;
        stampGrid.face = keepPlacing.face = Face.SMALL;
        stampGrid.help = "Paste once to set spacing · Right-click to stamp small builds in empty space · Other pastes stay pinned";
        keepPlacing.help = "Aim again after each paste with the same turns and mirrors. Esc stops placing.";
        for (BlockEntities mode : BlockEntities.values()) {
            Button button = add(new Button(mode.title, null, () -> state.blockEntities = mode));
            button.centerLabel = true;
            button.active = () -> (pasting() ? state.pasteBlockEntities() : state.blockEntities) == mode;
            button.enabled = () -> !pasting() || !builds.architectureOnly();
            button.disabledHelp = () -> "Architecture only protects existing devices, even when pasting air";
            button.help = switch (mode) {
                case WITH_DATA -> "Keep inventories, sign text and other block data";
                case BLOCK_ONLY -> "Place blocks with empty inventories and default settings";
                case SKIP -> "Skip block entities and preserve existing ones";
            };
            blockEntities[mode.ordinal()] = button;
        }
        for (Entities mode : Entities.values()) {
            Button button = add(new Button(mode.title, null, () -> state.entities = mode));
            button.centerLabel = true;
            button.active = () -> (pasting() ? state.pasteEntities() : state.entities) == mode;
            button.enabled = () -> !pasting() || !builds.architectureOnly();
            button.disabledHelp = () -> "Architecture only omits entities";
            button.help = switch (mode) {
                case INCLUDE -> "Carry item frames, paintings, mobs, and other entities in the area; never players";
                case SKIP -> "Leave entities out";
            };
            entities[mode.ordinal()] = button;
        }
        snap = add(new Button("Snap to ground", null, this::snapToGround));
        snap.centerLabel = true;
        snap.enabled = () -> !pasting() || state.pasteAnchor != null;
        snap.disabledHelp = () -> "Right-click a face to pin the paste preview first";
        selectResult = add(new Button("Select result", null, () -> {
            if (pasting()) state.pasteSelectResult = !state.pasteSelectResult;
            else state.stackSelectResult = !state.stackSelectResult;
        }));
        selectResult.checkbox = true;
        selectResult.active = () -> pasting() ? state.pasteSelectResult : state.stackSelectResult;
        selectRegion = add(new Button("Select region", null, () -> selectTool.accept(Tool.BOX)));
        selectRegion.primary = true;
        selectRegion.centerLabel = true;
        apply = actions.add(new Button("", Icon.STACK, () -> {
            if (moving()) builds.move();
            else builds.stack();
        }));
        apply.label = () -> moving() ? "Move blocks"
            : state.stackMode == StackMode.REVOLVE ? "Revolve selection"
                : (state.stackAround() ? "Rotate " : "Stack ") + stackTotal()
                    + (stackTotal() == 1 ? " copy" : " copies");
        apply.enabled = () -> (moving() ? builds.canMove() : builds.canStack()) && placementStatus.get()
            .isEmpty();
        apply.primary = true;
        apply.centerLabel = true;
        apply.disabledHelp = () -> {
            String placement = placementStatus.get();
            if (!placement.isEmpty()) return placement;
            if (!moving()) {
                String problem = builds.stackProblem();
                if (!problem.isEmpty()) return problem;
            }
            String status = builds.status(false);
            if (!status.isEmpty()) return status;
            return moving() && !state.movePending() ? "Drag the gizmo or type an offset first" : "";
        };
    }

    private void snapToGround() {
        int height = builds.worldHeight();
        PlacementSnap.Result result = pasting() ? PlacementSnap.paste(state, builds.clipboard(), host.ground(), height)
            : moving() ? PlacementSnap.move(state, host::blockAt, host.ground(), height)
                : PlacementSnap.stack(state, host::blockAt, host.ground(), height);
        if (!result.problem()
            .isEmpty()) {
            notice.accept(result.problem());
            return;
        }
        int y = offset(1) + result.shift();
        int max = moving() ? Move.MAX_DISTANCE : Stack.MAX_STEP;
        if (!pasting() && Math.abs(y) > max) {
            notice.accept("Ground is more than " + max + " blocks from the source");
            return;
        }
        if (result.shift() == 0) notice.accept("Already on the ground");
        else setOffset(1, y);
    }

    String moveStatus(boolean guided) {
        if (!state.movePending()) return guided ? "" : "Drag the gizmo or enter an offset";
        boolean masked = state.mask() != null;
        if (state.moveOverwritten > 0 || state.moveCleared > 0) {
            return (masked ? "Before mask" : "Preview")
                + (state.moveOverwritten > 0 ? String.format(Locale.ROOT, " · Overwrite %,d", state.moveOverwritten)
                    : "")
                + (state.moveCleared > 0 ? String.format(Locale.ROOT, " · Clear %,d", state.moveCleared) : "");
        }
        if (masked) return "Mask must allow the entire move";
        Cuboid source = Cuboid.span(state.selection.outlines());
        BlockPos corner = state.moveTransform.apply(source, source).min;
        return "Destination corner · " + (state.moveOffset == null ? corner : corner.add(state.moveOffset));
    }

    private boolean empty() {
        return !pasting() && state.selection.count() == 0;
    }

    /** Whether the Paste tool is placing the clipboard, which this inspector turns and positions like Move. */
    private boolean pasting() {
        return state.tool == Tool.CLIPBOARD && !placementStatus.get()
            .isEmpty();
    }

    private BlockTransform turn() {
        return pasting() ? state.pasteTransform : state.moveTransform;
    }

    private void setTurn(BlockTransform turn) {
        state.frame.turn(state, pasting() ? builds.clipboard() : null, turn);
    }

    /** The inline validation message for the offsets, step, or paste position, or empty when they are valid. */
    private String offsetError() {
        int max = moving() ? Move.MAX_DISTANCE : Stack.MAX_STEP;
        for (TextField field : offsets) {
            if (field.visible && !validOffset(field.value()))
                return pasting() ? "−30,000,000 to 30,000,000" : "Whole blocks · −" + max + " to " + max;
        }
        return "";
    }

    String stackStatus(boolean guided) {
        String problem = builds.stackProblem();
        if (!problem.isEmpty()) return problem;
        if (!state.stackPreviewProblem.isEmpty()) return state.stackPreviewProblem;
        if (state.distributionEnd() != null) {
            int count = stackTotal();
            return count < state.stackCopies * (state.stackBothSides ? 2 : 1)
                ? count + " distinct " + (count == 1 ? "position" : "positions") + " · Duplicates skipped"
                : "Last corner · " + state.distributionEnd();
        }
        if (state.reviewingCopies()) return "Esc to return to selection";
        if (!state.stackAround()) return guided ? "" : "Right-click to distribute copies";
        BlockPos pivot = state.stackPivot;
        return "Axis · " + switch (state.stackAxis) {
            case X -> "Y " + pivot.y + "  Z " + pivot.z;
            case Y -> "X " + pivot.x + "  Z " + pivot.z;
            case Z -> "X " + pivot.x + "  Y " + pivot.y;
        } + " · Drag to move";
    }

    /** Linear Stack counts source cells per copy. Only the axis preview tests destination blocks and masks. */
    String stackEstimate() {
        if (state.stackPreviewCount < 0 || !builds.stackProblem()
            .isEmpty() || state.stackAround() && !state.stackPreviewProblem.isEmpty()) return "";
        String count = String.format(Locale.ROOT, "%,d", state.stackPreviewCount);
        String unit = !state.stackAround() && state.stackSkipAir ? " block" : " cell";
        String total = count + unit + (state.stackPreviewCount == 1 ? "" : "s");
        if (state.stackAround()) return (state.mask() == null ? "Preview · " : "Masked preview · ") + total;
        return (state.stackPreviewUpperBound ? "Up to " : "Estimated · ") + total
            + (state.mask() == null ? "" : " before mask");
    }

    private int stackTotal() {
        if (state.distributionEnd() != null) return state.stackOffsets(state.stackStep())
            .size();
        return !state.stackAround() && state.stackBothSides ? 2 * state.stackCopies : state.stackCopies;
    }

    private Cuboid stackSource() {
        return Cuboid.span(state.selection.outlines());
    }

    private static String rangeError(TextField field, int min, int max) {
        return inRange(field.value(), min, max) ? "" : "Enter a whole number from " + min + " to " + max;
    }

    private static boolean inRange(String value, int min, int max) {
        return NumberText.inRange(value, min, max);
    }

    /**
     * A whole-number field that edits the same value as its slider. Valid text applies as it is typed; invalid text
     * keeps the last valid value and resets when the field loses focus.
     */
    private TextField numberField(int min, int max, IntSupplier get, IntConsumer set, TextEdit.Clipboard clipboard,
        String help) {
        return numberField(min, () -> max, get, set, clipboard, help);
    }

    private TextField numberField(int min, IntSupplier max, IntSupplier get, IntConsumer set,
        TextEdit.Clipboard clipboard, String help) {
        TextField field = NumberText.showResult(
            new NumberField(
                NumberText.edit(get.getAsInt(), clipboard),
                Integer.toString(min),
                value -> { if (inRange(value, min, max.getAsInt())) set.accept(NumberText.value(value)); },
                () -> {},
                value -> inRange(value, min, max.getAsInt())));
        field.enter = () -> { if (inRange(field.value(), min, max.getAsInt())) input.focus(null); };
        field.step = amount -> {
            set.accept(Math.max(min, Math.min(max.getAsInt(), get.getAsInt() + amount)));
            field.set(Integer.toString(get.getAsInt()));
        };
        field.help = help;
        return field;
    }

    /** Shows the current value unless the field is being edited. */
    private void sync(TextField field, int value) {
        String text = Integer.toString(value);
        if (!input.focused(field) && !field.value()
            .equals(text)) field.set(text);
    }

    private boolean moving() {
        return state.tool == Tool.MOVE;
    }

    private int offset(int axis) {
        BlockPos offset = pasting() ? pastePosition() : moving() ? state.moveOffset : state.stackStep();
        if (offset == null) return 0;
        return axis == 0 ? offset.x : axis == 1 ? offset.y : offset.z;
    }

    /** The lowest corner of the pinned paste after its turn, or null while it follows the cursor. */
    private BlockPos pastePosition() {
        BlockClipboard clipboard = builds.clipboard();
        if (state.pasteAnchor == null || clipboard == null) return null;
        Cuboid span = clipboard.span(state.pasteAnchor);
        return state.pasteTransform.apply(span, span).min;
    }

    private void finishTypingPosition() {
        if (!typingPosition) return;
        typingPosition = false;
        state.pasteHistory.finish(false);
    }

    private void setOffset(int axis, int value) {
        if (pasting()) {
            if (pastePosition() == null) return;
            int shift = value - offset(axis);
            BlockPos delta = new BlockPos(axis == 0 ? shift : 0, axis == 1 ? shift : 0, axis == 2 ? shift : 0);
            state.pasteHistory.move(state.pasteAnchor.add(delta));
            return;
        }
        int max = moving() ? Move.MAX_DISTANCE : Stack.MAX_STEP;
        int clamped = Math.max(-max, Math.min(max, value));
        int x = axis == 0 ? clamped : offset(0);
        int y = axis == 1 ? clamped : offset(1);
        int z = axis == 2 ? clamped : offset(2);
        if (!moving()) state.setStackStep(new BlockPos(x, y, z));
        else state.moveOffset = x == 0 && y == 0 && z == 0 ? null : new BlockPos(x, y, z);
    }

    private boolean validOffset(String value) {
        if (pasting()) return NumberText.inRange(value, -30_000_000, 30_000_000);
        int max = moving() ? Move.MAX_DISTANCE : Stack.MAX_STEP;
        return NumberText.inRange(value, -max, max);
    }

    boolean editingText() {
        for (TextField field : offsets) {
            if (input.focused(field)) return true;
        }
        return input.focused(gapField) || input.focused(copiesField)
            || input.focused(riseField)
            || input.focused(sweepField);
    }

    boolean apply() {
        return apply.press();
    }

    int contentHeight() {
        if (empty()) return EMPTY_HEIGHT;
        if (moving() || pasting()) return (pasting() ? PASTE_HEIGHT : MOVE_HEIGHT) + 2 * BLOCK_ENTITY_HEIGHT
            + (facingNote() ? ERROR_HEIGHT : 0);
        if (state.stackAround()) return MODE_HEIGHT + ESTIMATE_HEIGHT + axisOptionsHeight() + 26 + BLOCK_ENTITY_HEIGHT;
        return MODE_HEIGHT + ESTIMATE_HEIGHT + STACK_HEIGHT + 2 * BLOCK_ENTITY_HEIGHT;
    }

    /** Only some tile formats support transforms. */
    private boolean facingNote() {
        if (state.blockEntities != BlockEntities.WITH_DATA || turn().identity()) return false;
        if (!pasting()) return moving() && state.moveBlockEntities;
        BlockClipboard clipboard = builds.clipboard();
        return clipboard != null && clipboard.blockEntities > 0;
    }

    private boolean snapNote() {
        return state.stackMode == StackMode.ROTATE && Revolve.snaps(state.stackCopies);
    }

    private String stackError() {
        if (state.stackMode == StackMode.REVOLVE) return rangeError(sweepField, 1, 360);
        String error = rangeError(copiesField, 1, Stack.MAX_COPIES);
        if (!error.isEmpty()) return error;
        if (spacing != null) {
            error = rangeError(gapField, 0, spacing.maxGap());
            if (!error.isEmpty()) return error;
        }
        return state.stackAround() ? rangeError(riseField, -Revolve.MAX_RISE, Revolve.MAX_RISE) : offsetError();
    }

    private int axisOptionsHeight() {
        return state.stackMode == StackMode.REVOLVE ? 76 : 123;
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect actions) {
        // NumberField releases focus on the first step, but keeps capture throughout a horizontal scrub.
        if (steppingPosition && !input.hasCapture()) {
            steppingPosition = false;
            state.pasteHistory.finish(false);
        }
        visible = shown;
        bounds = new Rect(x, y, width, contentHeight());
        boolean empty = empty();
        boolean pasting = pasting();
        boolean moving = (moving() || pasting) && !empty;
        boolean stacking = !moving() && !pasting && !empty;
        boolean linear = stacking && !state.stackAround();
        boolean rotating = stacking && state.stackMode == StackMode.ROTATE;
        boolean revolving = stacking && state.stackMode == StackMode.REVOLVE;
        int side = (width - 8) / 4;
        row(stackModes, x, y, width, stacking);
        stackModes[0].bounds = new Rect(x, y, side, 25);
        stackModes[1].bounds = new Rect(x + side + 4, y, width - 2 * side - 8, 25);
        stackModes[2].bounds = new Rect(x + width - side, y, side, 25);
        if (stacking) y += MODE_HEIGHT + ESTIMATE_HEIGHT;
        selectRegion.visible = empty;
        selectRegion.bounds = new Rect(x, y, width, 25);
        int sliderWidth = width - FIELD_WIDTH - 8;
        copies.visible = linear || rotating;
        copies.bounds = new Rect(x, y + 16, sliderWidth, 23);
        copiesField.visible = copies.visible;
        copies.help = rotating ? "Between quarter turns, blocks snap to the grid and keep their original orientation"
            : "Right-click a face to set the last corner. Change copies to refit in whole blocks.";
        copiesField.bounds = new Rect(bounds.right() - FIELD_WIDTH, y + 15, FIELD_WIDTH, 25);
        sync(copiesField, state.stackCopies);
        link.visible = linear;
        link.bounds = new Rect(x, y + 44, width, 25);
        if (linear) y += LINK_HEIGHT;
        rise.visible = riseField.visible = rotating;
        rise.bounds = new Rect(x + 110, y + 46, sliderWidth - 110, 25);
        riseField.bounds = new Rect(bounds.right() - FIELD_WIDTH, y + 46, FIELD_WIDTH, 25);
        sync(riseField, state.stackRise);
        dial.visible = sweep.visible = sweepField.visible = revolving;
        dial.bounds = new Rect(x, y + 15, 25, 25);
        sweep.bounds = new Rect(x + 32, y + 15, sliderWidth - 32, 25);
        sweepField.bounds = copiesField.bounds;
        sync(sweepField, state.revolveDegrees);
        row(directions, x, y + 108, width, linear);
        spacing = linear && state.distributionEnd() == null ? StackSpacing.from(stackSource(), state.stackStep())
            : null;
        gapField.visible = spacing != null;
        gapField.bounds = new Rect(bounds.right() - FIELD_WIDTH, y + 140, FIELD_WIDTH, 25);
        if (spacing != null) sync(gapField, spacing.gap);
        bothSides.visible = linear;
        bothSides.bounds = new Rect(x, y + 172, width, 26);
        selectResult.visible = linear || pasting;
        selectResult.bounds = new Rect(x, pasting ? y + 228 : y + 224, width, 26);
        selectResult.help = pasting ? "Select the pasted region, including skipped cells"
            : "Select the copy regions, including skipped cells";
        for (int i = 0; i < offsets.length; i++) {
            int left = (width + 4) * i / offsets.length;
            int right = (width + 4) * (i + 1) / offsets.length;
            TextField field = offsets[i];
            field.visible = linear || moving && (!pasting || state.pasteAnchor != null);
            field.help = pasting ? "World " + AXES[i] + " of the preview's minimum corner. Arrow keys step by one."
                : stacking && state.distributionEnd() != null ? AXES[i] + " of first copy. Edit to use a fixed step."
                    : stacking ? AXES[i] + " step in blocks between copies. Arrow keys step by one."
                        : AXES[i] + " blocks to move. Arrow keys step by one.";
            field.bounds = new Rect(x + left + 14, stacking ? y + 59 : y + 15, right - left - 18, 25);
            String value = Integer.toString(offset(i));
            if (!input.focused(field) && !field.value()
                .equals(value)) field.set(value);
        }
        reset.visible = moving;
        reset.help = pasting ? "Clear the turns and mirrors" : "Clear the offset, turns, and mirrors";
        reset.bounds = new Rect(bounds.right() - 46, y - 4, 46, 18);
        row(turns, x, y + 63, width, moving);
        row(mirrors, x, y + 111, width, moving);
        row(stackAxes, x + 44, y + axisOptionsHeight() - 30, width - 44, rotating || revolving);
        skipAir.visible = !empty && !pasting;
        int skipY = moving ? 144 : linear ? 198 : axisOptionsHeight();
        skipAir.bounds = new Rect(x, y + skipY, width, 26);
        pasteAir.visible = keepPlacing.visible = stampGrid.visible = pasting;
        pasteAir.bounds = new Rect(x, y + 144, width, 26);
        keepPlacing.bounds = new Rect(x, y + 172, width / 2, 26);
        stampGrid.bounds = new Rect(x + width / 2 + 2, y + 172, width - width / 2 - 2, 26);
        followGround.visible = cycleTurn.visible = pasting;
        followGround.bounds = new Rect(x, y + 200, width / 2, 26);
        cycleTurn.bounds = new Rect(x + width / 2 + 2, y + 200, width - width / 2 - 2, 26);
        int blockEntityY = pasting ? y + 302 : moving ? y + 218 : linear ? y + 298 : skipAir.bounds.y + 44;
        snap.visible = moving || linear;
        snap.help = linear ? "Set the Y step to land the first copy on solid ground. Later copies repeat the step."
            : "Lower the preview onto solid ground or lift its base out of terrain";
        snap.bounds = new Rect(x, blockEntityY - 46, width, 26);
        row(blockEntities, x, blockEntityY, width, !empty);
        row(entities, x, blockEntityY + BLOCK_ENTITY_HEIGHT, width, !empty && (moving || linear));
        apply.visible = active;
        if (!active) return;
        if (moving()) apply.help = state.mask() == null ? "Move the selection and clear the blocks it leaves behind"
            : "The mask must allow every change at the source and destination";
        else apply.help = state.mask() != null ? "Only destinations allowed by the mask receive copies"
            : state.stackMode == StackMode.REVOLVE ? "Sweep the selection clockwise around the pinned axis"
                : "Where copies overlap, later copies replace earlier ones.";
        apply.icon = moving() ? Icon.TRANSFORM : Icon.STACK;
        apply.bounds = actions;
    }

    private static void row(Button[] buttons, int x, int y, int width, boolean shown) {
        Theme.row(buttons, new Rect(x, y, width, Theme.CONTROL_HEIGHT), y, 0, shown);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x;
        int y = bounds.y;
        if (empty()) return;
        if (skipAir.visible && !skipAir.active.getAsBoolean() || pasteAir.visible && state.pasteAir) {
            paint.label(
                "Air clears blocks",
                pasting() ? pasteAir.bounds : skipAir.bounds,
                Theme.MUTED,
                Face.SMALL,
                Align.RIGHT);
        }
        if (moving() || pasting()) {
            String error = offsetError();
            if (pasting() && state.pasteAnchor == null) {
                paint.smallText("Preview size (X × Y × Z)", x, y, Theme.MUTED);
                Cuboid span = builds.clipboard()
                    .span(new BlockPos(0, 0, 0));
                paint.monoText(
                    turn().apply(span, span)
                        .dimensions(),
                    x,
                    y + 22,
                    Theme.TEXT);
            } else if (!error.isEmpty()) paint.smallText(error, x, y, Theme.INVALID);
            else paint.smallText(
                pasting() ? "Destination corner (world)" : "Offset from selection (blocks)",
                x,
                y,
                Theme.MUTED);
            drawAxisLabels(paint);
            paint.smallText("Turn", x, y + 48, Theme.MUTED);
            // Where each axis ends up after every turn and mirror so far.
            String result = turn().identity() ? "Unchanged" : turn().describe();
            paint.monoText(result, bounds.right() - paint.monoWidth(result), y + 48, Theme.ACCENT);
            paint.smallText("Mirror", x, y + 96, Theme.MUTED);
            drawBlockEntities(paint, x);
            return;
        }
        y += MODE_HEIGHT;
        String error = stackError();
        paint.label(
            error.isEmpty() ? stackEstimate() : error,
            new Rect(x, y, bounds.width, ESTIMATE_HEIGHT),
            error.isEmpty() ? Theme.ACCENT : Theme.INVALID,
            Face.SMALL,
            Align.LEFT);
        y += ESTIMATE_HEIGHT;
        if (state.stackAround()) paint.smallText("Axis", x, stackAxes[0].bounds.y + 7, Theme.MUTED);
        if (state.stackMode == StackMode.REVOLVE) {
            paint.smallText("Clockwise sweep (°)", x, y, Theme.MUTED);
        } else {
            paint.smallText(
                !state.stackAround() && state.stackBothSides ? "Copies per side" : "New copies",
                x,
                y,
                Theme.MUTED);
            if (state.stackAround()) {
                String spacing = String.format(Locale.ROOT, "%.1f° apart", Revolve.spacing(state.stackCopies));
                paint.monoText(spacing, bounds.right() - paint.monoWidth(spacing), y, Theme.MUTED);
                paint.smallText(state.stackAxis + " per copy (blocks)", x, riseField.bounds.y + 7, Theme.MUTED);
                if (snapNote()) paint.label(
                    "Block data turns only at 90° intervals",
                    new Rect(x, y + 74, bounds.width, 16),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
            } else {
                y += LINK_HEIGHT;
                paint.smallText(
                    state.distributionEnd() != null ? "First offset · edit for fixed spacing"
                        : "Step per copy (blocks)",
                    x,
                    y + 44,
                    Theme.MUTED);
                drawAxisLabels(paint);
                paint.smallText("Direction · reset gap to 0", x, y + 92, Theme.MUTED);
                paint.smallText(
                    spacing == null ? "Choose a direction for an air gap" : "Air gap (blocks)",
                    x,
                    y + 147,
                    Theme.MUTED);
            }
        }
        drawBlockEntities(paint, x);
    }

    private void drawAxisLabels(Paint paint) {
        for (int i = 0; i < offsets.length; i++) {
            if (!offsets[i].visible) continue;
            Rect field = offsets[i].bounds;
            paint
                .label(AXES[i], new Rect(field.x - 14, field.y, 12, field.height), Theme.MUTED, Face.SMALL, Align.LEFT);
        }
    }

    private void drawBlockEntities(Paint paint, int x) {
        int row = blockEntities[0].bounds.y;
        paint.smallText(
            pasting() && builds.architectureOnly() ? "Architecture · Devices protected" : "Block entities",
            x,
            row - 15,
            Theme.MUTED);
        if (facingNote()) {
            paint.label(
                "Check block entity facing after placement",
                new Rect(x, entities[0].bounds.bottom() + 2, bounds.width, 14),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
        if (entities[0].visible) paint.smallText("Entities", x, entities[0].bounds.y - 15, Theme.MUTED);
    }
}
