package com.worive.forma.client;

import java.awt.Point;
import java.util.List;
import java.util.Set;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.gtnewhorizons.horizonqa.client.LwjglInput;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

@GameTestHolder(value = "forma", clientOnly = true)
public final class ClipboardReportTests {

    @GameTest(timeoutTicks = 400)
    public static void rebuildTooltip(GameTestHelper helper) {
        long[] hovered = { 0 };
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("load a partial build", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                BlockPos end = new BlockPos(2, 0, 0);
                screen.builds()
                    .loadClipboard(
                        BlockClipboard.imported(
                            end,
                            List.of(
                                new BlockClipboard.Cell(
                                    new BlockPos(0, 0, 0),
                                    new BlockVariant("minecraft:chest", 3),
                                    new byte[0]),
                                new BlockClipboard.Cell(
                                    new BlockPos(1, 0, 0),
                                    new BlockVariant("minecraft:stone", 0),
                                    null)),
                            Set.of(end),
                            List.of()));
                screen.workspace()
                    .selectTool(Tool.CLIPBOARD);
            })
            .awaitClient("hover preview paste", c -> {
                Point action = FormaUi.centerOfHelp("Position and turn the clipboard")
                    .apply(c.mainWindow());
                if (action == null) throw new AssertionError("Missing preview action");
                LwjglInput.move(c.screen(), action.x, action.y);
                hovered[0] = System.currentTimeMillis();
            })
            .awaitClient("manual work and omissions visible", c -> {
                if (System.currentTimeMillis() - hovered[0] < 750) throw new AssertionError("Waiting for tooltip");
                String text = ((EditorScreen) c.screen()).workspace().input.tooltip();
                if (!text.contains("configure manually") || !text.contains("omitted") || !text.contains("#3"))
                    throw new AssertionError(text);
            })
            .capture("rebuild-report")
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Architecture only"))
            .awaitClient("omit equipment while keeping the wall", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                var shell = builds.clipboard();
                if (!builds.architectureOnly() || shell.cells.size() != 1
                    || !shell.omitted.equals(Set.of(new BlockPos(0, 0, 0), new BlockPos(2, 0, 0))))
                    throw new AssertionError("Unexpected shell");
            })
            .capture("architecture-only")
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Restore original clipboard"))
            .awaitClient("restore equipment", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                if (builds.architectureOnly() || builds.clipboard().cells.size() != 2)
                    throw new AssertionError("Original missing");
            })
            .succeed();
    }
}
