package com.worive.forma.client;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.init.Blocks;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PathSurface;

@GameTestHolder(value = "forma", clientOnly = true)
public final class SurfaceTests {

    @GameTest(timeoutTicks = 1200)
    public static void surfacePlacement(GameTestHelper helper) {
        var feet = helper.absolute(2, 9, 2);
        var origin = helper.absolute(0, 1, 0);
        Set<BlockPos> preview = new HashSet<>();
        helper.afterTest(
            () -> {
                for (BlockPos pos : preview) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        var scenario = ClientTest.scenario(helper)
            .server(
                "hover above sheet",
                () -> FormaUi.flyTo(helper.getWorld(), feet.x() + 0.5, feet.y(), feet.z() + 0.5, 0, 85));
        FormaUi.openWithoutSelection(scenario)
            .client("prepare two profiles", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                screen.workspace()
                    .selectTool(Tool.SHAPE);
                EditorState state = screen.state();
                var oldPath = state.path;
                var oldMaterial = state.material;
                boolean oldMode = state.pathMode;
                var oldDeck = state.deck;
                var oldCopy = state.copyStyle;
                c.afterTest(() -> {
                    state.clearShape();
                    state.path = oldPath;
                    state.pathMode = oldMode;
                    state.material = oldMaterial;
                    state.deck = oldDeck;
                    state.copyStyle = oldCopy;
                });
                state.setPathStyle(EditorState.PathStyle.PATH);
                state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
                state.addPathPoint(new BlockPos(origin.x(), origin.y(), origin.z()));
                state.addPathPoint(new BlockPos(origin.x() + 4, origin.y(), origin.z()));
                state.addPathPoint(new BlockPos(origin.x() + 4, origin.y() + 2, origin.z() + 4));
                state.addPathPoint(new BlockPos(origin.x(), origin.y(), origin.z() + 4));
            })
            .click(FormaUi.label("Surface"))
            .click(FormaUi.label("Reverse B"))
            .client("thicken the sheet", c -> {
                EditorState state = c.screen(EditorScreen.class)
                    .state();
                if (state.pathPoints.get(2)
                    .pos().x != origin.x()) throw new AssertionError("Profile B is still reversed");
                if (state.path.surface() == null) throw new AssertionError("Missing surface");
                state.path = state.path.withSurface(new PathSurface(2, 2));
            })
            .awaitClient("preview is ready", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var cells = screen.state()
                    .pathCells(256);
                if (cells.size() < 50 || screen.state().affected != cells.size()
                    || !screen.builds()
                        .canPlaceShape())
                    throw new AssertionError("Waiting for preview");
                preview.addAll(cells.keySet());
            })
            .capture("surface-preview")
            .click(FormaUi.label("Place path"))
            .awaitServer("sheet matches preview", () -> {
                for (BlockPos pos : preview) if (helper.getWorld()
                    .getBlock(pos.x, pos.y, pos.z) != Blocks.stonebrick)
                    throw new AssertionError("Missing surface at " + pos);
            })
            .succeed();
    }
}
