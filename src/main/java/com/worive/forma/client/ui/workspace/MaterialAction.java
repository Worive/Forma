package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockVariant;

/** Hover for a short block list, right-click to copy all variants without applying the edit. */
final class MaterialAction extends Button {

    private static final int MAX_ROWS = 6;

    private final Supplier<BlockCounts> counts;
    private final String heading;
    private final NumberFormat numbers;
    private final TextEdit.Clipboard clipboard;
    private final Consumer<String> notice;

    MaterialAction(String label, Icon icon, Runnable action, Supplier<BlockCounts> counts, String heading,
        NumberFormat numbers, TextEdit.Clipboard clipboard, Consumer<String> notice) {
        super(label, icon, action);
        this.counts = counts;
        this.heading = heading;
        this.numbers = numbers;
        this.clipboard = clipboard;
        this.notice = notice;
    }

    /** Recheck at click time, including changes made between the viewport pass and this input event. */
    static BlockCounts preview(EditorState state, BuildActions builds) {
        EditorState.PreviewMaterials preview = state.previewMaterials;
        if (preview == null || preview.resultSerial() != builds.resultSerial()
            || !Objects.equals(preview.mask(), state.mask())) return null;
        BuildRequest edit = switch (state.tool) {
            case FILL -> builds.fillRequest();
            case DEFORM -> state.formulaBrush ? null : builds.formulaRequest(List.of());
            case FLOOD, SURFACE, ERASE -> builds.targetEdit(state.editPin);
            default -> null;
        };
        return preview.request()
            .equals(edit) ? preview.counts() : null;
    }

    @Override
    public String tooltip(int x, int y) {
        String context = super.tooltip(x, y);
        BlockCounts blocks = enabled.getAsBoolean() ? counts.get() : null;
        if (blocks == null || blocks.total() == 0) return context;
        return (context.isEmpty() ? "" : context + "\n") + summary(blocks, heading, numbers);
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 1) return super.down(input, x, y, button);
        BlockCounts blocks = enabled.getAsBoolean() ? counts.get() : null;
        if (clipboard != null && blocks != null && blocks.total() > 0) {
            clipboard.write(export(blocks));
            notice.accept("Copied block counts");
        }
        // Capturing this press would run Button.up and submit the edit.
        return false;
    }

    static String summary(BlockCounts counts, String heading, NumberFormat numbers) {
        StringBuilder text = new StringBuilder(heading).append(" · ")
            .append(numbers.format(counts.total()));
        int size = counts.rows()
            .size();
        for (int i = 0; i < Math.min(size, MAX_ROWS); i++) {
            Map.Entry<BlockVariant, Integer> row = counts.rows()
                .get(i);
            BlockVariant block = row.getKey();
            text.append("\n")
                .append(numbers.format(row.getValue()))
                .append(" × #")
                .append(block.metadata())
                .append(" · ")
                .append(block.registry());
        }
        if (size > MAX_ROWS) text.append("\n+")
            .append(numbers.format(size - MAX_ROWS))
            .append(" more");
        return text.append("\nRight-click to copy block counts")
            .toString();
    }

    static String export(BlockCounts counts) {
        StringBuilder text = new StringBuilder("Count\tRegistry\tMetadata");
        for (Map.Entry<BlockVariant, Integer> row : counts.rows()) {
            BlockVariant block = row.getKey();
            text.append('\n')
                .append(row.getValue())
                .append('\t')
                .append(block.registry())
                .append('\t')
                .append(block.metadata());
        }
        return text.toString();
    }
}
