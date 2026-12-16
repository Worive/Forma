package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.text.NumberFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class SchematicBrowserTest {

    @Test
    public void rejectedFilePreservesTheClipboardAndPinEvenIfItChangedAfterIndexing() {
        String error = "Unsupported metadata 259 for example:ore at 0, 0, 0";
        BlockPos at = new BlockPos(0, 0, 0);
        BlockClipboard previous = new BlockClipboard(
            at,
            List.of(new BlockClipboard.Cell(at, new BlockVariant("minecraft:stone", 3))));
        for (boolean changed : new boolean[] { false, true }) {
            Workspace.Schematic file = Workspace.Schematic.unreadable("Ore", 0, changed ? "" : error);
            // Only listing and reading are allowed. Fail on discardPaste, pasteClipboard or any world edit.
            Workspace.Host host = (Workspace.Host) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Workspace.Host.class, BuildBackend.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "schematics" -> CompletableFuture.completedFuture(List.of(file));
                case "busy" -> false;
                case "readSchematic" -> {
                assertTrue(changed);
                throw new IOException(error);
                }
                default -> throw new AssertionError(method);
                });
            BuildActions builds = new BuildActions(new EditorState(), (BuildBackend) host, () -> 256);
            builds.loadClipboard(previous);
            Widget root = new Widget();
            root.bounds = new Rect(0, 0, 560, 520);
            Input input = new Input(root);
            Toasts toasts = new Toasts();
            SchematicBrowser browser = new SchematicBrowser(
                host,
                builds,
                input,
                null,
                toasts,
                NumberFormat.getInstance(),
                null,
                () -> {});
            browser.layout(root.bounds);
            browser.open(false);
            input.key(UiKey.ENTER, '\0', false, false);
            assertTrue(input.popupOpen());
            assertSame(previous, builds.clipboard());
            if (changed) assertEquals(List.of("Could not load: " + error), toasts.texts());
            else {
                input.move(30, 90);
                assertTrue(
                    input.tooltip()
                        .contains(error));
            }
        }
    }
}
