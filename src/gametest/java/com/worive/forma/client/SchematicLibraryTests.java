package com.worive.forma.client;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientScenario;
import com.gtnewhorizons.horizonqa.api.client.ClientTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.client.viewport.SchematicThumbnail;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

@GameTestHolder(value = "forma", clientOnly = true)
public final class SchematicLibraryTests {

    private static final String NAME = "hqalibrary";

    @GameTest(timeoutTicks = 600)
    public static void saveDialogWritesNotesAndThumbnailSidecar(GameTestHelper helper) {
        SchematicFiles files = SchematicFiles.game(Minecraft.getMinecraft().mcDataDir);
        helper.afterTest(() -> delete(files));
        delete(files);
        ClientTarget orbit = FormaUi.widget(
            "preview model",
            widget -> widget.getClass()
                .getSimpleName()
                .equals("Orbit"));
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("copy a small build", c -> {
                BlockPos origin = new BlockPos(0, 0, 0);
                ((EditorScreen) c.screen()).builds()
                    .loadClipboard(
                        new BlockClipboard(
                            new BlockPos(1, 1, 0),
                            List.of(
                                new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stonebrick", 0)),
                                new BlockClipboard.Cell(new BlockPos(1, 0, 0), new BlockVariant("minecraft:planks", 0)),
                                new BlockClipboard.Cell(
                                    new BlockPos(0, 1, 0),
                                    new BlockVariant("minecraft:glass", 0)))));
            })
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Save as schematic…"));
        type(scenario, NAME).click(field("tags", "Tags"));
        type(scenario, "tower").click(field("author", "Who made"));
        type(scenario, "qa").click(FormaUi.label("Save"))
            .awaitClient("schematic listed with its notes and thumbnail", c -> {
                Workspace.Schematic saved = listed(files);
                if (!new Workspace.Notes("qa", "", List.of("tower")).equals(saved.notes()))
                    throw new AssertionError("Notes " + saved.notes());
                if (saved.missing() != 0 || !saved.mods()
                    .equals(List.of("minecraft")))
                    throw new AssertionError(saved.missing() + " missing, " + saved.mods());
                assertRendered((Path) saved.thumbnail());
            })
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Save as schematic…"))
            .click(field("description", "Kept in"))
            .key(Keyboard.KEY_X, 'x')
            .key(Keyboard.KEY_RETURN, '\r')
            .key(Keyboard.KEY_RETURN, '\r')
            .capture("confirm-overwrite")
            .awaitClient(
                "Enter keeps the existing schematic",
                c -> {
                    if (!listed(files).notes()
                        .description()
                        .isEmpty()) throw new AssertionError("Unexpected overwrite");
                })
            .click(FormaUi.label("Confirm overwrite"))
            .awaitClient(
                "explicit confirmation writes the edited notes",
                c -> {
                    if (!listed(files).notes()
                        .description()
                        .equals("x")) throw new AssertionError("Notes unchanged");
                })
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Browse schematics…"));
        type(scenario, NAME).click(FormaUi.help("favorite", "Toggle favorite"))
            .awaitClient("favorite and history on disk", c -> {
                Workspace.Schematic saved = listed(files);
                if (!saved.favorite() || !saved.versioned())
                    throw new AssertionError("Expected a versioned favorite schematic");
            })
            .click(FormaUi.label("Favorites"))
            .capture("library")
            .click(FormaUi.label("Delete"))
            .capture("review-removal")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("Enter cancels removal", c -> listed(files))
            .click(FormaUi.label("Delete"))
            .click(FormaUi.label("Move to Trash"))
            .awaitClient("removed from library and recoverable", c -> {
                try {
                    if (files.list()
                        .stream()
                        .anyMatch(entry -> NAME.equals(entry.name()))) throw new AssertionError("Still listed");
                    if (files.trash()
                        .list()
                        .stream()
                        .noneMatch(
                            entry -> entry.name()
                                .endsWith("/" + NAME)))
                        throw new AssertionError("Not in Trash");
                } catch (IOException failure) {
                    throw new AssertionError(failure);
                }
            })
            .click(FormaUi.label("Trash"))
            .click(FormaUi.label("Restore"))
            .awaitClient("restore preserves notes, star and thumbnail", c -> {
                Workspace.Schematic saved = listed(files);
                if (!saved.favorite() || !saved.notes()
                    .description()
                    .equals("x")) throw new AssertionError("Missing metadata");
                assertRendered((Path) saved.thumbnail());
            })
            .click(FormaUi.label("Preview"))
            .click(FormaUi.label("+"))
            .click(FormaUi.help("repeat vertically", "Cycle repeat axis"))
            .click(FormaUi.label("+"))
            .click(FormaUi.help("one block gap", "Widen the gap"))
            .scroll(orbit, 120)
            .drag(orbit)
            .to(window -> {
                Point next = FormaUi.centerOfHelp("Next material")
                    .apply(window);
                return next == null ? null : new Point(next.x + 201, next.y + 217);
            })
            .overFrames(6)
            .withinTicks(40)
            .capture("repeated-schematic")
            .click(FormaUi.label("Copy changes"))
            .awaitClient("four copies need three more of each block", c -> {
                var notices = c.screen(EditorScreen.class)
                    .workspace()
                    .toastTexts();
                // Some launchers provide a working clipboard even in a headless JVM.
                if (java.awt.GraphicsEnvironment.isHeadless()
                    && notices.contains("Clipboard unavailable · Changes not copied")) return;
                if (!notices.contains("Copied changes from clipboard to preview"))
                    throw new AssertionError("Missing comparison notice " + notices);
                String changes = EditorScreen.CLIPBOARD.read();
                if (!changes.contains("3\t0\tminecraft:glass\t0\t1\t4"))
                    throw new AssertionError("Missing glass change");
            })
            .click(FormaUi.label("Back"))
            .awaitClient("review leaves the clipboard unchanged", c -> {
                if (((EditorScreen) c.screen()).builds()
                    .clipboard().cells.size() != 3) throw new AssertionError("Preview changed the clipboard");
            })
            .click(FormaUi.label("History"))
            .capture("previous-version")
            .click(FormaUi.label("Restore version"))
            .click(FormaUi.label("Confirm restore"))
            .awaitClient("restored original notes and favorite", c -> {
                Workspace.Schematic saved = listed(files);
                if (!saved.favorite() || !new Workspace.Notes("qa", "", List.of("tower")).equals(saved.notes()))
                    throw new AssertionError("Restore did not recover original notes");
            })
            .key(Keyboard.KEY_ESCAPE, '\0')
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> FormaUi.assertClosed(c.screen()))
            .succeed();
    }

    private static void delete(SchematicFiles files) {
        try {
            Path history = files.sidecar(NAME, SchematicFiles.EXTENSION)
                .toPath()
                .getParent()
                .resolve(".forma-versions")
                .resolve(NAME + SchematicFiles.EXTENSION);
            for (long version : files.versions(NAME)) {
                Path snapshot = history.resolve(Long.toString(version));
                for (String part : List.of("build", SchematicFiles.NOTES, SchematicFiles.THUMBNAIL))
                    Files.deleteIfExists(snapshot.resolve(part));
                Files.deleteIfExists(snapshot);
            }
            Files.deleteIfExists(history);
            for (String part : List
                .of(SchematicFiles.EXTENSION, SchematicFiles.NOTES, SchematicFiles.THUMBNAIL, ".forma.favorite"))
                Files.deleteIfExists(
                    files.sidecar(NAME, part)
                        .toPath());
        } catch (IOException absent) {
            // Nothing to clean up.
        }
    }

    private static ClientTarget field(String description, String help) {
        return FormaUi.widget(description, w -> w instanceof TextField field && field.help.startsWith(help));
    }

    private static Workspace.Schematic listed(SchematicFiles files) {
        try {
            for (Workspace.Schematic schematic : files.list()) if (schematic.name()
                .equals(NAME)) return schematic;
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
        throw new AssertionError(NAME + " not listed");
    }

    private static void assertRendered(Path thumbnail) {
        if (thumbnail == null) throw new AssertionError("No thumbnail");
        BufferedImage image;
        try {
            image = ImageIO.read(thumbnail.toFile());
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
        if (image.getWidth() != SchematicThumbnail.SIZE || image.getHeight() != SchematicThumbnail.SIZE)
            throw new AssertionError("Thumbnail " + image.getWidth() + "x" + image.getHeight());
        int opaque = 0;
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++) if (image.getRGB(x, y) >>> 24 == 255) opaque++;
        if (opaque < image.getWidth() * image.getHeight() / 10 || opaque == image.getWidth() * image.getHeight())
            throw new AssertionError(opaque + " opaque pixels; expected the build on a clear background");
    }

    private static ClientScenario type(ClientScenario scenario, String lowercaseLetters) {
        for (char letter : lowercaseLetters.toCharArray()) {
            scenario.key(Keyboard.getKeyIndex(String.valueOf(Character.toUpperCase(letter))), letter);
        }
        return scenario;
    }
}
