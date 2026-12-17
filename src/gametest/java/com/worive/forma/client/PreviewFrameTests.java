package com.worive.forma.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Measure complete client frames without treating machine-dependent timings as a pass criterion. */
@GameTestHolder(value = "forma", clientOnly = true)
public final class PreviewFrameTests {

    private static final int WARMUP = 24, FRAMES = 120;

    @GameTest(timeoutTicks = 1800)
    public static void movingPaste(GameTestHelper helper) {
        var feet = helper.absolute(2, 10, 2);
        BlockPos at = new BlockPos(feet.x() - 16, feet.y() - 8, feet.z() - 16);
        BlockPos extent = new BlockPos(31, 15, 31);
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        BlockVariant block = new BlockVariant("minecraft:stonebrick", 0);
        for (BlockPos p : new Cuboid(new BlockPos(0, 0, 0), extent)) cells.add(new BlockClipboard.Cell(p, block));
        BlockClipboard source = new BlockClipboard(extent, cells);
        var scenario = ClientTest.scenario(helper)
            .server(
                "hover above the site",
                () -> FormaUi.flyTo(helper.getWorld(), feet.x() + 0.5, feet.y(), feet.z() + 0.5, 0, 80));
        Frames frames = new Frames();
        FormaUi.openWithoutSelection(scenario)
            .client("load the 16384-block source", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var prior = screen.builds()
                    .clipboard();
                screen.builds()
                    .loadClipboard(source);
                c.afterTest(
                    () -> screen.builds()
                        .loadClipboard(prior));
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .client("frame the entire paste", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var state = screen.state();
                boolean oldAir = state.pasteAir;
                BlockTransform old = state.pasteTransform;
                c.afterTest(() -> {
                    state.pasteAir = oldAir;
                    state.pasteTransform = old;
                    state.pasteAnchor = null;
                });
                state.pasteAir = true;
                state.pasteTransform = BlockTransform.NONE;
                state.pasteAnchor = at;
                screen.camera()
                    .lookAlong(-28, 25);
                screen.camera()
                    .frame(List.of(source.span(at)), null);
            })
            .awaitClient("complete initial preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.viewport()
                    .pastePreview()
                    .size() != cells.size()) throw new AssertionError("Waiting for all cells");
                frames.screen = screen;
                frames.anchor = at;
                var bus = FMLCommonHandler.instance()
                    .bus();
                bus.register(frames);
                c.afterTest(() -> bus.unregister(frames));
            })
            .withinTicks(1200)
            .awaitClient("sample moving preview frames", c -> {
                if (frames.index < FRAMES) throw new AssertionError("Sample " + frames.index);
                frames.report();
            })
            .capture("moving-paste")
            .client("all cells remain visible after moving", c -> {
                var preview = c.screen(EditorScreen.class)
                    .viewport()
                    .pastePreview();
                if (preview.size() != cells.size() || !preview.containsKey(at) || !preview.containsKey(at.add(extent)))
                    throw new AssertionError("Stale paste preview");
            })
            .succeed();
    }

    public static final class Frames {

        private final long[] times = new long[FRAMES];
        private int index = -WARMUP;
        private long previous;
        private EditorScreen screen;
        private BlockPos anchor;

        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent event) {
            if (index >= FRAMES || event.phase != TickEvent.Phase.END) return;
            long now = System.nanoTime();
            if (index >= 0) times[index] = now - previous;
            previous = now;
            index++;
            screen.state().pasteAnchor = (index & 1) == 0 ? anchor : anchor.add(new BlockPos(1, 0, 0));
        }

        private void report() {
            long[] sorted = times.clone();
            Arrays.sort(sorted);
            LogManager.getLogger("Forma")
                .info(
                    String.format(
                        Locale.ROOT,
                        "Moving paste: %d frames, median %.2f ms, p95 %.2f ms",
                        FRAMES,
                        (sorted[59] + sorted[60]) / 2e6,
                        sorted[113] / 1e6));
        }
    }
}
