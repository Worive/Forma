package com.worive.forma.client.ui.workspace;

import java.util.function.Supplier;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;

final class ClipboardPanel extends Widget {

    static final int HEIGHT = 158;
    private final Workspace.Host host;
    private final EditorState state;
    private final Supplier<BlockClipboard> clipboard;
    private final Button paste, save, browse, architecture;

    ClipboardPanel(Workspace.Host host, EditorState state, Supplier<BlockClipboard> clipboard, Button paste,
        Button save, Button browse, Button architecture) {
        this.host = host;
        this.state = state;
        this.clipboard = clipboard;
        this.paste = mirror("Paste", paste);
        this.paste.label = () -> paste.enabled.getAsBoolean() && state.hasPasteDraft(clipboard.get()) ? "Resume"
            : "Paste";
        this.save = mirror("Save…", save);
        this.architecture = mirror("Architecture only", architecture);
        this.architecture.label = architecture.label;
        this.architecture.help = architecture.help;
        this.browse = mirror("Browse schematics…", browse);
    }

    private Button mirror(String text, Button action) {
        Button button = add(new Button(text, null, action::press));
        button.centerLabel = true;
        button.enabled = action.enabled;
        button.disabledHelp = action.disabledHelp;
        return button;
    }

    void layout(Rect area) {
        bounds = area;
        int half = (area.width - 4) / 2;
        paste.bounds = new Rect(area.x, area.y + 70, half, 26);
        save.bounds = new Rect(area.x + half + 4, area.y + 70, half, 26);
        architecture.bounds = new Rect(area.x, area.y + 130, area.width, 26);
        browse.bounds = new Rect(area.x, area.y + 100, area.width, 26);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        BlockClipboard value = clipboard.get();
        String size = "Clipboard empty";
        String detail = "Copy a selection or load a schematic";
        if (value != null) {
            BlockPos e = value.extent;
            size = (e.x + 1) + " × " + (e.y + 1) + " × " + (e.z + 1);
            detail = value.cells.size() + " blocks · " + value.blockEntities + " block entities";
            if (!value.omitted.isEmpty())
                detail = value.cells.size() + " blocks · " + value.omitted.size() + " omitted";
            String air = state.pasteAir ? "Paste air" : "Skip air";
            String policy = value.blockEntities == 0 ? air : switch (state.blockEntities) {
                case WITH_DATA -> "Keep data";
                case BLOCK_ONLY -> "Block only";
                case SKIP -> "Skip block entities";
            } + " · " + air;
            paint.label(
                policy,
                new Rect(bounds.x, bounds.y + 44, bounds.width, 22),
                Theme.MUTED,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            thumbnail(paint, input, value);
        }
        paint
            .label(size, new Rect(bounds.x, bounds.y, bounds.width, 22), Theme.TEXT, Paint.Face.BODY, Paint.Align.LEFT);
        paint.label(
            detail,
            new Rect(bounds.x, bounds.y + 22, bounds.width, 22),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }

    private void thumbnail(Paint paint, Input input, BlockClipboard value) {
        // The schematic browser shares the host's single cached model.
        int height = Math.min(160, bounds.height - HEIGHT - 6);
        if (input.popupOpen() || height < 64 || value.cells.isEmpty()) return;
        Rect area = new Rect(bounds.x, bounds.y + HEIGHT + 4, bounds.width, height);
        Theme.surface(paint, area, Theme.WELL, Theme.LINE);
        if (!host.previewSchematic(value, area, 225, 30, 1)) {
            paint.label("3D preview unavailable", area, Theme.MUTED, Paint.Face.SMALL, Paint.Align.CENTER);
        }
    }
}
