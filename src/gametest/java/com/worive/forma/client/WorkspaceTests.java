package com.worive.forma.client;

import static com.worive.forma.client.FormaUi.assertClosed;
import static com.worive.forma.client.FormaUi.camera;
import static com.worive.forma.client.FormaUi.editor;
import static com.worive.forma.client.FormaUi.state;
import static com.worive.forma.client.FormaUi.workspace;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.storage.WorldInfo;

import org.lwjgl.input.Keyboard;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClickTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientScenario;
import com.gtnewhorizons.horizonqa.api.client.ClientTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.gtnewhorizons.horizonqa.client.LwjglInput;
import com.worive.forma.client.editor.CameraViews;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.client.viewport.MoveHiding;
import com.worive.forma.client.viewport.PathTargets;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Fill;
import com.worive.forma.common.api.BuildRequest.Flood;
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Measure;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.SelectionShapes;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;
import com.worive.forma.server.WorldEnvironment;

import cpw.mods.fml.common.Loader;

@GameTestHolder(value = "forma", clientOnly = true)
public final class WorkspaceTests {

    private static final ClientTarget WORLD_PROPERTIES = FormaUi
        .button("workspace.world-properties", b -> "World properties".equals(b.help));
    private static final int PLATFORM_SIZE = 5;
    private static final int HOVER_HEIGHT = 7;
    private static final float LOOKING_DOWN = 85;
    private static final int MAX_FLIGHT_SPEED_STEPS = 100;
    private static final int NOON = 6000;
    private static final int FLOAT_HEIGHT = 4;

    @GameTest(timeoutTicks = 800)
    public static void heightBrushPreview(GameTestHelper helper) {
        Platform p = platform(helper, Blocks.stone);
        helper.setBlock(2, 1, 2, Blocks.dirt);
        helper.setBlock(3, 1, 2, Blocks.bedrock);
        lookingDownAtPlatform(helper).client("reserve a strip beside the rise", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            workspace(screen).selectTool(Tool.SCULPT);
            int size = state.brushSize, strength = state.sculptStrength;
            var mode = state.sculptMode;
            var falloff = state.sculptFalloff;
            var footprint = state.brushFootprint;
            c.afterTest(() -> {
                state.globalMask.clearReserved();
                state.brushSize = size;
                state.brushFootprint = footprint;
                state.sculptMode = mode;
                state.sculptStrength = strength;
                state.sculptFalloff = falloff;
            });
            state.selection.commit(
                new Cuboid(
                    p.block(1, 1),
                    p.at(1, 3)
                        .add(new BlockPos(0, 2, 0))),
                false);
            state.globalMask.reserve(state.selection, true);
            state.selection.commit(
                new Cuboid(
                    p.first,
                    p.at(4, 4)
                        .add(new BlockPos(0, 2, 0))),
                false);
            state.brushSize = 3;
            state.brushFootprint = Brush.Footprint.CUBE;
            state.sculptMode = Terrain.Mode.RAISE;
            state.sculptStrength = 2;
            state.sculptFalloff = Terrain.Falloff.FLAT;
            camera(screen).lookAlong(-28, 32);
            camera(screen).frame(state.selection.outlines(), null);
        })
            .awaitClient("aim at dirt", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, p.at(2, 2));
                if (point == null) throw new AssertionError("Waiting for camera");
                LwjglInput.move(screen, point.x, point.y);
            })
            .awaitClient("five editable columns two high", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.affected != 10) throw new AssertionError(state.targetPreviewStatus);
            })
            .capture("raise-two")
            .client("reduce height without moving", c -> state(c.screen(EditorScreen.class)).sculptStrength = 1)
            .awaitClient("five additions", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.affected != 5) throw new AssertionError(state.targetPreviewStatus);
            })
            .server("change one brush column to bedrock", () -> helper.setBlock(3, 0, 1, Blocks.bedrock))
            .awaitClient("the stationary brush skips the new bedrock", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.affected != 4) throw new AssertionError(state.targetPreviewStatus);
            })
            .server("restore the brush column", () -> helper.setBlock(3, 0, 1, Blocks.stone))
            .awaitClient("the stationary brush includes restored stone", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.affected != 5) throw new AssertionError(state.targetPreviewStatus);
            })
            .capture("raise-one")
            .rightClick(FormaUi.block("raise one", p.at(2, 2)))
            .awaitServer("each previewed column grows by one", () -> {
                helper.assertBlockPresent(Blocks.dirt, 2, 2, 2);
                helper.assertBlockPresent(Blocks.air, 3, 2, 2);
                for (int z = 1; z <= 3; z++) {
                    helper.assertBlockPresent(Blocks.air, 1, 1, z);
                    if (z == 2) continue;
                    helper.assertBlockPresent(Blocks.stone, 2, 1, z);
                    helper.assertBlockPresent(Blocks.stone, 3, 1, z);
                }
            })
            .client("inspect the result", c -> LwjglInput.move(c.screen(), 1, 1))
            .capture("raised")
            .client("inspect reserved volume", c -> state(c.screen(EditorScreen.class)).globalMask.inspecting = true)
            .client("undo inspection", c -> workspace(c.screen(EditorScreen.class)).undo())
            .client("selection intact", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.globalMask.inspecting || state.selection.count() != 100) throw new AssertionError();
            })
            .server("build intact", () -> helper.assertBlockPresent(Blocks.dirt, 2, 2, 2))
            .click(FormaUi.help("undo raise", "Undo the last edit"))
            .awaitServer("restore original height", () -> helper.assertBlockPresent(Blocks.air, 2, 2, 2))
            .succeed();
    }

    @GameTest(timeoutTicks = 800)
    public static void airReplacement(GameTestHelper helper) {
        Platform p = platform(helper, Blocks.stone);
        helper.setBlock(2, 0, 2, Blocks.stonebrick);
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), p).click(FormaUi.label("Fill…"));
        type(scenario, "air").key(Keyboard.KEY_RETURN, (char) 13)
            .awaitClient("explicit Air fill", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var preview = screen.builds()
                    .impact();
                if (preview == null || preview.changes() != 25
                    || !"minecraft:air".equals(state(screen).material.registry))
                    throw new AssertionError("Waiting for Air fill");
            })
            .capture("air-fill")
            .client("limit to stone brick", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.replacing = true;
                state.replaceSources.clear();
                state.replaceSources.add(new EditorState.MatchEntry(STONE_BRICKS));
            })
            .click(FormaUi.label("Replace 1"))
            .awaitServer("only one removal", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 0, 2);
                helper.assertBlockPresent(Blocks.stone, 1, 0, 2);
            })
            .click(FormaUi.help("undo removal", "Undo the last edit"))
            .awaitServer("restore brick", () -> helper.assertBlockPresent(Blocks.stonebrick, 2, 0, 2))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void sphereAir(GameTestHelper helper) {
        Platform p = platform(helper, Blocks.stone);
        helper.setBlock(2, 1, 2, Blocks.dirt);
        helper.setBlock(3, 1, 2, Blocks.bedrock);
        ClientScenario scenario = lookingDownAtPlatform(helper).client("prepare brush", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState previous = state(screen);
            var footprint = previous.brushFootprint;
            int size = previous.brushSize;
            Material material = previous.material;
            boolean weighted = previous.weightedFill, volume = previous.paintVolume;
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> {
                previous.brushSize = size;
                previous.brushFootprint = footprint;
                previous.paintVolume = volume;
                previous.material = material;
                previous.weightedFill = weighted;
            });
            // The footer returns to Paint's saved size. A larger sphere buries the second stamp target.
            previous.brushSize = 3;
            workspace(screen).selectTool(Tool.SCULPT);
            state(screen).weightedFill = false;
            camera(screen).lookAlong(-28, 32);
            camera(screen).frame(List.of(new Cuboid(p.first, p.at(4, 4))), null);
        })
            .click(FormaUi.label("Sphere brush · Material / Air"))
            .awaitClient("restore the three-block Paint brush", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.PAINT || state.brushSize != 3 || state.brushFootprint != Brush.Footprint.SPHERE)
                    throw new AssertionError(state.tool + " " + state.brushSize + " " + state.brushFootprint);
            })
            .click(FormaUi.help("Paint output picker", "Choose a block from the palette"));
        type(scenario, "air").capture("air-search")
            .key(Keyboard.KEY_RETURN, (char) 13)
            .awaitClient("Air selected", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.paintVolume || !"minecraft:air".equals(state.material.registry))
                    throw new AssertionError(state.material.name);
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, p.at(2, 2));
                LwjglInput.move(screen, point.x, point.y);
            })
            .capture("air-hover")
            .rightClick(FormaUi.block("carve", p.at(2, 2)))
            .awaitServer("clear the rise but keep bedrock", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                helper.assertBlockPresent(Blocks.air, 2, 0, 2);
                helper.assertBlockPresent(Blocks.bedrock, 3, 1, 2);
            })
            .client("leave terrain", c -> LwjglInput.move(c.screen(), 1, 1))
            .capture("carved")
            .click(FormaUi.help("undo carve", "Undo the last edit"))
            .awaitServer("restore uneven ground", () -> {
                helper.assertBlockPresent(Blocks.dirt, 2, 1, 2);
                p.assertAll(Blocks.stone);
            })
            .capture("undo-carve")
            .client("prepare another stroke", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                state.material = STONE_BRICKS;
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, p.block(1, 1));
                LwjglInput.mouse(screen, point.x, point.y, 1, true);
            })
            .key(Keyboard.KEY_ESCAPE, (char) 0)
            .client("release cancelled stroke", c -> LwjglInput.mouse(c.screen(), 1, 1, 1, false))
            .server("cancel left the platform alone", () -> p.assertAll(Blocks.stone))
            .client("aim at flat stone", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, p.block(1, 1));
                LwjglInput.move(screen, point.x, point.y);
            })
            .capture("sphere-hover")
            .rightClick(FormaUi.block("add volume", p.block(1, 1)))
            .awaitServer("sphere includes air", () -> helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 1))
            .client("leave brush", c -> LwjglInput.move(c.screen(), 1, 1))
            .capture("sphere-applied")
            .rightClick(FormaUi.block("stamp again", p.at(1, 1)))
            .awaitServer("another sphere", () -> helper.assertBlockPresent(Blocks.stonebrick, 1, 2, 1))
            .click(FormaUi.help("undo last sphere", "Undo the last edit"))
            .awaitServer("one stroke undone", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 1);
                helper.assertBlockPresent(Blocks.air, 1, 2, 1);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void orthographicForeground(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos p = platform.center;
        lookingDownAtPlatform(helper).click(FormaUi.label("View"))
            .click(FormaUi.label("Orthographic"))
            .client("look diagonally across the platform from ground level", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                c.afterTest(() -> screen.state().guides.orthographic = false);
                camera(screen)
                    .restoreView(new EditorState.CameraView(p.x + 0.5, p.y + 1.5, p.z + 0.5, 35, 40, true, 0));
            })
            .capture("orthographic-low")
            .awaitClient("both sides of the eye plane are visible and pickable", c -> {
                var scene = c.screen(EditorScreen.class)
                    .viewport();
                PathTargets.assertTopPick(scene, new BlockPos(platform.last.x, p.y, platform.first.z));
                PathTargets.assertTopPick(scene, new BlockPos(platform.first.x, p.y, platform.last.z));
            })
            .client("pull back and reverse direction", c -> {
                var camera = camera(c.screen(EditorScreen.class));
                camera.restoreView(new EditorState.CameraView(p.x + 0.5, p.y + 4, p.z + 0.5, -145, 60, true, 0));
                camera.zoom(0, 0, -3);
            })
            .capture("orthographic-reverse")
            .awaitClient("zoom and rotation keep the same blocks pickable", c -> {
                var scene = c.screen(EditorScreen.class)
                    .viewport();
                PathTargets.assertTopPick(scene, new BlockPos(platform.last.x, p.y, platform.first.z));
                PathTargets.assertTopPick(scene, new BlockPos(platform.first.x, p.y, platform.last.z));
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Orthographic"))
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void faceDetailsAndCutaway(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("expand the box", c -> {
            EditorState state = state(c.screen(EditorScreen.class));
            state.selection.commit(new Cuboid(platform.first, platform.last.add(new BlockPos(0, 2, 0))), false);
            c.afterTest(() -> {
                state.guides.orthographic = false;
                state.isolated = false;
            });
        })
            .click(FormaUi.button("Select menu", b -> "Select".equals(b.label.get()) && b.help.isEmpty()))
            .click(FormaUi.label("Modify selection…"))
            .click(FormaUi.label("Up"))
            .capture("face-detail")
            .click(FormaUi.label("Bevel"))
            .awaitClient("top is three by three", c -> assertCount(c.screen(), 59))
            .click(FormaUi.button("Select menu", b -> "Select".equals(b.label.get()) && b.help.isEmpty()))
            .click(FormaUi.label("Undo selection"))
            .awaitClient("selection undo restores full box", c -> assertCount(c.screen(), 75))
            .click(FormaUi.button("Select menu", b -> "Select".equals(b.label.get()) && b.help.isEmpty()))
            .click(FormaUi.label("Modify selection…"))
            .click(FormaUi.label("Up"))
            .click(FormaUi.label("Inset face"))
            .awaitClient("inset keeps one face", c -> assertCount(c.screen(), 9))
            .click(FormaUi.button("Select menu", b -> "Select".equals(b.label.get()) && b.help.isEmpty()))
            .click(FormaUi.label("Undo selection"))
            .server("add a contrasting layer", () -> {
                helper.setBlock(2, 1, 2, Blocks.gold_block);
                helper.afterTest(() -> helper.setBlock(2, 1, 2, Blocks.air));
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Orthographic"))
            .client("frame the parallel projection", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                camera(screen).lookAlong(0, 90);
                camera(screen).frame(state(screen).selection.outlines(), null);
            })
            .capture("orthographic")
            .awaitClient("orthographic pick sees the gold block", c -> {
                EditorScreen s = c.screen(EditorScreen.class);
                if (!platform.at(2, 2)
                    .equals(PathTargets.pickCenter(s.viewport()))) throw new AssertionError("Wrong top cell");
            })
            .awaitClient("equal screen positions regardless of depth", c -> {
                EditorScreen s = c.screen(EditorScreen.class);
                BlockPos p = platform.first;
                Point near = gripPoint(s, p.x + 0.5, p.y + 2, p.z + 0.5);
                Point far = gripPoint(s, p.x + 0.5, p.y, p.z + 0.5);
                if (near == null || far == null || near.distance(far) > 2)
                    throw new AssertionError(near + " vs " + far);
            })
            .click(FormaUi.label("Isolate"))
            .click(FormaUi.label("Cutaway"))
            .click(
                FormaUi.widget(
                    "layers to hide",
                    w -> w instanceof TextField field && field.help.startsWith("Layers to hide")))
            .key(Keyboard.KEY_2, '2')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient(
                "hide the top two layers",
                c -> {
                    if (state(c.screen(EditorScreen.class)).guides.cutaway.layers() != 2)
                        throw new AssertionError("Wrong layer count");
                })
            .capture("cutaway")
            .click(FormaUi.label("Single layer"))
            .click(FormaUi.help("move one layer up", "Hide one fewer layer"))
            .awaitClient("show only the equipment layer", c -> {
                var screen = c.screen(EditorScreen.class);
                var cut = state(screen).guides.cutaway;
                assertCount(screen, 75);
                if (!cut.single() || cut.layers() != 1
                    || !platform.center.add(new BlockPos(0, 1, 0))
                        .equals(PathTargets.pickCenter(screen.viewport())))
                    throw new AssertionError("Wrong layer");
            })
            .capture("single-layer")
            .click(FormaUi.help("return to floor", "Hide one more layer"))
            .escape()
            .awaitClient("cutaway picks through gold and preserves selection", c -> {
                assertCount(c.screen(), 75);
                if (!platform.center.equals(
                    PathTargets.pickCenter(
                        c.screen(EditorScreen.class)
                            .viewport())))
                    throw new AssertionError("Hidden layer stopped the pick ray");
            })
            .click(FormaUi.label("Show world"))
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Orthographic"))
            .server("no writes", () -> {
                platform.assertAll(Blocks.stone);
                helper.assertBlockPresent(Blocks.gold_block, 2, 1, 2);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void extrudeSelectionFace(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        for (int i = 0; i < 5; i++) helper.setBlock(2, 0, i, Blocks.brick_block);
        double x = platform.center.x + 1, y = platform.center.y + 0.5, z = platform.center.z + 0.5;
        Point tip = new Point();
        Point end = new Point();
        Cuboid source = new Cuboid(platform.first, platform.block(2, 4));
        selectPlatform(lookingDownAtPlatform(helper), platform).click(FormaUi.label("Guides"))
            .capture("guides-menu")
            .click(FormaUi.label("Drag step · 1 block"))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("grab a three-wide box", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                c.afterTest(() -> { while (state.guides.dragStep() != 1) state.guides.cycleDragStep(); });
                if (state.guides.dragStep() != 2) throw new AssertionError("Expected two-block steps");
                restoreCopySettings(c, state);
                state.selection.commit(source, false);
                state.handles = EditorState.Handles.RESIZE;
            })
            .capture("extrude-source")
            .client("pull the face with Shift held", c -> beginCopyDrag(c, end, x, y, z, 1.25))
            .awaitClient("preview before mouse up", c -> assertCopyDrag(c, source, true))
            .capture("extrude-held")
            .server("held extrusion leaves the wall intact", () -> assertWall(helper, 2))
            .client("release Shift only", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', false))
            .awaitClient("ordinary resize resumes", c -> assertCopyDrag(c, source, false))
            .client("press Shift again", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', true))
            .awaitClient("extrusion resumes without moving", c -> assertCopyDrag(c, source, true))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("cancel before releasing the face", c -> {
                assertCopyDrag(c, source, false);
                endCopyDrag(c, end);
                assertCopyDrag(c, source, false);
            })
            .server("cancel leaves the wall intact", () -> assertWall(helper, 2))
            .client("hover over the positive X resize cube", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                ScreenMetrics metrics = pathMetrics(screen);
                Rect face = PathTargets.point(screen.viewport(), metrics, x, y, z);
                Rect target = PathTargets.point(screen.viewport(), metrics, x + 1.25, y, z);
                if (face == null || target == null) throw new AssertionError("Drag outside view");
                int dx = target.x - face.x;
                int dy = target.y - face.y;
                double length = Math.hypot(dx, dy);
                if (length == 0) throw new AssertionError("Positive X projects to a point");
                int offsetX = (int) Math.round(60 * dx / length);
                int offsetY = (int) Math.round(60 * dy / length);
                tip.setLocation(offsetGrip(screen, face, offsetX, offsetY));
                end.setLocation(offsetGrip(screen, target, offsetX, offsetY));
                LwjglInput.move(screen, tip.x, tip.y);
            })
            .capture("resize-square")
            .client("resize from the cube", c -> {
                LwjglInput.mouse(c.screen(), tip.x, tip.y, 0, true);
                LwjglInput.dragMove(c.screen(), end.x, end.y);
                LwjglInput.mouse(c.screen(), end.x, end.y, 0, false);
                EditorState state = state(c.screen(EditorScreen.class));
                assertCopySource(state, new Cuboid(platform.first, platform.last));
                state.selection.undo();
                assertCopySource(state, source);
                LwjglInput.move(c.screen(), tip.x, tip.y);
                LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', true);
            })
            .capture("extrude-arrow")
            .client("pull from the arrow tip", c -> {
                LwjglInput.mouse(c.screen(), tip.x, tip.y, 0, true);
                LwjglInput.dragMove(c.screen(), end.x, end.y);
            })
            .awaitClient("preview returns", c -> assertCopyDrag(c, source, true))
            .client("release into Stack review", c -> {
                endCopyDrag(c, end);
                EditorState state = state(c.screen(EditorScreen.class));
                assertCopySource(state, new Cuboid(platform.block(2, 0), platform.block(2, 4)));
                if (!state.copyDragHint.isEmpty() || state.tool != Tool.STACK
                    || state.stackCopies != 2
                    || !new BlockPos(1, 0, 0).equals(state.stackStep()))
                    throw new AssertionError(state.tool + " " + state.stackCopies + " " + state.stackStep());
            })
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("leaving review restores the entire selection", c -> assertCopyDrag(c, source, false))
            .client("repeat extrusion", c -> beginCopyDrag(c, end, x, y, z, 1.25))
            .awaitClient("ready to release", c -> assertCopyDrag(c, source, true))
            .client("review again", c -> endCopyDrag(c, end))
            .capture("extrude")
            .server("no writes before confirmation", () -> assertWall(helper, 2))
            .click(FormaUi.label("Stack 2 copies"))
            .awaitServer("two layers extruded", () -> assertWall(helper, 4))
            .click(FormaUi.help("undo extrusion", "Undo the last edit"))
            .awaitServer("one undo restores the wall", () -> assertWall(helper, 2))
            .client("start a direct extrusion", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                workspace(screen).selectTool(Tool.BOX);
                EditorState state = state(screen);
                state.selection.commit(source, false);
                state.handles = EditorState.Handles.RESIZE;
                beginCopyDrag(c, end, x, y, z, 1.25);
            })
            .awaitClient(
                "apply is available for this preview",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).canCommitDrag)
                        throw new AssertionError("Missing drag preview");
                })
            .capture("direct-extrusion")
            .client("apply while dragging", c -> {
                LwjglInput.mouse(c.screen(), end.x, end.y, 1, true);
                LwjglInput.mouse(c.screen(), end.x, end.y, 1, false);
                endCopyDrag(c, end);
                assertCopyDrag(c, source, false);
            })
            .awaitServer("direct extrusion matched the preview", () -> assertWall(helper, 4))
            .click(FormaUi.help("undo direct extrusion", "Undo the last edit"))
            .awaitServer("one undo restores the direct extrusion", () -> assertWall(helper, 2))
            .client("repeat the same wall with a gap", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                workspace(screen).selectTool(Tool.STACK);
                state.selection.commit(new Cuboid(platform.block(2, 0), platform.block(2, 4)), false);
                state.setStackCopies(1);
                state.setStackStep(new BlockPos(1, 0, 0));
            })
            .click(
                FormaUi.widget(
                    "air gap",
                    w -> w instanceof TextField field && field.help.startsWith("Blocks left untouched")))
            .key(Keyboard.KEY_UP, '\0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("one untouched column in the preview", c -> {
                if (!new BlockPos(2, 0, 0).equals(state(c.screen(EditorScreen.class)).stackStep()))
                    throw new AssertionError("Wrong step");
            })
            .capture("stack-spacing")
            .click(FormaUi.label("Stack 1 copy"))
            .awaitServer("leave the middle column alone", () -> {
                for (int j = 0; j < 5; j++) {
                    helper.assertBlockPresent(Blocks.stone, 3, 0, j);
                    helper.assertBlockPresent(Blocks.brick_block, 4, 0, j);
                }
            })
            .click(FormaUi.help("undo spaced copy", "Undo the last edit"))
            .awaitServer("undo spaced copy", () -> helper.assertBlockPresent(Blocks.stone, 4, 0, 2))
            .client("frame the selection at an angle", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                workspace(screen).selectTool(Tool.BOX);
                EditorState state = state(screen);
                state.handles = EditorState.Handles.RESIZE;
                Cuboid room = new Cuboid(platform.first, platform.last.add(new BlockPos(0, 3, 0)));
                state.selection.commit(room, false);
                camera(screen).lookAlong(-32, 27);
                camera(screen).frame(List.of(room), null);
                LwjglInput.move(screen, 1, 1);
            })
            .click(FormaUi.label("Guides"))
            .click(FormaUi.label("Snap resize to chunks"))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("horizontal snapping also shows chunk borders", c -> {
                var guides = state(c.screen(EditorScreen.class)).guides;
                c.afterTest(() -> {
                    guides.chunkBorders = false;
                    guides.chunkSnap = false;
                });
                if (!guides.chunkBorders || !guides.chunkSnap) throw new AssertionError("Missing chunk guides");
            })
            .capture("chunk-borders")
            .client("leave chunk layout", c -> state(c.screen(EditorScreen.class)).guides.toggleBorders())
            .capture("resize-angled")
            .client("show extrusion controls", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', true))
            .capture("extrude-angled")
            .client("compare the move gizmo at the same camera angle", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                LwjglInput.key(screen, Keyboard.KEY_LSHIFT, '\0', false);
                state(screen).handles = EditorState.Handles.MOVE;
            })
            .capture("move-angled")
            .succeed();
    }

    private static void assertWall(GameTestHelper helper, int lastBrick) {
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
            helper.assertBlockPresent(x >= 2 && x <= lastBrick ? Blocks.brick_block : Blocks.stone, x, 0, z);
        }
    }

    private static void restoreCopySettings(ClientTest c, EditorState state) {
        var handles = state.handles;
        var oldStep = state.stackStep;
        int copies = state.stackCopies;
        var mode = state.stackMode;
        boolean both = state.stackBothSides;
        c.afterTest(() -> {
            LwjglInput.release();
            state.stackMode = mode;
            state.stackBothSides = both;
            state.setStackStep(oldStep);
            state.setStackCopies(copies);
            state.handles = handles;
        });
    }

    private static Point offsetGrip(EditorScreen screen, Rect grip, int dx, int dy) {
        Rect shifted = new Rect(grip.x + dx, grip.y + dy, grip.width, grip.height);
        Rectangle area = FormaUi.toScreen(screen, workspace(screen), shifted);
        if (area == null) throw new AssertionError("Arrow outside view");
        return new Point(area.x + area.width / 2, area.y + area.height / 2);
    }

    private static void beginCopyDrag(ClientTest c, Point end, double x, double y, double z, double dx) {
        EditorScreen screen = c.screen(EditorScreen.class);
        Point start = gripPoint(screen, x, y, z);
        Point target = gripPoint(screen, x + dx, y, z);
        if (start == null || target == null) throw new AssertionError("Drag outside view");
        end.setLocation(target);
        LwjglInput.mouse(screen, start.x, start.y, 0, true);
        LwjglInput.key(screen, Keyboard.KEY_LSHIFT, '\0', true);
        LwjglInput.dragMove(screen, end.x, end.y);
    }

    private static void endCopyDrag(ClientTest c, Point end) {
        LwjglInput.mouse(c.screen(), end.x, end.y, 0, false);
        LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', false);
    }

    private static void assertCopyDrag(ClientTest c, Cuboid source, boolean preview) {
        EditorState state = state(c.screen(EditorScreen.class));
        if (state.tool != Tool.BOX || state.copyDragHint.isEmpty() == preview)
            throw new AssertionError("Tool " + state.tool + ", copy hint " + state.copyDragHint);
        assertCopySource(state, source);
    }

    private static void assertCopySource(EditorState state, Cuboid source) {
        List<Cuboid> boxes = state.selection.disjointSnapshot();
        if (boxes.size() != 1 || !source.min.equals(boxes.get(0).min) || !source.max.equals(boxes.get(0).max))
            throw new AssertionError("Copy source changed to " + boxes);
    }

    @GameTest(timeoutTicks = 900)
    public static void duplicateSelectionDrag(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(1, 0, 1, Blocks.brick_block);
        helper.setBlock(1, 0, 2, Blocks.gold_block);
        helper.setBlock(1, 0, 3, Blocks.brick_block);
        Cuboid source = new Cuboid(platform.block(1, 1), platform.block(1, 3));
        Point end = new Point();
        lookingDownAtPlatform(helper).rightClick(FormaUi.block("first corner", source.min))
            .rightClick(FormaUi.block("second corner", source.max))
            .awaitClient("select the patterned column", c -> assertCopyDrag(c, source, false))
            .client("drag the center one block east with Shift", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                restoreCopySettings(c, state);
                beginCopyDrag(c, end, source.min.x + 0.5, source.min.y + 0.5, platform.center.z + 0.5, 1);
            })
            .awaitClient("duplicate preview while held", c -> assertCopyDrag(c, source, true))
            .client("add two copies while dragging", c -> {
                LwjglInput.scroll(c.screen(), end.x, end.y, 120);
                LwjglInput.scroll(c.screen(), end.x, end.y, 120);
            })
            .awaitClient("wheel keeps the source selected", c -> assertCopyDrag(c, source, true))
            .capture("duplicate-held")
            .server("preview leaves the world intact", () -> assertDuplicateColumns(helper, 1))
            .client("release into Stack review", c -> {
                endCopyDrag(c, end);
                EditorState state = state(c.screen(EditorScreen.class));
                assertCopySource(state, source);
                if (!state.copyDragHint.isEmpty() || state.tool != Tool.STACK
                    || state.stackCopies != 3
                    || !new BlockPos(1, 0, 0).equals(state.stackStep()))
                    throw new AssertionError(state.tool + " " + state.stackCopies + " " + state.stackStep());
            })
            .server("review still requires confirmation", () -> assertDuplicateColumns(helper, 1))
            .client("refine the count without leaving the viewport", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                LwjglInput.scroll(screen, end.x, end.y, -120);
                if (state(screen).stackCopies != 2) throw new AssertionError("Wheel did not remove a copy");
                LwjglInput.scroll(screen, end.x, end.y, 120);
                if (state(screen).stackCopies != 3) throw new AssertionError("Wheel did not add a copy");
            })
            .capture("duplicate-review")
            .click(FormaUi.label("Stack 3 copies"))
            .awaitServer("three copies match the source", () -> assertDuplicateColumns(helper, 4))
            .click(FormaUi.help("undo duplicates", "Undo the last edit"))
            .awaitServer("one undo removes all copies", () -> assertDuplicateColumns(helper, 1))
            .awaitClient("ready to link", c -> {
                var screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .busy()) throw new AssertionError("Waiting for undo");
                if (!screen.builds()
                    .linkStackProblem()
                    .isEmpty())
                    throw new AssertionError(
                        screen.builds()
                            .linkStackProblem());
            })
            .click(FormaUi.label("Keep copies editable…"))
            .awaitClient("same three destinations as one editable group", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.editingSection() || !screen.builds()
                    .canPlaceShape()
                    || state.affected != 9
                    || !source.min.add(new BlockPos(1, 0, 0))
                        .equals(state.shapePin)
                    || state.shapeRepeat.count() != 3
                    || state.shapeRepeat.gap() != 0)
                    throw new AssertionError(
                        "Waiting for linked copies " + screen.builds()
                            .status() + " " + state.shapeRepeat + " " + state.shapePin + " " + state.affected);
            })
            .capture("duplicate-linked")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("back to independent copies with the same spacing", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.STACK || state.stackCopies != 3
                    || !state.stackStep()
                        .equals(new BlockPos(1, 0, 0)))
                    throw new AssertionError("Lost Stack preview");
            })
            .click(FormaUi.label("Keep copies editable…"))
            .awaitClient("group ready again", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!state(screen).editingSection() || !screen.builds()
                    .canPlaceShape()) throw new AssertionError("Waiting for group");
            })
            .server("linking only previews", () -> assertDuplicateColumns(helper, 1))
            .click(FormaUi.label("Place group"))
            .awaitServer("linked copies match drag", () -> assertDuplicateColumns(helper, 4))
            .awaitClient("aim at the last copy", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .busy() || state(screen).shapePinned()) throw new AssertionError("Waiting for placement");
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.block(4, 2));
                if (point == null) throw new AssertionError("Missing last bay");
                LwjglInput.move(screen, point.x, point.y);
            })
            .key(Keyboard.KEY_G, 'g')
            .awaitClient("reopen in place", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || state.suggestedBay() != 3)
                    throw new AssertionError("Waiting for the third bay");
            })
            .click(FormaUi.label("Leave opening"))
            .awaitClient("opening marks only the picked bay", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Cuboid expected = new Cuboid(platform.block(4, 1), platform.block(4, 3));
                Cuboid opening = state.openingBounds();
                if (state.shapeRepeat.opening() != 3 || opening == null
                    || !expected.min.equals(opening.min)
                    || !expected.max.equals(opening.max)) throw new AssertionError("Wrong opening");
            })
            .capture("picked-opening")
            .rightClick(FormaUi.block("move opening to middle bay", platform.block(3, 2)))
            .rightClick(FormaUi.block("miss the group", platform.block(0, 0)))
            .awaitClient("only the opening moved", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.shapeRepeat.opening() != 2 || state.bayAt(platform.block(2, 2)) != 1)
                    throw new AssertionError("Opening or group moved unexpectedly");
            })
            .capture("moved-opening")
            .server("moving the opening is a preview", () -> assertDuplicateColumns(helper, 4))
            .click(FormaUi.label("Leave opening"))
            .click(FormaUi.label("Detach bay…"))
            .client(
                "picked bay stays focused",
                c -> {
                    if (state(c.screen(EditorScreen.class)).detachBay() != 3)
                        throw new AssertionError("Wrong detach target");
                })
            .rightClick(FormaUi.block("first bay", platform.block(2, 2)))
            .client(
                "move detach highlight onto another bay",
                c -> {
                    if (state(c.screen(EditorScreen.class)).detachBay() != 1)
                        throw new AssertionError("Expected first bay");
                })
            .capture("picked-detach")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .key(Keyboard.KEY_ESCAPE, '\0')
            .server("cancelling the revision keeps every copy", () -> assertDuplicateColumns(helper, 4))
            .click(FormaUi.help("undo group", "Undo the last edit"))
            .awaitServer("undo group", () -> assertDuplicateColumns(helper, 1))
            .succeed();
    }

    private static void assertDuplicateColumns(GameTestHelper helper, int lastColumn) {
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
            boolean patterned = x >= 1 && x <= lastColumn && z >= 1 && z <= 3;
            Block block = z == 2 ? Blocks.gold_block : Blocks.brick_block;
            helper.assertBlockPresent(patterned ? block : Blocks.stone, x, 0, z);
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void rotationDrag(GameTestHelper helper) {
        Platform p = platform(helper, Blocks.stone);
        Point end = new Point();
        selectPlatform(lookingDownAtPlatform(helper), p).client("prepare Move rings", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            restoreCopySettings(c, state(screen));
            workspace(screen).selectTool(Tool.MOVE);
            state(screen).handles = EditorState.Handles.ROTATE;
        })
            .client("grab the horizontal ring", c -> beginRingDrag(c, end))
            .awaitClient("drag reuses the original block model", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                int degrees = PathTargets.ringDegrees(screen.viewport());
                if (Math.abs(degrees - 27) > 2 || !state(screen).moveTransform.identity()) throw new AssertionError(
                    "Unexpected ring preview " + degrees + " / " + state(screen).moveTransform);
            })
            .client("release commits the displayed angle", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                int degrees = PathTargets.ringDegrees(screen.viewport());
                LwjglInput.mouse(screen, end.x, end.y, 0, false);
                if (!state(screen).moveTransform.equals(BlockTransform.NONE.rotatedDegrees(1, degrees))
                    || PathTargets.ringDegrees(screen.viewport()) != 0) throw new AssertionError("Lost ring turn");
            })
            .client("start another rotation", c -> beginRingDrag(c, end))
            .awaitClient("second preview keeps the first angle", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (PathTargets.ringDegrees(screen.viewport()) == 0) throw new AssertionError("Missing second ring");
                BlockTransform before = state(screen).moveTransform;
                LwjglInput.key(screen, Keyboard.KEY_ESCAPE, '\0', true);
                LwjglInput.key(screen, Keyboard.KEY_ESCAPE, '\0', false);
                LwjglInput.mouse(screen, end.x, end.y, 0, false);
                if (!state(screen).moveTransform.equals(before) || PathTargets.ringDegrees(screen.viewport()) != 0)
                    throw new AssertionError("Cancel changed the turn");
            })
            .succeed();
    }

    private static void beginRingDrag(ClientTest c, Point end) {
        EditorScreen screen = c.screen(EditorScreen.class);
        Rect panel = workspace(screen).viewport();
        ScreenMetrics metrics = pathMetrics(screen);
        Cuboid span = Cuboid.span(state(screen).selection.outlines());
        Cuboid center = state(screen).moveTransform.apply(span, span);
        Point start = offsetGrip(screen, PathTargets.ring(screen.viewport(), metrics, panel, center, 135), 0, 0);
        end.setLocation(offsetGrip(screen, PathTargets.ring(screen.viewport(), metrics, panel, center, 162), 0, 0));
        LwjglInput.mouse(screen, start.x, start.y, 0, true);
        LwjglInput.dragMove(screen, end.x, end.y);
    }

    @GameTest(timeoutTicks = 1200)
    public static void directManipulation(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos pin = platform.at(2, 2);
        BlockPos pivot = pin.add(new BlockPos(-1, 1, -1));
        Cuboid expected = new Cuboid(pivot.add(new BlockPos(-2, -1, 0)), pivot.add(new BlockPos(0, 0, 3)));
        helper.afterTest(
            () -> {
                for (BlockPos pos : expected) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        double x = platform.last.x + 1, y = platform.last.y + 0.5, z = platform.last.z + 1;
        ClientTarget edge = ClientTarget
            .point("positive XZ edge", window -> gripPoint(editor(window), x, y, z), window -> true);
        ClientTarget face = ClientTarget.point(
            "positive X face",
            window -> gripPoint(editor(window), pin.x + 2, pin.y + 1, pin.z + 0.5),
            window -> true);
        selectPlatform(lookingDownAtPlatform(helper), platform).key(Keyboard.KEY_H, 'h')
            .client("hover over the resize edge", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point point = gripPoint(screen, x, y, z);
                LwjglInput.move(screen, point.x, point.y);
            })
            .capture("box-edge")
            .client("hover over the selected face", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point point = gripPoint(screen, x - 1, y + 0.5, z - 1);
                LwjglInput.move(screen, point.x, point.y);
            })
            .capture("box-grips")
            .drag(edge)
            .to(window -> gripPoint(editor(window), x + 1, y, z + 1))
            .overFrames(8)
            .client("one edge drag is a single undoable selection change", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                Cuboid box = state.selection.activeBox();
                if (state.handles != EditorState.Handles.RESIZE || !box.min.equals(platform.first)
                    || !box.max.equals(platform.last.add(new BlockPos(1, 0, 1))))
                    throw new AssertionError("Unexpected resized bounds " + box.min + " to " + box.max);
                state.selection.undo();
                if (!platform.last.equals(state.selection.activeBox().max))
                    throw new AssertionError("Drag added more than one selection change");
                Shape saved = state.shape;
                boolean separate = state.separateShapeXZ;
                boolean path = state.pathMode;
                Material material = state.material;
                workspace(screen).selectTool(Tool.SHAPE);
                state.pathMode = false;
                boolean clipped = state.clipsShape();
                if (clipped) state.toggleShapeClipping();
                c.afterTest(() -> {
                    state.clearShape();
                    state.shape = saved;
                    state.separateShapeXZ = separate;
                    if (clipped) state.toggleShapeClipping();
                    state.pathMode = path;
                    state.material = material;
                    state.frame.local = false;
                    state.handles = EditorState.Handles.ALL;
                });
                state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 3, 2, 3);
                state.separateShapeXZ = false;
                state.shapePin = pin;
                state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
                workspace(screen).pickMaterial();
            })
            .key(Keyboard.KEY_H, 'h')
            .drag(face)
            .to(window -> gripPoint(editor(window), pin.x + 3, pin.y + 1, pin.z + 0.5))
            .overFrames(8)
            .client("the dragged face fixes the opposite side", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Cuboid bounds = state.shape.bounds(state.shapePin);
                if (!bounds.min.equals(pin.add(new BlockPos(-1, 0, -1))) || state.shape.width() != 4
                    || !state.separateShapeXZ
                    || state.shape.depth() != 3)
                    throw new AssertionError("Resized shape " + state.shape + " at " + state.shapePin);
                transformChord(c, Keyboard.KEY_P, 'p');
                List<Workspace.Shortcut> hints = EditorShortcut.footer(
                    state,
                    c.screen(EditorScreen.class)
                        .builds(),
                    false,
                    false,
                    Keyboard.KEY_RSHIFT);
                if (hints.size() != 3 || !hints.get(0)
                    .action()
                    .equals("Pick pivot")
                    || !hints.get(1)
                        .action()
                        .equals("Use center")
                    || !hints.get(2)
                        .action()
                        .equals("Cancel"))
                    throw new AssertionError("Unexpected pivot hints " + hints);
            })
            .click(pathPoint("choose a top corner pivot", pivot))
            .client("turn about the picked block", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.frame.custom() || state.frame.picking) throw new AssertionError("No pivot");
                transformChord(c, Keyboard.KEY_R, 'r');
            })
            .key(Keyboard.KEY_L, 'l')
            .awaitClient("pivot remains fixed after quarter turn", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Cuboid source = state.shape.bounds(state.shapePin);
                if (state.shapeTurn.identity() || !state.frame.local
                    || !pivot.equals(state.frame.landed(source, state.shapeTurn))
                    || !state.shapeBlocks(state.shapePin, 256)
                        .contains(pivot))
                    throw new AssertionError(
                        "Expected pivot " + pivot
                            + ", got "
                            + state.frame.landed(source, state.shapeTurn)
                            + " at "
                            + state.shapePin
                            + " under "
                            + state.shapeTurn);
            })
            .capture("local-pivot")
            .client("start a second pick", c -> transformChord(c, Keyboard.KEY_P, 'p'))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("Escape retains the first pivot and the shape", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.frame.picking || !state.frame.custom() || state.shapePin == null)
                    throw new AssertionError("Lost preview or pivot");
                List<BlockPos> preview = state.shapeBlocks(state.shapePin, 256);
                if (preview.size() != expected.volume()) throw new AssertionError("Wrong preview size");
                for (BlockPos pos : expected) if (!preview.contains(pos)) throw new AssertionError("Missing " + pos);
            })
            .click(FormaUi.label("Place shape"))
            .awaitServer(
                "each preview block is placed",
                () -> assertManipulatedShape(helper, expected, Blocks.stonebrick))
            .awaitClient("placement releases the pivot", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.shapePinned() || state.frame.custom()) throw new AssertionError("Pivot still active");
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo clears the placed shape", () -> assertManipulatedShape(helper, expected, Blocks.air))
            .succeed();
    }

    private static void assertManipulatedShape(GameTestHelper helper, Cuboid box, Block expected) {
        for (BlockPos pos : box) {
            if (helper.getWorld()
                .getBlock(pos.x, pos.y, pos.z) != expected)
                throw new AssertionError("Expected " + expected + " at " + pos);
        }
    }

    private static Point gripPoint(EditorScreen screen, double x, double y, double z) {
        if (screen == null) return null;
        Rect bounds = PathTargets.point(screen.viewport(), pathMetrics(screen), x, y, z);
        Rectangle area = bounds == null ? null : FormaUi.toScreen(screen, workspace(screen), bounds);
        return area == null ? null : new Point(area.x + area.width / 2, area.y + area.height / 2);
    }

    private static void transformChord(ClientTest c, int key, char character) {
        LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', true);
        LwjglInput.key(c.screen(), key, character, true);
        LwjglInput.key(c.screen(), key, character, false);
        LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', false);
    }

    @GameTest(timeoutTicks = 1000)
    public static void constructionGuides(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .click(
                FormaUi.widget(
                    "viewport height",
                    widget -> widget instanceof TextField field && field.help.startsWith("Selection Y ·")))
            .key(Keyboard.KEY_3, '3')
            .key(Keyboard.KEY_RETURN, '\r')
            .client("resize from corner A", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Cuboid box = state.selection.activeBox();
                if (box == null || !box.cornerA.equals(platform.first) || box.max.y != platform.first.y + 2)
                    throw new AssertionError("Viewport size did not reach the active selection");
                c.afterTest(() -> {
                    state.guides.clear();
                    state.guides.snap = false;
                });
            })
            .click(FormaUi.label("Guides"))
            .click(FormaUi.label("Construction plane"))
            .rightClick(FormaUi.block("anchor to top face", platform.first))
            .click(FormaUi.label("Guides"))
            .click(FormaUi.label("Snap to edges"))
            .rightClick(FormaUi.block("snap to center", platform.center))
            .client("place above the surface", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.at(2, 2)
                    .equals(state.first))
                    throw new AssertionError(
                        "Expected the upper plane at " + platform.at(2, 2) + ", got " + state.first);
            })
            .rightClick(FormaUi.block("snap to edge", platform.last))
            .awaitClient("both points on the same plane", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Cuboid box = state.selection.activeBox();
                if (box == null || !box.min.equals(platform.at(2, 2))
                    || !box.max.equals(platform.at(4, 4))
                    || state.guides.hover == null
                    || !state.guides.snap) throw new AssertionError("Plane and selection diverged");
            })
            .capture("construction-guides")
            .client("distribute from minimum corner", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                int copies = state.stackCopies;
                EditorState.StackMode mode = state.stackMode;
                BlockPos step = state.stackStep;
                c.afterTest(() -> {
                    state.stackMode = mode;
                    state.stackCopies = copies;
                    state.setStackStep(step);
                });
                workspace(screen).selectTool(Tool.STACK);
                state.stackMode = EditorState.StackMode.LINE;
                state.stackCopies = 2;
            })
            .rightClick(FormaUi.block("last copy", platform.first))
            .client("fit the copies and change the spacing", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!new BlockPos(-1, 0, -1).equals(state.stackStep()))
                    throw new AssertionError("Two-copy step " + state.stackStep());
                state.stackCopies = 1;
                if (!new BlockPos(-2, 0, -2).equals(state.stackStep()))
                    throw new AssertionError("Single copy lost its endpoint");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void distantViewports(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos far = new BlockPos(platform.center.x + 384, platform.center.y, platform.center.z);
        WorldServer world = helper.getWorld();
        world.setBlock(far.x, far.y, far.z, Blocks.gold_block);
        helper.afterTest(() -> world.setBlockToAir(far.x, far.y, far.z));
        lookingDownAtPlatform(helper).click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .click(FormaUi.help("add", "Add viewport"))
            .client("new tab", c -> {
                Workspace ui = workspace((EditorScreen) c.screen());
                if (ui.views.active() != 1 || ui.views.count() != 1) throw new AssertionError("Expected new tab");
            })
            .click(FormaUi.help("close", "Close active viewport"))
            .click(FormaUi.help("split", "Split side by side"))
            .client("aim inactive camera beyond player view distance", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (workspace(screen).views.open(1)) throw new AssertionError("Closed tab retained");
                camera(screen).select(workspace(screen).views.tab(1));
                camera(screen)
                    .restoreView(new EditorState.CameraView(far.x + 0.5, far.y + 5, far.z + 0.5, 0, 90, true, 0));
                camera(screen).select(0);
            })
            .awaitClient("both camera areas loaded", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.theWorld.getBlock(far.x, far.y, far.z) != Blocks.gold_block
                    || mc.theWorld.getBlock(platform.center.x, platform.center.y, platform.center.z) != Blocks.stone)
                    throw new AssertionError("Missing camera chunk");
            })
            .server("edit distant block", () -> world.setBlock(far.x, far.y, far.z, Blocks.diamond_block))
            .awaitClient("inactive camera receives block changes", c -> {
                if (Minecraft.getMinecraft().theWorld.getBlock(far.x, far.y, far.z) != Blocks.diamond_block)
                    throw new AssertionError("Missing distant update");
            })
            .capture("distant")
            .click(FormaUi.help("focus far", "Activate viewport 3"))
            .awaitServer("player follows distant camera", () -> {
                if (Math.abs(
                    ((net.minecraft.entity.player.EntityPlayerMP) world.playerEntities.get(0)).managedPosX - far.x) > 2)
                    throw new AssertionError("Waiting for camera change");
            })
            .client("original terrain remains visible", c -> {
                if (Minecraft.getMinecraft().theWorld.getBlock(platform.center.x, platform.center.y, platform.center.z)
                    != Blocks.stone) throw new AssertionError("Original terrain unloaded");
            })
            .capture("refocused")
            .click(FormaUi.help("focus near", "Activate viewport 1"))
            .awaitServer("player returns to first camera", () -> {
                if (Math.abs(
                    ((net.minecraft.entity.player.EntityPlayerMP) world.playerEntities.get(0)).managedPosX
                        - platform.center.x)
                    > 2) throw new AssertionError("Waiting for camera return");
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .awaitClient("hidden camera releases distant chunk", c -> {
                if (!(Minecraft.getMinecraft().theWorld
                    .getChunkFromBlockCoords(far.x, far.z) instanceof net.minecraft.world.chunk.EmptyChunk))
                    throw new AssertionError("Hidden camera still loaded");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void viewportTabs(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).rightClick(FormaUi.catalogRow(Tool.SHAPE))
            .awaitClient("pinning keeps Select active", c -> assertTool(c.screen(), Tool.BOX))
            .capture("favorite-shape")
            .rightClick(
                FormaUi.button("unpin Shape", b -> b.help.startsWith(Tool.SHAPE.title + "\tRight-click to unpin")))
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .click(FormaUi.widget("quad", w -> "Four views".equals(w.tooltip(0, 0))))
            .awaitClient(
                "four panes",
                c -> {
                    if (workspace((EditorScreen) c.screen()).views.count() != 4)
                        throw new AssertionError("Expected quad");
                })
            .capture("quad")
            .key(Keyboard.KEY_F4, '\0')
            .awaitClient("focus uses the whole width", c -> {
                Workspace ui = workspace(c.screen(EditorScreen.class));
                if (ui.views.count() != 1 || ui.viewport().x != 0 || ui.viewport().width != ui.input.screen().width)
                    throw new AssertionError("Expected one full-width camera");
            })
            .capture("focus-mode")
            .escape()
            .awaitClient("Escape restores the quad and selection", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).views.count() != 4 || state(screen).selection.count() == 0)
                    throw new AssertionError("Lost layout or selection");
            })
            .rightClick(FormaUi.help("rename second camera", "Activate viewport 2"))
            .key(Keyboard.KEY_S, 's')
            .key(Keyboard.KEY_I, 'i')
            .key(Keyboard.KEY_D, 'd')
            .key(Keyboard.KEY_E, 'e')
            .key(Keyboard.KEY_RETURN, '\r')
            .click(FormaUi.label("side"))
            .client("turn second camera", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (workspace(screen).views.active() != 1) throw new AssertionError("Expected second camera");
                camera(screen).lookAlong(45, 30);
            })
            .click(FormaUi.widget("columns", w -> "Split side by side".equals(w.tooltip(0, 0))))
            .capture("columns")
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("close split workspace", c -> assertClosed(c.screen()))
            .client("reopen split workspace", c -> FormaUi.pressWorkspaceKey())
            .awaitScreen(EditorScreen.class)
            .awaitClient("split and active camera survived", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var views = workspace(screen).views;
                if (views.count() != 2 || views.active() != 1 || camera(screen).pitch() != 30)
                    throw new AssertionError("Lost split or active camera");
            })
            .click(FormaUi.label("side"))
            .click(FormaUi.help("rows", "Split top and bottom"))
            .capture("rows")
            .click(FormaUi.help("quad", "Four views"))
            .rightClick(ClientTarget.of("third pane center", window -> {
                EditorScreen screen = editor(window);
                if (screen == null) return null;
                Workspace ui = workspace(screen);
                Rectangle area = FormaUi.toScreen(screen, ui, ui.views.pane(2));
                return new ClickTarget("third pane", area, () -> true);
            }))
            .awaitClient("first click picks through the third camera", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                BlockPos first = state(screen).first;
                if (workspace(screen).views.active() != 2 || first == null || first.y != platform.center.y)
                    throw new AssertionError("Picked " + first);
            })
            .click(FormaUi.help("first camera", "Activate viewport 1"))
            .awaitClient(
                "original view retained",
                c -> {
                    if (camera((EditorScreen) c.screen()).pitch() < 80) throw new AssertionError("First view moved");
                })
            .click(FormaUi.widget("single", w -> "Single view".equals(w.tooltip(0, 0))))
            .click(FormaUi.help("second camera", "Activate viewport 2"))
            .awaitClient("second angle retained", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (workspace(screen).views.count() != 1 || camera(screen).pitch() != 30)
                    throw new AssertionError("Second view lost");
            })
            .click(FormaUi.help("settings", "Workspace settings"))
            .click(FormaUi.label("Viewport"))
            .click(FormaUi.label("Multiple viewports"))
            .click(FormaUi.label("3D view cube"))
            .capture("viewport-settings")
            .click(FormaUi.label("Done"))
            .awaitClient("second camera fills the viewport", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Workspace ui = workspace(screen);
                if (ui.activeViewport().y != ui.viewport().y || ui.views.active() != 1 || camera(screen).pitch() != 30)
                    throw new AssertionError("Expected the active camera without tabs");
            })
            .capture("without-tabs-or-cube")
            .client(
                "restore appearance",
                c -> workspace(c.screen(EditorScreen.class)).restoreInterface(ToolPreferences.Interface.DEFAULT))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void keyboardToolPresets(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        int[] expected = new int[1];
        ClientScenario scenario = lookingDownAtPlatform(helper).client("prepare weighted Paint", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Material material = state.material;
            int size = state.brushSize;
            boolean weighted = state.weightedFill;
            boolean started = state.fillMixStarted;
            List<EditorState.MixEntry> mix = List.copyOf(state.fillMix);
            EditorState.PatternMode mode = state.patternMode;
            long seed = state.patternSeed;
            Terrain.Intent intent = state.smoothIntent;
            c.afterTest(() -> {
                state.material = material;
                state.fillMix.clear();
                state.fillMix.addAll(mix);
                state.brushSize = size;
                state.weightedFill = weighted;
                state.fillMixStarted = started;
                state.patternMode = mode;
                state.patternSeed = seed;
                state.smoothIntent = intent;
            });
            workspace(screen).selectTool(Tool.PAINT);
            state.material = STONE;
            state.brushSize = 1;
            state.weightedFill = state.fillMixStarted = true;
            state.fillMix.clear();
            state.fillMix.add(new EditorState.MixEntry(new Material("Red wool", "minecraft:wool", 14, null)));
            state.fillMix.add(new EditorState.MixEntry(new Material("Blue wool", "minecraft:wool", 11, null)));
            state.fillMix.get(1).weight = 3;
            state.patternMode = EditorState.PatternMode.RANDOM;
            state.patternSeed = 42;
            expected[0] = state.outputPattern()
                .index(platform.center) == 0 ? 14 : 11;
        })
            .click(FormaUi.label("Presets"))
            .click(FormaUi.help("save Paint", "Save settings in slot 1"))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("prepare Smooth", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                workspace(screen).selectTool(Tool.SMOOTH);
                EditorState state = state(screen);
                state.weightedFill = false;
                state.fillMix.clear();
                state.smoothIntent = Terrain.Intent.ERODE;
                state.brushSize = 5;
            })
            .click(FormaUi.label("Presets"))
            .click(FormaUi.help("save Smooth", "Save settings in slot 2"))
            .key(Keyboard.KEY_ESCAPE, '\0');
        for (int i = 0; i < 5; i++) {
            scenario.key(Keyboard.KEY_6, '6')
                .client("Paint restored", c -> {
                    assertTool(c.screen(), Tool.PAINT);
                    EditorState state = state(c.screen(EditorScreen.class));
                    if (!state.usesFillMix() || state.fillMix.size() != 2
                        || state.fillMix.get(1).weight != 3
                        || state.patternSeed != 42
                        || state.brushSize != 1) throw new AssertionError("Paint settings");
                    state.smoothIntent = Terrain.Intent.KEEP;
                })
                .key(Keyboard.KEY_7, '7')
                .client("Smooth restored", c -> {
                    assertTool(c.screen(), Tool.SMOOTH);
                    assertIntent(c.screen(), Terrain.Intent.ERODE);
                    if (state(c.screen(EditorScreen.class)).brushSize != 5) throw new AssertionError("Smooth size");
                });
        }
        scenario.server("ten recalls left the platform untouched", () -> platform.assertAll(Blocks.stone))
            .key(Keyboard.KEY_6, '6')
            .capture("paint-recalled")
            .rightClick(FormaUi.block("paint platform", platform.center))
            .awaitServer("stroke placed the recalled wool variant", () -> {
                BlockPos pos = platform.center;
                helper.assertBlockPresent(Blocks.wool, 2, 0, 2);
                helper.assertEquals(
                    expected[0],
                    helper.getWorld()
                        .getBlockMetadata(pos.x, pos.y, pos.z),
                    "paint metadata");
            })
            .click(FormaUi.member("rail.search", Workspace::toolFilter))
            .key(Keyboard.KEY_7, '7')
            .client("focused search consumes the preset key", c -> {
                assertTool(c.screen(), Tool.PAINT);
                assertFilter(c.screen(), "7");
            })
            .key(Keyboard.KEY_BACK, '\b')
            .succeed();
    }

    @GameTest(timeoutTicks = 600)
    public static void worldPropertiesSetStorm(GameTestHelper helper) {
        WorldServer world = helper.getWorld();
        WorldInfo info = world.getWorldInfo();
        long before = world.getWorldTime();
        boolean raining = info.isRaining();
        boolean thundering = info.isThundering();
        helper.afterTest(() -> {
            world.setWorldTime(before);
            info.setRaining(raining);
            info.setThundering(thundering);
        });
        FormaUi.openWithoutSelection(
            ClientTest.scenario(helper)
                .server("clear weather", () -> {
                    info.setRaining(false);
                    info.setThundering(false);
                }))
            .capture("workspace")
            .click(WORLD_PROPERTIES)
            .awaitClient("Clear sky", c -> FormaUi.assertSelected(c.mainWindow(), "Sunny"))
            .capture("sunny")
            .click(FormaUi.label("Rain"))
            .awaitClient("Rain selected", c -> FormaUi.assertSelected(c.mainWindow(), "Rain"))
            .capture("rain")
            .click(FormaUi.label("Storm"))
            .awaitServer("storm reached the server", () -> {
                if (!info.isRaining() || !info.isThundering()) {
                    throw new AssertionError(
                        "Expected storm, raining=" + info.isRaining() + " thundering=" + info.isThundering());
                }
            })
            .awaitClient("Storm selected in world properties", c -> FormaUi.assertSelected(c.mainWindow(), "Storm"))
            .capture("storm")
            .click(FormaUi.help("Clock", "Edit time as"))
            .key(Keyboard.KEY_9, '9')
            .key(Keyboard.KEY_0, '0')
            .key(Keyboard.KEY_0, '0')
            .key(Keyboard.KEY_0, '0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("clock accepts ticks", () -> {
                int time = WorldEnvironment.read(world)
                    .time();
                if (time < 9000 || time > 9100) throw new AssertionError("Time of day " + time);
            })
            .click(FormaUi.label("Midnight"))
            .awaitServer("midnight during storm", () -> {
                int time = WorldEnvironment.read(world)
                    .time();
                if (time < 18_000 || time > 18_100) throw new AssertionError("Time of day " + time);
            })
            .capture("midnight-storm")
            .click(FormaUi.label("Sunny"))
            .awaitClient("Clear night", c -> FormaUi.assertSelected(c.mainWindow(), "Sunny"))
            .capture("midnight")
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> assertClosed(c.screen()))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void heightmapRoundTripStartsOnlyAPreview(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(2, 1, 2, Blocks.stone);
        helper.afterTest(() -> helper.setBlock(2, 1, 2, Blocks.air));
        String name = "forma-test-" + java.util.UUID.randomUUID();
        File folder = new File(Minecraft.getMinecraft().mcDataDir, "heightmaps");
        File image = new File(folder, name + ".png");
        boolean createdFolder = !folder.exists();
        if (image.exists()) throw new AssertionError("Heightmap test file already exists");
        helper.afterTest(() -> {
            if (image.exists() && !image.delete()) throw new AssertionError("Could not clean " + image);
            if (createdFolder) folder.delete(); // Only succeeds if still empty.
        });
        selectPlatform(lookingDownAtPlatform(helper), platform).awaitClient("raised center loaded", c -> {
            BlockPos middle = platform.center;
            if (Minecraft.getMinecraft().theWorld.getBlock(middle.x, middle.y + 1, middle.z) != Blocks.stone)
                throw new AssertionError("Center has not reached the client");
        })
            .client("include the peak in the active box", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                Material material = state.material;
                BlockClipboard before = screen.builds()
                    .clipboard();
                c.afterTest(() -> {
                    state.material = material;
                    screen.builds()
                        .loadClipboard(before);
                });
                state.material = STONE_BRICKS;
                state.selection.commit(new Cuboid(platform.first, platform.last.add(new BlockPos(0, 1, 0))), false);
            })
            .click(FormaUi.label("Schematics"))
            .click(FormaUi.label("Heightmap…"))
            .client("name the temporary PNG", c -> {
                Workspace ui = workspace(c.screen(EditorScreen.class));
                if (!(ui.input.focusedWidget() instanceof TextField field)) throw new AssertionError("No PNG field");
                field.set(name);
            })
            .capture("heightmap")
            .click(FormaUi.label("Export active box"))
            .awaitClient(
                "PNG exported",
                c -> { if (!image.isFile() || image.length() == 0) throw new AssertionError("Missing heightmap"); })
            .click(FormaUi.label("Preview paste"))
            .awaitClient("stone brick hill in the clipboard", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertTool(screen, Tool.CLIPBOARD);
                BlockClipboard hill = screen.builds()
                    .clipboard();
                if (hill == null || !hill.extent.equals(new BlockPos(4, 1, 4)) || hill.cells.size() != 26)
                    throw new AssertionError("Expected 25 base blocks and a peak");
                if (hill.cells.stream()
                    .noneMatch(
                        cell -> cell.offset.equals(new BlockPos(2, 1, 2)) && cell.block.equals(STONE_BRICKS.block())))
                    throw new AssertionError("Wrong peak");
            })
            .click(FormaUi.button("cancel the heightmap preview", button -> {
                String label = button.label.get();
                return "Cancel paste".equals(label) || "Stop placing".equals(label);
            }))
            .server("preview and cancel leave the source intact", () -> {
                platform.assertAll(Blocks.stone);
                helper.assertBlockPresent(Blocks.stone, 2, 1, 2);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void brushStrokeFeedback(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Point[] point = new Point[1];
        lookingDownAtPlatform(helper).client("prepare one-block Paint", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Material material = state.material;
            int size = state.brushSize;
            Terrain.Mode sculpt = state.sculptMode;
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> {
                state.material = material;
                state.brushSize = size;
                state.sculptMode = sculpt;
                workspace(screen).restoreInterface(ToolPreferences.Interface.DEFAULT);
            });
            workspace(screen).selectTool(Tool.PAINT);
            state.material = STONE_BRICKS;
            state.brushSize = 1;
        })
            .client("hold the brush over stone", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                point[0] = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.center);
                if (point[0] == null) throw new AssertionError("Platform center is out of view");
                LwjglInput.mouse(screen, point[0].x, point[0].y, 1, true);
            })
            .awaitClient("one highlighted block in a live stroke", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.stroke != EditorState.Stroke.ACTIVE || state.affected != 1)
                    throw new AssertionError(state.stroke + " with " + state.affected + " highlighted");
            })
            .capture("paint-live")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("release after cancelling the stroke", c -> {
                LwjglInput.mouse(c.screen(), point[0].x, point[0].y, 1, false);
                if (state(c.screen(EditorScreen.class)).stroke != EditorState.Stroke.IDLE)
                    throw new AssertionError("Stroke did not end");
            })
            .server("cancelled stroke left the stone intact", () -> platform.assertAll(Blocks.stone))
            .client("inspect Raise at high scale", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                workspace(screen).selectTool(Tool.SCULPT);
                state(screen).sculptMode = Terrain.Mode.RAISE;
                workspace(screen).scaleStep(3);
            })
            .resizeWindow(1280, 720)
            .awaitClient("compact brush layout", c -> {
                if (workspace(c.screen(EditorScreen.class)).input.screen().width != 984)
                    throw new AssertionError("Waiting for compact layout");
            })
            .capture("raise-compact")
            .click(FormaUi.label("Soft"))
            .client("widen the level center", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                int old = state.sculptTaper;
                int size = state.brushSize;
                c.afterTest(() -> {
                    state.sculptTaper = old;
                    state.brushSize = size;
                });
                state.brushSize = 5;
                state.sculptTaper = 35;
            })
            .capture("soft-taper")
            .click(FormaUi.label("Linear"))
            .awaitClient("linear falloff", c -> FormaUi.assertSelected(c.mainWindow(), "Linear"))
            .click(FormaUi.label("Flat"))
            .awaitClient("flat falloff", c -> FormaUi.assertSelected(c.mainWindow(), "Flat"))
            .click(FormaUi.label("Round"))
            .click(FormaUi.label("Flatten"))
            .awaitClient("flatten active", c -> FormaUi.assertSelected(c.mainWindow(), "Flatten"))
            .capture("flatten-compact")
            .click(FormaUi.label("Terrace"))
            .awaitClient("terrace active", c -> FormaUi.assertSelected(c.mainWindow(), "Terrace"))
            .capture("terrace-compact")
            .resizeWindow(1920, 1080)
            .succeed();
    }

    @GameTest(timeoutTicks = 600)
    public static void smoothIntentAndDistortSettings(GameTestHelper helper) {
        int[] seed = new int[1];
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("open the Smooth Brush", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.SMOOTH))
            .click(FormaUi.label("Erode"))
            .awaitClient("Erode chosen", c -> assertIntent(c.screen(), Terrain.Intent.ERODE))
            .click(FormaUi.label("Build up"))
            .awaitClient("Build up chosen", c -> assertIntent(c.screen(), Terrain.Intent.BUILD_UP))
            .capture("smooth-intent")
            .click(FormaUi.label("Keep volume"))
            .awaitClient("Keep volume chosen", c -> assertIntent(c.screen(), Terrain.Intent.KEEP))
            .client("open Generate / Deform", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.DEFORM))
            .click(FormaUi.label("Distort"))
            .click(FormaUi.label("Brush"))
            .awaitClient("Distort brush is ready", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (!state.distorting() || !state.formulaBrush
                    || state.distort() == null
                    || !state.distort()
                        .valid())
                    throw new AssertionError("Distort brush not ready");
                seed[0] = state.distortSeed;
            })
            .capture("distort")
            .click(FormaUi.label("New seed"))
            .awaitClient(
                "seed changed",
                c -> {
                    if (state((EditorScreen) c.screen()).distortSeed == seed[0])
                        throw new AssertionError("Seed unchanged");
                })
            .client("restore Generate", c -> {
                EditorState state = state((EditorScreen) c.screen());
                state.formulaMode = Formula.Mode.GENERATE;
                state.formulaBrush = false;
                state.distortSeed = seed[0];
            })
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> assertClosed(c.screen()))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void sparseGeneratePreviewReachesBothEndsOfALargeSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        lookingDownAtPlatform(helper).client("generate two thin walls across a large volume", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            String previous = state.generateExpression;
            Material material = state.material;
            boolean brush = state.formulaBrush;
            var mode = state.formulaMode;
            var coordinates = state.coordinates;
            c.afterTest(() -> {
                state.material = material;
                state.generateExpression = previous;
                state.formulaBrush = brush;
                state.formulaMode = mode;
                state.coordinates = coordinates;
            });
            workspace(screen).selectTool(Tool.DEFORM);
            state.formulaMode = Formula.Mode.GENERATE;
            state.coordinates = Expression.Coordinates.NORMALIZED;
            state.formulaBrush = false;
            state.material = STONE_BRICKS;
            state.generateExpression = "abs(x) == 1";
            state.selection.commit(
                new Cuboid(
                    platform.center.add(new BlockPos(-16, 1, -32)),
                    platform.center.add(new BlockPos(16, 64, 31))),
                false);
        })
            .awaitClient("both walls appear before applying", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.targetPreviewStatus.equals("8192 blocks in preview") || state.targetPreviewIncomplete)
                    throw new AssertionError("Expected both 4096-block walls, got " + state.targetPreviewStatus);
            })
            .client(
                "fill the volume beyond the model budget",
                c -> state(c.screen(EditorScreen.class)).generateExpression = "1")
            .awaitClient("no misleading partial model or counts", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.targetPreviewStatus.startsWith("Too many changes") || !state.targetPreviewIncomplete
                    || state.previewMaterials != null
                    || c.screen(EditorScreen.class)
                        .viewport()
                        .canCompare())
                    throw new AssertionError(state.targetPreviewStatus);
            })
            .client(
                "change the formula to keep just the far wall",
                c -> state(c.screen(EditorScreen.class)).generateExpression = "x == 1")
            .awaitClient("a valid preview replaces the warning", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.targetPreviewStatus.equals("4096 blocks in preview") || state.targetPreviewIncomplete)
                    throw new AssertionError(state.targetPreviewStatus);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void twistSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Cuboid tower = new Cuboid(platform.first.add(new BlockPos(0, 1, 0)), platform.last.add(new BlockPos(0, 6, 0)));
        lookingDownAtPlatform(helper).server("striped tower", () -> {
            helper.afterTest(() -> {
                for (int y = 1; y <= 6; y++)
                    for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(x, y, z, Blocks.air);
            });
            for (int y = 1; y <= 6; y++) for (int x = 0; x < 5; x++)
                for (int z = 0; z < 5; z++) helper.setBlock(x, y, z, x == 3 ? Blocks.gold_block : Blocks.stonebrick);
        })
            .awaitClient("tower arrives", c -> {
                BlockPos p = tower.max;
                if (Minecraft.getMinecraft().theWorld.getBlock(p.x - 1, p.y, p.z) != Blocks.gold_block)
                    throw new AssertionError("Waiting for stripe");
            })
            .client("frame the stripe", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                var prior = state.deformExpression;
                var mode = state.formulaMode;
                var coords = state.coordinates;
                boolean brush = state.formulaBrush;
                c.afterTest(() -> {
                    state.deformExpression = prior;
                    state.formulaMode = mode;
                    state.coordinates = coords;
                    state.formulaBrush = brush;
                });
                state.selection.commit(tower, false);
                camera(screen).lookAlong(-35, 24);
                camera(screen).frame(List.of(tower), null);
                workspace(screen).selectTool(Tool.DEFORM);
                state.formulaBrush = false;
                state.deformExpression = "x=x";
            })
            .click(FormaUi.label("Deform"))
            .capture("tower-before")
            .click(FormaUi.label("Twist"))
            .awaitClient("stripe moves in preview", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (!state.targetPreviewStatus.endsWith(" blocks in preview")
                    || state.targetPreviewStatus.startsWith("0 ")) throw new AssertionError(state.targetPreviewStatus);
            })
            .capture("tower-preview")
            .server("preview left the stripe untouched", () -> helper.assertBlockPresent(Blocks.gold_block, 3, 6, 1))
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("only the top turns a full quarter", () -> {
                for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                    helper.assertBlockPresent(x == 3 ? Blocks.gold_block : Blocks.stonebrick, x, 1, z);
                    helper.assertBlockPresent(z == 3 ? Blocks.gold_block : Blocks.stonebrick, x, 6, z);
                }
            })
            .awaitClient("turned stripe reaches client", c -> {
                BlockPos p = tower.max;
                if (Minecraft.getMinecraft().theWorld.getBlock(p.x, p.y, p.z - 1) != Blocks.gold_block)
                    throw new AssertionError("Waiting for updated blocks");
            })
            .client("inspect placed tower", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.BOX))
            .capture("tower-turned")
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo restores the vertical stripe", () -> {
                for (int y = 1; y <= 6; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
                    helper.assertBlockPresent(x == 3 ? Blocks.gold_block : Blocks.stonebrick, x, y, z);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void expressionPreviews(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("generate bricks inside a circle", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Material material = state.material;
            String generate = state.generateExpression;
            String deform = state.deformExpression;
            int size = state.brushSize;
            boolean brush = state.formulaBrush;
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> {
                state.material = material;
                state.generateExpression = generate;
                state.deformExpression = deform;
                state.brushSize = size;
                state.formulaBrush = brush;
                state.formulaMode = Formula.Mode.GENERATE;
            });
            workspace(screen).selectTool(Tool.DEFORM);
            state.material = STONE_BRICKS;
            state.formulaBrush = false;
            state.generateExpression = "radius=1; x^2 + z^2 < radius";
            state.deformExpression = "y += 1";
        })
            .click(FormaUi.label("Generate"))
            .awaitClient("only the inner nine blocks change", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("9 blocks in preview")) throw new AssertionError(status);
            })
            .capture("generate")
            .click(FormaUi.label("Union"))
            .awaitClient("union adds the rest of the plane", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
            })
            .capture("formula-union")
            .client("undo only the new operation", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("keyboard undo restores the circle", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("9 blocks in preview")) throw new AssertionError(status);
            })
            .client("restore the union", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("keyboard redo restores the plane", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
            })
            .click(FormaUi.label("Nodes"))
            .capture("formula-nodes")
            .click(FormaUi.label("On"))
            .awaitClient("paused union restores the circle", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("9 blocks in preview")) throw new AssertionError(status);
            })
            .click(FormaUi.button("restore union", b -> "Undo formula edit".equals(b.help)))
            .click(FormaUi.label("1  Union"))
            .click(
                FormaUi
                    .widget("result name", w -> w instanceof TextField f && f.help.startsWith("Optional result name")))
            .key(Keyboard.KEY_R, 'r')
            .key(Keyboard.KEY_I, 'i')
            .key(Keyboard.KEY_M, 'm')
            .click(FormaUi.label("Union"))
            .click(FormaUi.label("Use · rim"))
            .click(FormaUi.label("Cut"))
            .awaitClient("subtracting the same result clears the plane", c -> {
                EditorState s = state(c.screen(EditorScreen.class));
                if (!s.generateExpression.contains("!(rim)") || !s.targetPreviewStatus.equals("0 blocks in preview"))
                    throw new AssertionError(s.generateExpression + " " + s.targetPreviewStatus);
            })
            .capture("reuse-result")
            .click(FormaUi.button("undo cut", b -> "Undo formula edit".equals(b.help)))
            .click(FormaUi.button("undo name", b -> "Undo formula edit".equals(b.help)))
            .click(FormaUi.label("Nodes"))
            .click(FormaUi.button("undo union", b -> "Undo formula edit".equals(b.help)))
            .awaitClient("undo restores the circle", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("9 blocks in preview")) throw new AssertionError(status);
            })
            .client("preserve clipboard", c -> {
                var clipboard = workspace(c.screen(EditorScreen.class)).input.clipboard;
                String before = clipboard.read();
                c.afterTest(() -> clipboard.write(before));
            })
            .click(FormaUi.label("Presets"))
            .click(FormaUi.label("Copy design"))
            .client("prepare another draft", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!java.awt.GraphicsEnvironment.isHeadless() && !workspace(screen).input.clipboard.read()
                    .startsWith("Forma/")) throw new AssertionError("Missing design on the system clipboard");
                state(screen).generateExpression = "x>0";
            })
            .click(FormaUi.label("Presets"))
            .click(FormaUi.label("Paste design…"))
            .capture("shared-design")
            .client("review does not overwrite the draft", c -> {
                if (!state(c.screen(EditorScreen.class)).generateExpression.equals("x>0"))
                    throw new AssertionError("Premature load");
            })
            .click(FormaUi.label("Load preview"))
            .awaitClient("shared circle restores the same ghost", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("9 blocks in preview")) throw new AssertionError(status);
            })
            .capture("design-controls")
            .click(FormaUi.label("Edit formula"))
            .click(FormaUi.label("Controls only"))
            .click(FormaUi.label("Edit formula"))
            .client(
                "leave an incomplete expression",
                c -> state(c.screen(EditorScreen.class)).generateExpression = "x +")
            .awaitClient("invalid input clears the ghost", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.isEmpty()) throw new AssertionError(status);
            })
            .capture("invalid-expression")
            .click(FormaUi.label("Go to error"))
            .key(Keyboard.KEY_1, '1')
            .awaitClient("typed at the parser column and restored the preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.generateExpression.equals("x +1") || state.targetPreviewStatus.isEmpty())
                    throw new AssertionError(state.generateExpression + " " + state.targetPreviewStatus);
            })
            .click(FormaUi.label("Deform"))
            .awaitClient("sampling air removes the platform in preview only", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
                BlockPos pos = platform.center;
                if (Minecraft.getMinecraft().theWorld.getBlock(pos.x, pos.y, pos.z) != Blocks.stone)
                    throw new AssertionError("Preview changed the platform");
            })
            .capture("deform")
            .click(FormaUi.label("Twist"))
            .capture("deform-twist")
            .client("return to the air sampling test", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.deformExpression.startsWith("degrees=90;")) throw new AssertionError(state.deformExpression);
                state.deformExpression = "y += 1";
            })
            .click(FormaUi.label("Brush"))
            .client("hold a single Deform dab", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                state(screen).brushSize = 1;
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.center);
                if (point == null) throw new AssertionError("Platform center is out of view");
                LwjglInput.mouse(screen, point.x, point.y, 1, true);
            })
            .awaitClient("live brush preview replaces the selection preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.stroke != EditorState.Stroke.ACTIVE
                    || !state.targetPreviewStatus.equals("1 block in preview"))
                    throw new AssertionError(state.stroke + " " + state.targetPreviewStatus);
            })
            .capture("deform-live")
            .server("held brush has not written yet", () -> platform.assertAll(Blocks.stone))
            .client("release the brush", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.center);
                LwjglInput.mouse(screen, point.x, point.y, 1, false);
            })
            .awaitServer("release commits the dab", () -> helper.assertBlockPresent(Blocks.air, 2, 0, 2))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void distortPreviewUsesTheSeededWorldSamples(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.afterTest(() -> {
            for (int x = 0; x < PLATFORM_SIZE; x++)
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, 1, z, Blocks.air);
        });
        Cuboid region = new Cuboid(platform.first, platform.last.add(new BlockPos(0, 1, 0)));
        Map<BlockPos, Block> expected = new HashMap<>();
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("distort the platform and the air directly above it", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                workspace(screen).selectTool(Tool.DEFORM);
                state.selection.commit(region, false);
                state.formulaMode = Formula.Mode.DISTORT;
                state.formulaBrush = false;
                state.distortScale = 3;
                state.distortStrength = 2;
                state.distortSeed = 4242;
                c.afterTest(() -> {
                    state.formulaMode = Formula.Mode.GENERATE;
                    state.distortScale = 8;
                    state.distortStrength = 3;
                    state.distortSeed = 1;
                });
            })
            .click(FormaUi.label("New seed"))
            .awaitClient("preview counts the cells changed by the new seed", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                var world = Minecraft.getMinecraft().theWorld;
                int changed = 0;
                for (BlockPos pos : region) {
                    BlockPos from = state.distort()
                        .source(pos);
                    Block sampled = world.getBlock(from.x, from.y, from.z);
                    expected.put(pos, sampled);
                    if (sampled != world.getBlock(pos.x, pos.y, pos.z)) changed++;
                }
                if (changed == 0 || !state.targetPreviewStatus
                    .equals(changed == 1 ? "1 block in preview" : changed + " blocks in preview"))
                    throw new AssertionError("Expected " + changed + " block changes. " + state.targetPreviewStatus);
            })
            .capture("distort-selection")
            .click(FormaUi.label("Distort selection"))
            .awaitServer(
                "each previewed destination holds its old source block",
                () -> expected.forEach(
                    (pos, block) -> helper.assertTrue(
                        helper.getWorld()
                            .getBlock(pos.x, pos.y, pos.z) == block,
                        "distort at " + pos)))
            .succeed();
    }

    private static void assertIntent(GuiScreen screen, Terrain.Intent intent) {
        Terrain.Intent actual = state((EditorScreen) screen).smoothIntent;
        if (actual != intent) throw new AssertionError("Expected " + intent + ", got " + actual);
    }

    @GameTest(timeoutTicks = 600)
    public static void blockGravityToggleRoundTrip(GameTestHelper helper) {
        toggleRoundTrip(helper, "Block gravity", WorldProperties::gravityStopped, WorldEnvironment::toggleGravity);
    }

    @GameTest(timeoutTicks = 600)
    public static void liquidFlowToggleRoundTrip(GameTestHelper helper) {
        toggleRoundTrip(helper, "Liquid flow", WorldProperties::flowStopped, WorldEnvironment::toggleFlow);
    }

    @GameTest(timeoutTicks = 600)
    public static void fireSpreadToggleRoundTrip(GameTestHelper helper) {
        toggleRoundTrip(helper, "Fire spread", WorldProperties::fireStopped, WorldEnvironment::toggleFire);
    }

    @GameTest(timeoutTicks = 600)
    public static void freezeTimeToggleRoundTrip(GameTestHelper helper) {
        toggleRoundTrip(helper, "Freeze time", WorldProperties::frozen, WorldEnvironment::toggleDaylight);
    }

    private static void toggleRoundTrip(GameTestHelper helper, String label, Predicate<WorldProperties> stopped,
        Consumer<WorldServer> toggle) {
        WorldServer world = helper.getWorld();
        boolean before = stopped.test(WorldEnvironment.read(world));
        helper.afterTest(() -> { if (stopped.test(WorldEnvironment.read(world)) != before) toggle.accept(world); });
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(WORLD_PROPERTIES)
            .click(FormaUi.label(label))
            .awaitServer(label + " flipped", () -> assertStopped(world, label, stopped, !before))
            .click(FormaUi.label(label))
            .awaitServer(label + " restored", () -> assertStopped(world, label, stopped, before))
            .succeed();
    }

    private static void assertStopped(WorldServer world, String label, Predicate<WorldProperties> stopped,
        boolean expected) {
        if (stopped.test(WorldEnvironment.read(world)) != expected) {
            throw new AssertionError(label + " stopped should be " + expected);
        }
    }

    @GameTest(timeoutTicks = 600)
    public static void noonPresetSetsWorldTime(GameTestHelper helper) {
        WorldServer world = helper.getWorld();
        long before = world.getWorldTime();
        helper.afterTest(() -> world.setWorldTime(before));
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(WORLD_PROPERTIES)
            .click(FormaUi.label("Noon"))
            .awaitServer("time of day is noon", () -> {
                int time = WorldEnvironment.read(world)
                    .time();
                if (time < NOON || time > NOON + 100) throw new AssertionError("Time of day " + time);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 600)
    public static void escapeClosesPopupBeforeWorkspace(GameTestHelper helper) {
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(WORLD_PROPERTIES)
            .awaitClient(
                "popup open",
                c -> {
                    if (!workspace((EditorScreen) c.screen()).input.popupOpen()) throw new AssertionError("No popup");
                })
            .escape()
            .awaitClient("popup closed, workspace still open", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.popupOpen()) throw new AssertionError("Popup still open");
            })
            .escape()
            .awaitClient(
                "viewport paused",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .doesGuiPauseGame()) throw new AssertionError("Expected pause");
                })
            .escape()
            .awaitClient(
                "editor resumed",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .doesGuiPauseGame()) throw new AssertionError("Still paused");
                })
            .succeed();
    }

    @GameTest(timeoutTicks = 600)
    public static void viewportGameMenu(GameTestHelper helper) {
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .escape()
            .capture("game-menu")
            .client("open Minecraft options", c -> {
                EditorScreen editor = c.screen(EditorScreen.class);
                GuiScreen menu = GuiIngameMenu.class.cast(editor.menu.screen());
                clickMenu(editor, menu, menu.width / 2 - 50, menu.height / 4 + 90);
            })
            .client("open video settings", c -> {
                EditorScreen editor = c.screen(EditorScreen.class);
                GuiScreen options = GuiOptions.class.cast(editor.menu.screen());
                clickMenu(editor, options, options.width / 2 - 80, options.height / 6 + 100);
            })
            .capture("video-settings")
            .client("video settings remain inside the editor", c -> {
                GuiScreen video = c.screen(EditorScreen.class).menu.screen();
                if (video == null || video instanceof GuiOptions || video instanceof GuiIngameMenu)
                    throw new AssertionError("Expected video settings, got " + video);
                if (video instanceof GuiVideoSettings) {
                    EditorScreen editor = c.screen(EditorScreen.class);
                    var settings = Minecraft.getMinecraft().gameSettings;
                    boolean clouds = settings.clouds;
                    // Vanilla omits Advanced OpenGL on unsupported hardware, shifting Clouds left.
                    int x = video.width / 2 + (OpenGlHelper.field_153197_d ? 80 : -80);
                    clickMenu(editor, video, x, 146);
                    if (settings.clouds == clouds) throw new AssertionError("Clouds did not toggle");
                    clickMenu(editor, video, x, 146);
                    if (settings.clouds != clouds) throw new AssertionError("Clouds did not restore");
                }
            })
            .escape()
            .client("return to editing", c -> {
                EditorScreen editor = c.screen(EditorScreen.class);
                if (editor.menu.screen() instanceof GuiOptions options)
                    clickMenu(editor, options, options.width / 2, options.height / 6 + 178);
                if (!editor.menu.active()) {
                    LwjglInput.key(editor, Keyboard.KEY_ESCAPE, '\0', true);
                    LwjglInput.key(editor, Keyboard.KEY_ESCAPE, '\0', false);
                }
                GuiScreen menu = GuiIngameMenu.class.cast(editor.menu.screen());
                clickMenu(editor, menu, menu.width / 2, menu.height / 4 + 18);
                if (editor.menu.active() || Minecraft.getMinecraft().inGameHasFocus)
                    throw new AssertionError("Menu retained input or grabbed the cursor");
            })
            .succeed();
    }

    private static void clickMenu(EditorScreen editor, GuiScreen menu, int x, int y) {
        Workspace workspace = workspace(editor);
        Rectangle area = FormaUi.toScreen(editor, workspace, workspace.activeViewport());
        int px = area.x + x * area.width / menu.width;
        int py = area.y + y * area.height / menu.height;
        LwjglInput.mouse(editor, px, py, 0, true);
        LwjglInput.mouse(editor, px, py, 0, false);
    }

    @GameTest(timeoutTicks = 600)
    public static void toolRailFollowsResize(GameTestHelper helper) {
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .resizeWindow(1280, 800)
            .awaitClient("display is 1280x800", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.displayWidth != 1280 || mc.displayHeight != 800) {
                    throw new AssertionError("Display is " + mc.displayWidth + "x" + mc.displayHeight);
                }
            })
            .click(FormaUi.catalogRow(Tool.SHAPE))
            .awaitClient("Shape & Path active", c -> assertTool(c.screen(), Tool.SHAPE))
            .capture("shape-tool")
            .click(FormaUi.help("interface", "Workspace settings"))
            .click(FormaUi.label("150%"))
            .resizeWindow(1280, 720)
            .awaitClient("scale capped to keep the inspector usable", c -> {
                Workspace ui = workspace(c.screen(EditorScreen.class));
                if (ui.input.screen().width != 984 || ui.input.screen().height != 553)
                    throw new AssertionError("Waiting for compact layout");
            })
            .capture("scale-capped")
            .click(FormaUi.label("High contrast"))
            .click(FormaUi.label("Done"))
            .capture("shape-compact")
            .resizeWindow(1920, 1080)
            .client(
                "restore appearance",
                c -> workspace(c.screen(EditorScreen.class)).restoreInterface(ToolPreferences.Interface.DEFAULT))
            .awaitClient("restored default layout", c -> {
                if (workspace(c.screen(EditorScreen.class)).input.screen().width != 1920)
                    throw new AssertionError("Waiting for default layout");
            })
            .escape()
            .awaitClient(
                "viewport paused",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .doesGuiPauseGame()) throw new AssertionError("Expected pause");
                })
            .escape()
            .awaitClient(
                "editor resumed",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .doesGuiPauseGame()) throw new AssertionError("Still paused");
                })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void leftToolAndMaterialPanel(GameTestHelper helper) {
        ClientTarget search = FormaUi.widget(
            "embedded block search",
            w -> w instanceof TextField field && field.help.startsWith("Search name, mod or exact ID"));
        int[] history = new int[1];
        ClientScenario scenario = ClientTest.scenario(helper)
            .client("open the workspace", c -> FormaUi.pressWorkspaceKey())
            .awaitScreen(EditorScreen.class)
            .resizeWindow(1920, 1080)
            .client("start without a selection or mixed output", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                Tool previous = state.tool;
                Material material = state.material;
                boolean mixed = state.weightedFill;
                c.afterTest(() -> {
                    state.tool(previous);
                    state.material = material;
                    state.weightedFill = mixed;
                });
                workspace(screen).restoreInterface(ToolPreferences.Interface.DEFAULT);
                state.clearSelection();
                workspace(screen).selectTool(Tool.BOX);
                state.weightedFill = false;
                if (material != null && "minecraft:obsidian".equals(material.registry)) state.material = STONE;
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Reset workspace layout"))
            .click(
                FormaUi.button(
                    "Paint name and icon",
                    b -> b.tool && b.icon != null && Tool.PAINT.title.equals(b.label.get())))
            .awaitClient("Paint selected from the labeled list", c -> assertTool(c.screen(), Tool.PAINT))
            .client("move off the list", c -> LwjglInput.move(c.screen(), 1, 1))
            .capture("default-tool-list")
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Tool sidebar · Grid"))
            .escape();
        for (int width : new int[] { 1920, 1280, 960 }) {
            int height = width * 9 / 16;
            if (width != 1920) scenario.resizeWindow(width, height);
            scenario.click(search)
                .client("the unfiltered search is embedded on the left", c -> {
                    Workspace ui = workspace(c.screen(EditorScreen.class));
                    if (ui.input.popupOpen() || !(ui.input.focusedWidget() instanceof TextField field)
                        || field.bounds.right() > ui.viewport().x
                        || !field.value()
                            .isEmpty())
                        throw new AssertionError("Expected an empty search in the left panel");
                })
                .click(FormaUi.catalogRow(Tool.PAINT))
                .client("move off the tool tiles", c -> LwjglInput.move(c.screen(), 1, 1))
                .awaitClient("Paint and materials share the left column", WorkspaceTests::assertLeftPanel)
                .capture("left-panel-" + width + "x" + height);
        }
        scenario.client(
            "remember edit history",
            c -> {
                history[0] = c.screen(EditorScreen.class)
                    .builds()
                    .timeline().position;
            })
            .click(search);
        type(scenario, "obsidian").key(Keyboard.KEY_RETURN, '\r')
            .client("choosing obsidian changes only Paint output", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertLeftPanel(c);
                Material output = state(screen).material;
                if (output == null || !"minecraft:obsidian".equals(output.registry) || output.metadata != 0)
                    throw new AssertionError("Expected obsidian as Paint output");
                var builds = screen.builds();
                if (builds.busy() || builds.timeline().position != history[0])
                    throw new AssertionError("Changing Paint output triggered an edit");
            })
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Reset workspace layout"))
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> assertClosed(c.screen()))
            .succeed();
    }

    private static void assertLeftPanel(ClientTest c) {
        EditorScreen screen = c.screen(EditorScreen.class);
        Workspace ui = workspace(screen);
        assertTool(screen, Tool.PAINT);
        assertCount(screen, 0);
        if (ui.input.popupOpen()) throw new AssertionError("Unexpected modal over the workspace");
        Rectangle view = FormaUi.toScreen(screen, ui, ui.viewport());
        Point output = FormaUi.centerOfHelp("Choose a block from the palette")
            .apply(c.mainWindow());
        if (view == null || output == null || output.x >= view.x)
            throw new AssertionError("Expected the current block control left of the viewport");
        int count = 0, firstX = -1;
        boolean multipleColumns = false;
        for (Tool tool : Tool.values()) {
            if (tool == Tool.NONE) continue;
            Point tile = FormaUi.centerOfHelp(tool.title + "\t")
                .apply(c.mainWindow());
            if (tile == null || tile.x >= view.x || tile.y >= output.y)
                throw new AssertionError("Expected " + tool.title + " above materials on the left");
            if (firstX < 0) firstX = tile.x;
            multipleColumns |= tile.x != firstX;
            count++;
        }
        if (!multipleColumns) throw new AssertionError("Expected a compact grid of tools");
        if (count != 23) throw new AssertionError("Expected 23 tool tiles, found " + count);
        for (String panel : List.of("Materials", "History", "Clipboard", "Mask")) {
            if (FormaUi.centerOfHelp("Hide " + panel + " · Restore from View")
                .apply(c.mainWindow()) != null) throw new AssertionError("Unexpected extra dock for " + panel);
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void pinnedWorkspacePanels(GameTestHelper helper) {
        Rect[] original = new Rect[1];
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Reset workspace layout"))
            .click(FormaUi.catalogRow(Tool.FLOOD))
            .client("remember the unobstructed viewport and previous output", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertTool(screen, Tool.FLOOD);
                original[0] = workspace(screen).viewport();
                EditorState state = state(screen);
                Material previous = state.material;
                c.afterTest(() -> state.material = previous);
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Pin Materials"))
            .click(FormaUi.label("Pin History"))
            .click(FormaUi.label("Pin Clipboard"))
            .escape()
            .awaitClient("both docks leave room for Flood Fill", c -> assertPinnedPanels(c, original[0]))
            .click(
                FormaUi.widget(
                    "shelf search",
                    w -> w instanceof TextField field && field.help.startsWith("Search name, mod or exact ID")));
        type(scenario, "obsidian").key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("shelf changes Flood Fill output", WorkspaceTests::assertShelfOutput)
            .escape()
            .capture("panels-shelf")
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("close to save the current layout", c -> assertClosed(c.screen()))
            .client("reopen the workspace", c -> FormaUi.pressWorkspaceKey())
            .awaitScreen(EditorScreen.class)
            .awaitClient("docks and output survive reopening", c -> {
                assertPinnedPanels(c, original[0]);
                assertShelfOutput(c);
            })
            .capture("panels-restored")
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Reset workspace layout"))
            .awaitClient("reset returns both columns to the viewport", c -> {
                assertShelfOutput(c);
                Rect view = workspace(c.screen(EditorScreen.class)).viewport();
                if (view.x != original[0].x || view.right() != original[0].right())
                    throw new AssertionError("Viewport still narrowed after reset");
            })
            .click(FormaUi.catalogRow(Tool.BOX))
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> assertClosed(c.screen()))
            .succeed();
    }

    private static void assertPinnedPanels(ClientTest c, Rect original) {
        EditorScreen screen = c.screen(EditorScreen.class);
        assertTool(screen, Tool.FLOOD);
        Rect view = workspace(screen).viewport();
        if (view.x <= original.x || view.right() >= original.right() || view.width <= 0 || view.height <= 0)
            throw new AssertionError("Expected a usable viewport between two docks");
        for (String panel : List.of("Materials", "History", "Clipboard")) {
            if (FormaUi.centerOfHelp("Hide " + panel)
                .apply(c.mainWindow()) == null) throw new AssertionError("Missing dock for " + panel);
        }
    }

    private static void assertShelfOutput(ClientTest c) {
        EditorScreen screen = c.screen(EditorScreen.class);
        assertTool(screen, Tool.FLOOD);
        Material output = state(screen).material;
        if (!"minecraft:obsidian".equals(output.registry) || output.metadata != 0)
            throw new AssertionError("Expected obsidian, got " + output.identity());
    }

    @GameTest(timeoutTicks = 600)
    public static void filterToolsByTyping(GameTestHelper helper) {
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(FormaUi.member("rail.search", Workspace::toolFilter));
        type(scenario, "flood").awaitClient("filter reads flood", c -> assertFilter(c.screen(), "flood"))
            .capture("filtered")
            .click(FormaUi.catalogRow(Tool.FLOOD))
            .awaitClient("Flood Fill active", c -> assertTool(c.screen(), Tool.FLOOD))
            .key(Keyboard.KEY_RSHIFT, '\0')
            .awaitClient("workspace closed", c -> assertClosed(c.screen()))
            .succeed();
    }

    @GameTest(timeoutTicks = 4000)
    public static void everyCatalogToolIsSelectable(GameTestHelper helper) {
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper));
        for (Tool tool : Tool.values()) {
            if (tool == Tool.NONE) continue;
            String term = tool.title.split("\\W")[0].toLowerCase();
            scenario.click(FormaUi.member("rail.search", Workspace::toolFilter));
            type(scenario, term).click(FormaUi.catalogRow(tool))
                .awaitClient(tool.title + " active", c -> assertTool(c.screen(), tool))
                .click(FormaUi.member("rail.search", Workspace::toolFilter))
                .key(Keyboard.KEY_END, '\0');
            for (int i = 0; i < term.length(); i++) scenario.key(Keyboard.KEY_BACK, '\b');
            scenario.awaitClient("filter cleared", c -> assertFilter(c.screen(), ""));
        }
        scenario.succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void firstUseHintDismissAndReset(GameTestHelper helper) {
        ClientTarget dismiss = FormaUi.help("hint.dismiss", "Dismiss hint");
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("every tool has a hint built from its shortcuts", c -> {
                for (Tool tool : Tool.values()) {
                    if (tool.available && EditorShortcut.toolHint(tool, Keyboard.KEY_RSHIFT)
                        .isEmpty()) throw new AssertionError("No hint for " + tool);
                }
            })
            .click(FormaUi.help("interface", "Workspace settings"))
            .click(FormaUi.label("Interface"))
            .click(FormaUi.label("Restore hints"))
            .client("select Fill", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.FILL))
            .awaitClient("Fill hint names the apply key", c -> {
                String hint = workspace((EditorScreen) c.screen()).activeHint();
                if (!hint.contains("Enter")) throw new AssertionError("Hint is '" + hint + "'");
            })
            .click(dismiss)
            .awaitClient("hint gone", c -> assertHint(c.screen(), ""))
            .client("reselect Fill", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.FILL))
            .client("dismissed hint stays gone", c -> assertHint(c.screen(), ""))
            .click(FormaUi.help("interface", "Workspace settings"))
            .click(FormaUi.label("Interface"))
            .click(FormaUi.label("Restore hints"))
            .client("reselect Fill again", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.FILL))
            .awaitClient(
                "hint returns after reset",
                c -> {
                    if (workspace((EditorScreen) c.screen()).activeHint()
                        .isEmpty()) throw new AssertionError("No hint");
                })
            .succeed();
    }

    private static void assertHint(Object screen, String expected) {
        String hint = workspace((EditorScreen) screen).activeHint();
        if (!expected.equals(hint)) throw new AssertionError("Hint is '" + hint + "'");
    }

    @GameTest(timeoutTicks = 600)
    public static void jumpFromNavigateMenu(GameTestHelper helper) {
        BlockPos target = platform(helper, Blocks.stone).center;
        lookingDownAtPlatform(helper).click(FormaUi.label("Navigate"))
            .capture("navigate-menu")
            .click(FormaUi.label("Jump to block…"))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client(
                "escape cancels the jump",
                c -> {
                    if (workspace((EditorScreen) c.screen()).pickingJump()) throw new AssertionError("Still picking");
                })
            .click(FormaUi.label("Navigate"))
            .click(FormaUi.label("Jump to block…"))
            .capture("jump-prompt")
            .click(FormaUi.block("destination", target))
            .awaitClient("camera lands above clicked block", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (workspace(screen).pickingJump() || !camera(screen).block()
                    .equals(target.add(new BlockPos(0, 2, 0))))
                    throw new AssertionError("Camera at " + camera(screen).block());
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void flightSpeedSliderDrag(GameTestHelper helper) {
        int[] before = new int[1];
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("start from a slow flight speed", c -> {
                EditorState state = state((EditorScreen) c.screen());
                before[0] = state.cameraSpeedSteps;
                c.afterTest(() -> state.cameraSpeedSteps = before[0]);
                state.cameraSpeedSteps = 4;
            })
            .drag(FormaUi.member("footer.speed", Workspace::flightSpeed))
            .to(window -> {
                EditorScreen screen = editor(window);
                Workspace workspace = workspace(screen);
                Rectangle area = FormaUi.toScreen(screen, workspace, workspace.flightSpeed().bounds);
                return new Point(area.x + area.width - 1, area.y + area.height / 2);
            })
            .overFrames(6)
            .awaitClient("flight speed at maximum", c -> {
                int steps = state((EditorScreen) c.screen()).cameraSpeedSteps;
                if (steps != MAX_FLIGHT_SPEED_STEPS) {
                    throw new AssertionError("Flight speed steps " + steps + ", expected " + MAX_FLIGHT_SPEED_STEPS);
                }
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 800)
    public static void cameraViewsSaveReorderAndDelete(GameTestHelper helper) {
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client(
                "start without views",
                c -> state((EditorScreen) c.screen()).cameraViews.bind(new String[0], lines -> {}))
            .click(FormaUi.label("Navigate"))
            .click(FormaUi.label("Camera views…"))
            .click(FormaUi.label("Save camera"))
            .click(FormaUi.label("Save camera"))
            .click(FormaUi.label("Up"))
            .awaitClient("views saved in order", c -> {
                List<CameraViews.Named> views = state((EditorScreen) c.screen()).cameraViews.list();
                if (views.size() != 2 || !views.get(0)
                    .name()
                    .equals("View 2")
                    || !views.get(1)
                        .name()
                        .equals("View 1")) {
                    throw new AssertionError("Views " + views);
                }
            })
            .click(FormaUi.label("Delete"))
            .click(FormaUi.label("Confirm delete"))
            .awaitClient("one view left", c -> {
                List<CameraViews.Named> views = state((EditorScreen) c.screen()).cameraViews.list();
                if (views.size() != 1 || !views.get(0)
                    .name()
                    .equals("View 1")) throw new AssertionError("Views " + views);
            })
            .click(FormaUi.label("Go"))
            .awaitClient(
                "recall closed the menu",
                c -> { if (!(c.screen() instanceof EditorScreen)) throw new AssertionError("Workspace closed"); })
            .succeed();
    }

    @GameTest(timeoutTicks = 600)
    public static void wheelZoomsTowardBlock(GameTestHelper helper) {
        BlockPos center = platform(helper, Blocks.stone).center;
        double[] before = new double[1];
        lookingDownAtPlatform(helper).client("note camera distance", c -> before[0] = distance(c.screen(), center))
            .scroll(FormaUi.block("platform center", center), 120)
            .awaitClient("camera moved closer", c -> {
                double after = distance(c.screen(), center);
                if (after >= before[0] - 0.5) {
                    throw new AssertionError("Camera distance " + after + ", was " + before[0]);
                }
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void pickerKeyboard(GameTestHelper helper) {
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("set output to stone bricks", WorkspaceTests::armChips)
            .click(FILL_OUTPUT)
            .capture("picker-initial")
            .click(FormaUi.label("Color"));
        type(scenario, "7a7a7a").capture("picker-color")
            .click(FormaUi.label("Blocks"));
        type(scenario, "stonebrick").key(Keyboard.KEY_TAB, '\0')
            .key(Keyboard.KEY_HOME, '\0')
            .capture("picker-focus")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("confirm the highlighted block", c -> {
                Material material = state((EditorScreen) c.screen()).material;
                if (!material.registry.equals("minecraft:stonebrick") || material.metadata == 0)
                    throw new AssertionError(material.identity());
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void browseReplaceDifferences(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.cobblestone);
        BlockPos pos = platform.center;
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("prepare replacement", c -> {
                armChips(c);
                EditorState state = state(c.screen(EditorScreen.class));
                int opacity = state.previewOpacity;
                c.afterTest(LwjglInput::release);
                c.afterTest(() -> {
                    state.fillDifferences = false;
                    state.previewOpacity = opacity;
                });
            })
            .awaitClient("replacement ready", WorkspaceTests::assertComparableFill)
            .resizeWindow(680, 410)
            .click(FormaUi.label("Swap"))
            .awaitClient("swapped pair has no matches", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.material != COBBLESTONE || state.replaceSources.get(0).material != STONE_BRICKS
                    || screen.builds()
                        .impact() == null
                    || screen.builds()
                        .impact()
                        .matched() != 0
                    || screen.builds()
                        .canFill())
                    throw new AssertionError("Stale Replace preview");
            })
            .capture("swap-compact")
            .click(FormaUi.label("Swap"))
            .awaitClient("swap restores the preview", WorkspaceTests::assertComparableFill)
            .click(FormaUi.label("View"))
            .capture("difference-menu")
            .click(FormaUi.label("Preview differences"))
            .resizeWindow(1920, 1080)
            .client("adjust difference opacity", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', true))
            .scroll(FormaUi.label("Show original"), -120)
            .client("hold over differences", c -> {
                LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', false);
                holdOriginal(c, true);
            })
            .click(FILL_OUTPUT)
            .awaitClient(
                "picker releases the hold",
                c -> {
                    if (state(c.screen(EditorScreen.class)).original)
                        throw new AssertionError("Still showing original");
                })
            .client("release while editing the search", c -> holdOriginal(c, false))
            .resizeWindow(680, 410);
        type(scenario, "bookshelf").key(Keyboard.KEY_DOWN, '\0')
            .key(Keyboard.KEY_O, 'o')
            .awaitClient("show the candidate texture over differences", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Waiting for the textured candidate");
                if (state(screen).original || state(screen).material != STONE_BRICKS || !state(screen).fillDifferences)
                    throw new AssertionError("Picker changed the chosen material or view");
            })
            .capture("compact-browse-over-differences")
            .client("leave the tile", c -> LwjglInput.move(c.screen(), 1, 1))
            .awaitClient("leaving restores differences", c -> {
                if (MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Candidate survived pointer exit");
            })
            .client("hover the first result", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Workspace ui = workspace(screen);
                Rect grid = ui.input.focusedWidget().bounds;
                Rectangle tile = FormaUi.toScreen(screen, ui, new Rect(grid.x, grid.y, 40, 40));
                LwjglInput.move(screen, (int) tile.getCenterX(), (int) tile.getCenterY());
            })
            .awaitClient("hover restores the texture", c -> {
                if (!MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("No hover preview");
            })
            .resizeWindow(1920, 1080)
            .escape()
            .awaitClient("cancel restores the chosen edit", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.original || !state.fillDifferences
                    || state.material != STONE_BRICKS
                    || state.previewOpacity != 70
                    || state.selection.count() != 25
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Wrong result after cancel");
                assertComparableFill(c);
            })
            .capture("restored-differences")
            .awaitServer("no writes while browsing", () -> platform.assertAll(Blocks.cobblestone))
            .click(FormaUi.label("Replace 25"))
            .awaitServer("apply uses the chosen output", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient(
                "undo available",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .canRecoverResult()) throw new AssertionError("No undo");
                })
            .click(FormaUi.button("Undo toast", b -> b.primary && "Undo".equals(b.label.get())))
            .awaitServer("undo restores the platform", () -> platform.assertAll(Blocks.cobblestone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void browseReplaceOutput(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.cobblestone);
        BlockPos pos = platform.center;
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("start with a no-op Replace", c -> {
                armChips(c);
                state(c.screen(EditorScreen.class)).material = COBBLESTONE;
            })
            .awaitClient("no blocks would change", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .impact() == null || screen.builds()
                        .canFill())
                    throw new AssertionError("Waiting for the committed preview");
            })
            .click(FILL_OUTPUT);
        type(scenario, "bookshelf").key(Keyboard.KEY_DOWN, '\0')
            .awaitClient("focused output replaces cobblestone only in the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Original block still visible");
                if (state(screen).material != COBBLESTONE || screen.builds()
                    .canFill()
                    || screen.builds()
                        .impact() == null
                    || screen.builds()
                        .impact()
                        .changes() != 0)
                    throw new AssertionError("Browsing changed the committed edit");
            })
            .capture("browse-replace")
            .escape()
            .awaitClient("cancel restores the platform", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.popupOpen() || state(screen).material != COBBLESTONE
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Candidate survived Escape");
            })
            .click(FILL_OUTPUT)
            .key(Keyboard.KEY_DOWN, '\0')
            .awaitClient("preview the same search again", c -> {
                if (!MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Waiting for the bookshelf preview");
            })
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("Enter chooses the displayed block without applying", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState.Impact impact = screen.builds()
                    .impact();
                if (workspace(screen).input.popupOpen()
                    || !"minecraft:bookshelf".equals(state(screen).material.registry)
                    || impact == null
                    || impact.changes() != 25
                    || !screen.builds()
                        .canFill())
                    throw new AssertionError("Chosen output has impact " + impact);
            })
            .awaitServer("no world writes", () -> platform.assertAll(Blocks.cobblestone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void workspaceActions(GameTestHelper helper) {
        ClientScenario scenario = FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .click(FormaUi.label("Shortcuts"))
            .awaitClient(
                "shortcut search has focus",
                c -> {
                    if (!workspace((EditorScreen) c.screen()).editingText())
                        throw new AssertionError("Search not focused");
                })
            .key(Keyboard.KEY_TAB, '\0')
            .key(Keyboard.KEY_RIGHT, '\0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient(
                "mouse chord is fixed",
                c -> {
                    if (workspace((EditorScreen) c.screen()).capturingKey())
                        throw new AssertionError("Fixed key captured");
                })
            .capture("shortcut-focus")
            .key(Keyboard.KEY_END, '\0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient(
                "keyboard chord can be edited",
                c -> {
                    if (!workspace((EditorScreen) c.screen()).capturingKey()) throw new AssertionError("No capture");
                })
            .escape()
            .escape()
            .click(FormaUi.member("rail.search", Workspace::toolFilter));
        type(scenario, "drain").capture("rail-drain")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("Drain from rail", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (state.tool != Tool.SURFACE || state.surfaceMode != EditorState.SurfaceMode.DRAIN)
                    throw new AssertionError("Drain");
                state.surfaceMode = EditorState.SurfaceMode.FILL;
            })
            .click(FormaUi.help("All Tools", "Open All Tools"));
        type(scenario, "drain").capture("catalog-drain")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("Drain from catalog", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (state.tool != Tool.SURFACE || state.surfaceMode != EditorState.SurfaceMode.DRAIN)
                    throw new AssertionError("Drain");
                state.surfaceMode = EditorState.SurfaceMode.FILL;
            })
            .click(FormaUi.label("File"))
            .click(FormaUi.label("Guide first edit"))
            .capture("guide")
            .click(
                FormaUi.button("Select menu", button -> "Select".equals(button.label.get()) && button.help.isEmpty()))
            .click(FormaUi.label("Named selections…"))
            .capture("named-selections")
            .escape()
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void guidedRoad(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Map<BlockPos, BlockVariant> preview = new HashMap<>();
        helper.afterTest(
            () -> {
                for (BlockPos pos : preview.keySet()) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        lookingDownAtPlatform(helper).client("choose a stone brick surface", c -> {
            EditorState state = state(c.screen(EditorScreen.class));
            Material original = state.material;
            boolean pathMode = state.pathMode;
            BlockPath path = state.path;
            var deck = state.deck;
            c.afterTest(() -> {
                state.clearShape();
                state.pathMode = pathMode;
                state.path = path;
                state.deck = deck;
                state.material = original;
            });
            state.material = STONE_BRICKS;
        })
            .click(FormaUi.label("File"))
            .click(FormaUi.label("Road guide"))
            .capture("road-start")
            .click(FormaUi.label("Change block"))
            .key(Keyboard.KEY_ESCAPE, (char) 0)
            .rightClick(FormaUi.block("entrance", platform.block(0, 2)))
            .rightClick(FormaUi.block("exit", platform.block(4, 2)))
            .awaitClient("road is ready to review", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                assertPins(screen, 2, 1);
                if (state.deck == null || !screen.builds()
                    .canPlaceShape()) throw new AssertionError("Waiting for road");
                preview.putAll(state.pathCells(256));
                if (!STONE_BRICKS.block()
                    .equals(preview.get(platform.at(2, 2)))) throw new AssertionError("Missing surface");
            })
            .awaitServer("preview has not placed any blocks", () -> assertDeck(helper, platform, Map.of()))
            .key(Keyboard.KEY_ESCAPE, (char) 0)
            .awaitClient("Escape removes the last road pin", c -> assertPins(c.screen(), 1, 0))
            .client("undo pin removal", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("both pins and focus return", c -> assertPins(c.screen(), 2, 1))
            .click(FormaUi.label("Clear pins"))
            .click(FormaUi.label("Restore 2 pins"))
            .awaitClient("restored draft keeps the same deck", c -> {
                assertPins(c.screen(), 2, 1);
                if (!preview.equals(state(c.screen(EditorScreen.class)).pathCells(256)))
                    throw new AssertionError("Restored road differs from the original");
            })
            .capture("road-review")
            .click(FormaUi.label("Place path"))
            .awaitServer("road matches preview", () -> assertDeck(helper, platform, preview))
            .awaitClient(
                "road can be undone",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .completedRoad()) throw new AssertionError("Waiting for placement");
                })
            .capture("road-done")
            .click(FormaUi.label("Undo road"))
            .awaitServer("undo restores the platform", () -> assertDeck(helper, platform, Map.of()))
            .succeed();
    }

    @GameTest(timeoutTicks = 800)
    public static void chooseNextActionAfterBox(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .awaitClient(
                "selection stays in Select",
                c -> {
                    if (state(c.screen(EditorScreen.class)).tool != Tool.BOX)
                        throw new AssertionError("Switched too early");
                })
            .resizeWindow(1024, 600)
            .capture("box-actions")
            .click(FormaUi.label("Fill…"))
            .awaitClient("Fill opens the output picker", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).tool != Tool.FILL || !workspace(screen).input.popupOpen())
                    throw new AssertionError("Expected output picker");
            })
            .key(Keyboard.KEY_ESCAPE, '\0')
            .awaitClient(
                "Escape returns to the box",
                c -> {
                    if (state(c.screen(EditorScreen.class)).tool != Tool.BOX) throw new AssertionError("Still filling");
                })
            .click(FormaUi.label("Replace…"))
            .click(FormaUi.help("dismiss source picker", "Close block picker"))
            .awaitClient(
                "closing Replace also keeps the box",
                c -> {
                    if (state(c.screen(EditorScreen.class)).tool != Tool.BOX)
                        throw new AssertionError("Still replacing");
                })
            .client("set up a repeat replacement", c -> {
                var state = state(c.screen(EditorScreen.class));
                var previous = state.material;
                boolean replacing = state.replacing;
                state.replaceSources.add(new EditorState.MatchEntry(COBBLESTONE));
                state.material = STONE_BRICKS;
                c.afterTest(() -> {
                    state.material = previous;
                    state.replacing = replacing;
                    state.replaceSources.clear();
                });
            })
            .capture("box-repeat-replace")
            .click(FormaUi.label("Replace…"))
            .capture("replace-output")
            .click(FILL_OUTPUT)
            .awaitClient(
                "the replacement block opens the output picker",
                c -> {
                    if (!workspace(c.screen(EditorScreen.class)).input.popupOpen())
                        throw new AssertionError("Missing output picker");
                })
            .key(Keyboard.KEY_ESCAPE, (char) 0)
            .click(FormaUi.help("back to selection", "Back to selection without applying"))
            .awaitServer("preview preserves all blocks", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void guidedFirstEdit(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        ClientScenario scenario = lookingDownAtPlatform(helper).client("remember the current output", c -> {
            EditorState state = state((EditorScreen) c.screen());
            Material original = state.material;
            boolean weighted = state.weightedFill;
            boolean replacing = state.replacing;
            Fill.Mode mode = state.fillMode;
            c.afterTest(() -> {
                state.material = original;
                state.weightedFill = weighted;
                state.replacing = replacing;
                state.fillMode = mode;
            });
        })
            .click(FormaUi.help("interface", "Workspace settings"))
            .click(FormaUi.label("Interface"))
            .click(FormaUi.label("Restore hints"))
            .capture("guide-entry")
            .click(FormaUi.help("start first edit", "Select, fill and undo a region"))
            .capture("guide-select");
        Point[] choose = new Point[1];
        selectPlatform(scenario, platform).capture("guide-material")
            .client(
                "remember the center of the picker button",
                c -> choose[0] = FormaUi.centerOfHelp("Continue the first edit")
                    .apply(c.mainWindow()))
            .click(FormaUi.label("Choose fill block"))
            .key(Keyboard.KEY_ESCAPE, (char) 0)
            .awaitClient("cancellation returns to the same selection", c -> {
                EditorState s = state(c.screen(EditorScreen.class));
                if (s.tool != Tool.BOX || s.selection.count() != 25) throw new AssertionError("Lost selection");
            })
            .capture("guide-cancel")
            .client("click the same point again", c -> {
                Point p = choose[0];
                LwjglInput.mouse(c.screen(), p.x, p.y, 0, true);
                LwjglInput.mouse(c.screen(), p.x, p.y, 0, false);
            })
            .awaitClient(
                "retry opens the picker",
                c -> {
                    if (!workspace(c.screen(EditorScreen.class)).input.popupOpen())
                        throw new AssertionError("No picker");
                })
            .awaitServer("retry did not apply the default", () -> platform.assertAll(Blocks.stone));
        type(scenario, "cobblestone").key(Keyboard.KEY_DOWN, '\0')
            .key(Keyboard.KEY_HOME, '\0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("guided preview", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || impact.changes() != 25) throw new AssertionError("Preview " + impact);
            })
            .capture("guide-review")
            .click(FormaUi.help("interface", "Workspace settings"))
            .click(FormaUi.label("150%"))
            .click(FormaUi.label("Done"))
            .resizeWindow(1440, 810)
            .awaitClient("150% fits at the minimum workspace size", c -> {
                Workspace ui = workspace(c.screen(EditorScreen.class));
                Minecraft mc = Minecraft.getMinecraft();
                if (ui.scale(mc.displayWidth, mc.displayHeight) != 1.5 || ui.input.screen().width != 960
                    || ui.input.screen().height != 540) throw new AssertionError("Waiting for scaled layout");
            })
            .client(
                "exclude stone from the fill",
                c -> state(c.screen(EditorScreen.class)).globalMask.blocks.add(new EditorState.MatchEntry(COBBLESTONE)))
            .awaitClient("guide reports a blocked fill", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || impact.masked() != 25) throw new AssertionError("Waiting for mask");
            })
            .click(FormaUi.label("Edit mask"))
            .capture("guide-mask-150")
            .click(FormaUi.label("Use mask for Fill / Replace"))
            .awaitClient("compact mask controls restore the preview", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || impact.changes() != 25) throw new AssertionError("Waiting for preview");
            })
            .client("clear test mask", c -> state(c.screen(EditorScreen.class)).globalMask.clear())
            .click(FormaUi.label("Use mask for Fill / Replace"))
            .capture("guide-review-150")
            .click(FormaUi.label("Fill 25"))
            .awaitServer("first fill", () -> platform.assertAll(Blocks.cobblestone))
            .awaitClient("client received the edit and updated the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState.Impact impact = screen.builds()
                    .impact();
                if (!screen.builds()
                    .completedFill() || impact == null || impact.changes() != 0)
                    throw new AssertionError("Waiting for completed fill");
            })
            .capture("guide-complete-150")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("Enter keeps the completed edit", () -> platform.assertAll(Blocks.cobblestone))
            .resizeWindow(1920, 1080)
            .client(
                "restore default scale",
                c -> workspace(c.screen(EditorScreen.class)).restoreInterface(ToolPreferences.Interface.DEFAULT))
            .awaitClient("default layout restored", c -> {
                if (workspace(c.screen(EditorScreen.class)).input.screen().width != 1920)
                    throw new AssertionError("Waiting for default layout");
            })
            .capture("guide-complete")
            .click(FormaUi.label("Undo first edit"))
            .awaitServer("guided undo restored the platform", () -> platform.assertAll(Blocks.stone))
            .awaitClient("undo reveals the restored world, with the original box selected", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState s = state(screen);
                if (screen.builds()
                    .completedFill() || s.tool != Tool.BOX
                    || s.selection.count() != 25) throw new AssertionError("Waiting for undo");
            })
            .capture("guide-undone")
            .click(FormaUi.label("Try another block"));
        chooseSecondFill(scenario, platform);
    }

    private static void chooseSecondFill(ClientScenario scenario, Platform platform) {
        type(scenario, "cobblestone").key(Keyboard.KEY_DOWN, (char) 0)
            .key(Keyboard.KEY_HOME, (char) 0)
            .key(Keyboard.KEY_RETURN, (char) 13)
            .awaitClient("second preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.popupOpen() || !screen.builds()
                    .canCompareFill()) throw new AssertionError("Waiting for a chosen block");
            })
            .capture("ordinary-preview")
            .click(FormaUi.help("back to box", "Back to selection without applying"))
            .awaitServer("Back preserves the restored blocks", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void fillDifferenceView(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(1, 0, z, Blocks.air);
        helper.setBlock(0, 0, 2, Blocks.stonebrick);
        helper.setBlock(2, 0, 2, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("mix brick and air across the platform", c -> {
            armChips(c);
            EditorState state = state(c.screen(EditorScreen.class));
            if (state.fillDifferences) throw new AssertionError("Differences must be opt-in");
            EditorState.PatternMode mode = state.patternMode;
            BlockPos from = state.gradientFrom, to = state.gradientTo;
            boolean weighted = state.weightedFill, started = state.fillMixStarted;
            List<EditorState.MixEntry> mix = List.copyOf(state.fillMix);
            c.afterTest(() -> {
                state.fillDifferences = state.original = false;
                state.patternMode = mode;
                state.gradientFrom = from;
                state.gradientTo = to;
                state.weightedFill = weighted;
                state.fillMixStarted = started;
                state.fillMix.clear();
                state.fillMix.addAll(mix);
            });
            state.replacing = false;
            state.fillMix.clear();
            state.fillMix.add(mix("minecraft:stonebrick", 2));
            state.fillMix.add(mix("minecraft:air", 1));
            state.weightedFill = state.fillMixStarted = true;
            state.patternMode = EditorState.PatternMode.GRADIENT;
            state.gradientFrom = platform.first;
            state.gradientTo = platform.block(4, 0);
            state.globalMask.blocks.add(new EditorState.MatchEntry(COBBLESTONE));
            state.globalMask.except = true;
        })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Preview differences"))
            .awaitClient("five additions, eight replacements and ten removals", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState.Impact impact = screen.builds()
                    .impact();
                if (!state(screen).fillDifferences || impact == null
                    || !impact.complete()
                    || impact.changes() != 23
                    || impact.masked() != 1) throw new AssertionError("Mixed changes " + impact);
            })
            .capture("fill-differences")
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .click(FormaUi.help("split", "Split side by side"))
            .capture("difference-split")
            .client("compare with original", c -> state(c.screen(EditorScreen.class)).original = true)
            .capture("difference-original")
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .client("include an unloaded part", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.original = state.weightedFill = false;
                BlockPos distant = platform.first.add(new BlockPos(10000, 0, 0));
                state.selection.commit(new Cuboid(distant, distant), true);
            })
            .awaitClient("no stale local differences", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || !impact.unloaded() || impact.changes() != 0)
                    throw new AssertionError("Incomplete difference " + impact);
            })
            .capture("difference-unloaded")
            .client("fill the entire model budget in air", c -> {
                BlockPos start = platform.first.add(new BlockPos(-32, 16, -32));
                state(c.screen(EditorScreen.class)).selection
                    .commit(new Cuboid(start, start.add(new BlockPos(63, 63, 63))), false);
            })
            .awaitClient("complete shell at the model limit", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || !impact.complete() || impact.changes() != 262144)
                    throw new AssertionError("Large difference " + impact);
            })
            .client("replace only stone", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.selection.commit(new Cuboid(platform.first, platform.last), false);
                state.replacing = true;
                state.replaceSources.clear();
                state.replaceSources.add(new EditorState.MatchEntry(STONE));
            })
            .awaitClient("only matching blocks change", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || impact.changes() != 18) throw new AssertionError("Replace " + impact);
            })
            .capture("replace-differences")
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Preview differences"))
            .awaitClient("textured ghosts hide replaced stone again", c -> {
                BlockPos p = platform.first;
                if (state(c.screen(EditorScreen.class)).fillDifferences
                    || !MoveHiding.hides(Minecraft.getMinecraft().theWorld, p.x, p.y, p.z))
                    throw new AssertionError("Waiting for textured preview");
            })
            .capture("difference-textured")
            .server("preview left the platform alone", () -> {
                helper.assertBlockPresent(Blocks.stone, 0, 0, 0);
                helper.assertBlockPresent(Blocks.air, 1, 0, 0);
                helper.assertBlockPresent(Blocks.stone, 4, 0, 0);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void fillPreviewLimits(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Cuboid local = new Cuboid(platform.first, platform.last);
        BlockPos distant = platform.first.add(new BlockPos(10000, 0, 0));
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("spread the floor up through 4,150 air cells", c -> {
                armChips(c);
                EditorState state = state((EditorScreen) c.screen());
                state.replacing = false;
                state.fillMode = Fill.Mode.NEAREST;
                state.selection
                    .commit(new Cuboid(platform.at(0, 0), platform.last.add(new BlockPos(0, 166, 0))), false);
            })
            .awaitClient("the multi-frame nearest fill reaches the last layer", c -> {
                var impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || !impact.complete() || impact.changes() != 4150)
                    throw new AssertionError("Nearest preview " + impact);
            })
            .client("include an unloaded chunk", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.fillMode = Fill.Mode.VOLUME;
                state.selection.commit(local, false);
                state.selection.commit(new Cuboid(distant, distant), true);
            })
            .awaitClient("no partial result for unloaded chunks", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || !impact.unloaded() || impact.changes() != 0)
                    throw new AssertionError("Unloaded preview " + impact);
            })
            .client("unloaded fill cannot open review", c -> {
                var screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .canFill() || workspace(screen).applyRegionTool()
                    || workspace(screen).input.popupOpen())
                    throw new AssertionError("Unloaded fill offered confirmation");
            })
            .capture("unloaded-fill")
            .client(
                "expand the loaded part past the model budget",
                c -> state(c.screen(EditorScreen.class)).selection
                    .commit(new Cuboid(platform.first, platform.first.add(new BlockPos(80, 60, 80))), true))
            .awaitClient("unloaded still blocks an oversized fill", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                var impact = builds.impact();
                if (impact == null || !impact.limited() || !impact.unloaded() || builds.canFill())
                    throw new AssertionError("Missing chunk lost behind size limit");
            })
            .client(
                "exceed the model budget",
                c -> state((EditorScreen) c.screen()).selection
                    .commit(new Cuboid(platform.first, platform.first.add(new BlockPos(159, 79, 159))), false))
            .awaitClient("bounds only", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || !impact.limited() || impact.changes() != 0)
                    throw new AssertionError("Oversized preview " + impact);
            })
            .capture("large-fill")
            .click(FormaUi.label("Review fill…"))
            .capture("review-large-fill")
            .click(FormaUi.label("Cancel"))
            .client("restore local selection", c -> state((EditorScreen) c.screen()).selection.commit(local, false))
            .awaitClient("exact preview restored", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || !impact.complete() || impact.changes() != 25)
                    throw new AssertionError("Local preview " + impact);
            })
            .capture("local-fill")
            .click(FormaUi.label("Fill 25"))
            .awaitServer("server agrees with restored preview", () -> platform.assertAll(Blocks.stonebrick))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void regionErasePreviewLimits(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Cuboid local = new Cuboid(platform.first, platform.last);
        // Other scenarios can leave platforms at the same elevation within the wide scan.
        // Select the full volume below them and only our own fixture at the surface.
        Cuboid large = new Cuboid(
            platform.first.add(new BlockPos(-58, -48, -76)),
            platform.first.add(new BlockPos(57, -1, 75)));
        int expected = 25 + 5 * 7 * 4096;
        selectPlatform(lookingDownAtPlatform(helper), platform).client("preview the entire erase region", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.ERASE);
            EditorState state = state(screen);
            state.eraseMode = Erase.Mode.REGION;
            state.eraseMatch = false;
            state.selection.commit(List.of(large, local), false);
            // The test world is void. Supply a dense layer below the platform only on this client.
            int layer = (platform.first.y >> 4) - 1;
            for (int sx = 0; sx < 5; sx++) for (int sz = 0; sz < 7; sz++) {
                int x = ((large.min.x + 15) & ~15) + 16 * sx;
                int z = ((large.min.z + 15) & ~15) + 16 * sz;
                ExtendedBlockStorage[] storage = Minecraft.getMinecraft().theWorld.getChunkFromBlockCoords(x, z)
                    .getBlockStorageArray();
                ExtendedBlockStorage old = storage[layer];
                ExtendedBlockStorage stone = new ExtendedBlockStorage(layer * 16, true);
                for (int i = 0; i < 4096; i++) stone.func_150818_a(i & 15, i >> 8, i >> 4 & 15, Blocks.stone);
                storage[layer] = stone;
                c.afterTest(() -> storage[layer] = old);
            }
        })
            .awaitClient("complete highlight beyond the model limit", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals(expected + " blocks in preview"))
                    throw new AssertionError(expected + " vs " + status);
            })
            .capture("large-erase")
            .client("filter by variant and height", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.material = STONE;
                state.eraseMatch = true;
                state.globalMask.minY = platform.first.y;
            })
            .awaitClient("only the top platform matches", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
            })
            .capture("filtered-erase")
            .server("change one matching block", () -> helper.setBlock(2, 0, 2, Blocks.gold_block))
            .awaitClient("world change refreshes the shell", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("24 blocks in preview")) throw new AssertionError(status);
            })
            .client("protect a two-block buffer around gold", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.selection.commit(local, false);
                state.globalMask.nearby
                    .add(new EditorState.MatchEntry(new Material("Gold", "minecraft:gold_block", 0, null)));
                state.globalMask.radius = 2;
                state.globalMask.avoid = true;
            })
            .awaitClient("erase leaves the protected circle intact", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("12 blocks in preview")) throw new AssertionError(status);
            })
            .capture("erase-buffer")
            .server("remove the buffer marker", () -> helper.setBlock(2, 0, 2, Blocks.stone))
            .awaitClient("buffer updates after the marker is removed", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
            })
            .client("include an unloaded chunk", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.eraseMatch = false;
                state.globalMask.clear();
                state.selection.commit(local, false);
                BlockPos distant = platform.first.add(new BlockPos(10000, 0, 0));
                state.selection.commit(new Cuboid(distant, distant), true);
            })
            .awaitClient("unloaded chunks suppress the local fragment", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("Unloaded chunks · Erase whole selection")) throw new AssertionError(status);
            })
            .capture("unloaded-erase")
            .client("restore local selection", c -> state(c.screen(EditorScreen.class)).selection.commit(local, false))
            .awaitClient("exact preview returns", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("25 blocks in preview")) throw new AssertionError(status);
            })
            .capture("local-erase")
            .click(FormaUi.label("Erase selection"))
            .awaitServer("the whole platform was erased", () -> platform.assertAll(Blocks.air))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void partialImpact(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(2, 0, 2, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("mask one source variant", c -> {
            armChips(c);
            EditorState state = state((EditorScreen) c.screen());
            state.replaceSources.add(new EditorState.MatchEntry(STONE));
            state.globalMask.blocks.add(new EditorState.MatchEntry(STONE));
        })
            .awaitClient("one masked and 24 editable", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || impact.matched() != 25 || impact.masked() != 1 || impact.changes() != 24)
                    throw new AssertionError("Partial mask " + impact);
            })
            .capture("partial-mask")
            .click(FormaUi.label("Replace 24"))
            .awaitServer("24 changes and center protected", () -> {
                for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                    TestPos pos = helper.absolute(x, 0, z);
                    if (helper.getWorld()
                        .getBlock(pos.x(), pos.y(), pos.z())
                        != (x == 2 && z == 2 ? Blocks.cobblestone : Blocks.stonebrick))
                        throw new AssertionError("Unexpected result at " + pos);
                }
            })
            .client("select a distant unloaded chunk", c -> {
                BlockPos pos = new BlockPos(900000, 64, 900000);
                state((EditorScreen) c.screen()).selection.commit(new Cuboid(pos, pos), false);
            })
            .awaitClient("unloaded is not a known zero", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || !impact.unloaded() || impact.complete())
                    throw new AssertionError("Unloaded preview " + impact);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void targetPreviewControls(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos pin = platform.center;
        ClientScenario scenario = lookingDownAtPlatform(helper).client("pin a matching flood over stone", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> {
                state.fillDifferences = false;
                state.globalMask.clear();
                state.floodMode = Flood.Mode.RECURSIVE;
                state.floodRadius = 8;
                state.floodDepth = 5;
            });
            workspace(screen).selectTool(Tool.FLOOD);
            state.floodMode = Flood.Mode.MATCHING;
            state.floodRadius = state.floodDepth = 1;
            state.material = STONE_BRICKS;
            state.globalMask.solid = true;
            state.editPin = pin;
        })
            .awaitClient("five modeled replacements", c -> {
                assertFiveBlockPreview(c.screen());
                assertHidden(pin, true);
            })
            .client("hold differences", c -> LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', true))
            .awaitClient("markers on original terrain", c -> {
                if (!state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Missing markers");
                assertHidden(pin, false);
            })
            .capture("flood-differences")
            .client("compare without dropping the pin", c -> holdOriginal(c, true))
            .capture("flood-original")
            .escape()
            .client("Escape cancels only the holds", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.original || state.fillDifferences || !pin.equals(state.editPin) || !state.globalMask.solid)
                    throw new AssertionError("Lost target or mask");
                holdOriginal(c, false);
                LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', false);
            })
            .awaitClient("models restored", c -> assertHidden(pin, true))
            .client("pin differences", WorkspaceTests::toggleDifferences)
            .awaitClient("texture hidden again", c -> assertHidden(pin, false))
            .resizeWindow(680, 410)
            .capture("flood-differences-compact")
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .click(FormaUi.help("split", "Split side by side"))
            .click(FormaUi.help("flood output", "Choose a block from the palette"));
        type(scenario, "bookshelf").key(Keyboard.KEY_DOWN, '\0')
            .awaitClient("candidate replaces markers without changing the pinned output", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.material != STONE_BRICKS || !pin.equals(state.editPin)
                    || !state.fillDifferences
                    || workspace(screen).views.count() != 2) throw new AssertionError("Lost flood settings or view");
                assertFiveBlockPreview(screen);
                assertHidden(pin, true);
            })
            .capture("flood-browse-split")
            .escape()
            .awaitClient("dismissal restores differences", c -> {
                if (state(c.screen(EditorScreen.class)).material != STONE_BRICKS)
                    throw new AssertionError("Browsing committed the candidate");
                assertHidden(pin, false);
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Multiple viewports"))
            .client("generate over the loaded platform", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                workspace(screen).selectTool(Tool.DEFORM);
                String previous = state.generateExpression;
                var mode = state.formulaMode;
                boolean brush = state.formulaBrush;
                boolean hollow = state.generateHollow;
                c.afterTest(() -> {
                    state.generateExpression = previous;
                    state.formulaMode = mode;
                    state.formulaBrush = brush;
                    state.generateHollow = hollow;
                });
                state.formulaMode = Formula.Mode.GENERATE;
                state.formulaBrush = false;
                state.generateHollow = false;
                state.generateExpression = "1";
                state.fillDifferences = false;
                state.selection.commit(new Cuboid(platform.first, platform.last), false);
            })
            .awaitClient("textured replacements cover the entire platform", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.fillDifferences || state.targetPreviewIncomplete
                    || state.previewMaterials == null
                    || state.previewMaterials.counts()
                        .total() != PLATFORM_SIZE * PLATFORM_SIZE
                    || !screen.viewport()
                        .canCompare())
                    throw new AssertionError(state.targetPreviewStatus);
                assertHidden(pin, true);
            })
            .client("compare the generated platform", c -> holdOriginal(c, true))
            .awaitClient("comparison reveals the original stone", c -> assertHidden(pin, false))
            .client("release comparison", c -> holdOriginal(c, false))
            .awaitClient("generated textures return", c -> assertHidden(pin, true))
            .client("include an unloaded cell with differences enabled", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.fillDifferences = true;
                BlockPos far = pin.add(new BlockPos(10000, 0, 0));
                state.selection.commit(new Cuboid(far, far), true);
            })
            .awaitClient("unloaded selection clears the model, counts and comparison", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.fillDifferences || !state.targetPreviewStatus.equals("Preview incomplete · unloaded chunks")
                    || !state.targetPreviewIncomplete
                    || state.previewMaterials != null
                    || screen.viewport()
                        .canCompare()
                    || screen.viewport()
                        .canShowDifferences())
                    throw new AssertionError(state.targetPreviewStatus);
                assertHidden(pin, false);
            })
            .awaitServer("no preview changed the platform", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    private static void assertHidden(BlockPos pos, boolean hidden) {
        if (MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z) != hidden)
            throw new AssertionError("Expected hidden=" + hidden + " at " + pos);
    }

    @GameTest(timeoutTicks = 900)
    public static void differenceShortcuts(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("prepare a textured replacement", c -> {
            armChips(c);
            EditorState state = state(c.screen(EditorScreen.class));
            boolean previous = state.fillDifferences;
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> state.fillDifferences = previous);
            state.fillDifferences = false;
        })
            .awaitClient("ready to compare", WorkspaceTests::assertComparableFill)
            .client("show both default bindings", c -> {
                if (!"I".equals(EditorShortcut.HOLD_DIFFERENCES.binding(Keyboard.KEY_RSHIFT))
                    || !"Ctrl+I".equals(EditorShortcut.TOGGLE_DIFFERENCES.binding(Keyboard.KEY_RSHIFT)))
                    throw new AssertionError("Missing difference shortcuts");
            })
            .client("hold differences", c -> LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', true))
            .awaitClient("markers replace the texture", c -> {
                BlockPos pos = platform.center;
                if (!state(c.screen(EditorScreen.class)).fillDifferences
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Still showing the texture");
            })
            .capture("held-differences")
            .client("original takes priority without cancelling differences", c -> holdOriginal(c, true))
            .capture("original-over-differences")
            .client("release original, then differences", c -> {
                holdOriginal(c, false);
                if (!state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Lost hold");
                LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', false);
            })
            .awaitClient("release restores textures", c -> {
                BlockPos pos = platform.center;
                if (state(c.screen(EditorScreen.class)).fillDifferences
                    || !MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Texture did not return");
            })
            .client("toggle on", WorkspaceTests::toggleDifferences)
            .key(Keyboard.KEY_I, 'i')
            .client("hold leaves toggle on", c -> {
                if (!state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Lost toggle");
                toggleDifferences(c);
                if (state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Toggle still on");
                LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', true);
            })
            .escape()
            .client("escape ends the hold", c -> {
                if (state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Still held");
                LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', false);
            })
            .click(FormaUi.member("rail.search", Workspace::toolFilter))
            .key(Keyboard.KEY_I, 'i')
            .client("filter receives the shortcut", c -> {
                assertFilter(c.screen(), "i");
                if (state(c.screen(EditorScreen.class)).fillDifferences) throw new AssertionError("Shortcut in text");
            })
            .awaitServer("preview shortcuts never write blocks", () -> platform.assertAll(Blocks.cobblestone))
            .succeed();
    }

    private static void toggleDifferences(ClientTest c) {
        LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', true);
        LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', true);
        // A window manager may deliver the held chord again without a key-up when focus returns.
        LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', true);
        LwjglInput.key(c.screen(), Keyboard.KEY_I, 'i', false);
        LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', false);
    }

    @GameTest(timeoutTicks = 1200)
    public static void fillPreviewComparison(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("preview brick replacement", c -> {
            armChips(c);
            c.afterTest(LwjglInput::release);
        })
            .awaitClient("replacement ready", WorkspaceTests::assertComparableFill)
            .scroll(FormaUi.label("Show original"), -120)
            .client("ordinary scrolling leaves opacity alone", c -> {
                if (state(c.screen(EditorScreen.class)).previewOpacity != 75)
                    throw new AssertionError("Opacity changed");
                LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', true);
            })
            .scroll(FormaUi.label("Show original"), -120)
            .client("adjust opacity over comparison", c -> {
                LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', false);
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.previewOpacity != 70 || state.original)
                    throw new AssertionError("Opacity " + state.previewOpacity);
                String tip = workspace(c.screen(EditorScreen.class)).input.tooltip();
                if (!tip.contains("\tO") || !tip.contains("70%")) throw new AssertionError("Tooltip " + tip);
            })
            .capture("replace-opacity")
            .client("hold original", c -> holdOriginal(c, true))
            .awaitClient("original visible", c -> {
                BlockPos pos = platform.center;
                if (MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Original still hidden");
            })
            .capture("replace-held")
            .client("release restores preview", c -> holdOriginal(c, false))
            .click(FormaUi.label("Show original"))
            .key(Keyboard.KEY_O, 'o')
            .click(FormaUi.label("Show result"))
            .client("hold before escape", c -> holdOriginal(c, true))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("escape ends only the hold", c -> {
                if (state(c.screen(EditorScreen.class)).original) throw new AssertionError("Still comparing");
                holdOriginal(c, false);
                holdOriginal(c, true);
                workspace(c.screen(EditorScreen.class)).toggleShortcuts();
            })
            .awaitClient(
                "shortcut popup restores preview",
                c -> { if (state(c.screen(EditorScreen.class)).original) throw new AssertionError("Still comparing"); })
            .client("hold again after dismissing shortcuts", c -> {
                holdOriginal(c, false);
                workspace(c.screen(EditorScreen.class)).toggleShortcuts();
                holdOriginal(c, true);
            })
            .click(FormaUi.member("rail.search", Workspace::toolFilter))
            .awaitClient(
                "text focus restores preview",
                c -> { if (state(c.screen(EditorScreen.class)).original) throw new AssertionError("Still comparing"); })
            .client("type the shortcut into the filter", c -> {
                holdOriginal(c, false);
                LwjglInput.key(c.screen(), Keyboard.KEY_O, 'o', true);
                if (state(c.screen(EditorScreen.class)).original) throw new AssertionError("Search started comparison");
                assertFilter(c.screen(), "o");
                holdOriginal(c, false);
            })
            .key(Keyboard.KEY_BACK, '\b')
            .click(FormaUi.label("Fill"))
            .awaitClient("fill preview ready", WorkspaceTests::assertComparableFill)
            .client("change selection while held", c -> {
                holdOriginal(c, true);
                state(c.screen(EditorScreen.class)).selection.resizeActive(new Cuboid(platform.first, platform.center));
            })
            .awaitClient("new selection restores result", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).original || !screen.builds()
                    .canCompareFill()) throw new AssertionError("Stale hold");
            })
            .client("hold before switching tools", c -> {
                holdOriginal(c, false);
                holdOriginal(c, true);
            })
            .key(Keyboard.KEY_B, 'b')
            .client("Select restores the original viewing preference", c -> {
                assertTool(c.screen(), Tool.BOX);
                if (state(c.screen(EditorScreen.class)).original) throw new AssertionError("Stale hold");
                holdOriginal(c, false);
                workspace(c.screen(EditorScreen.class)).selectTool(Tool.FILL);
            })
            .awaitClient("fill ready again", WorkspaceTests::assertComparableFill)
            .client("close during comparison", c -> {
                holdOriginal(c, true);
                EditorState state = state(c.screen(EditorScreen.class));
                LwjglInput.key(c.screen(), Keyboard.KEY_RSHIFT, '\0', true);
                assertClosed(c.screen());
                if (state.original) throw new AssertionError("Hold survived close");
            })
            .awaitServer("comparison never edits the platform", () -> platform.assertAll(Blocks.cobblestone))
            .succeed();
    }

    private static void assertComparableFill(ClientTest c) {
        EditorScreen screen = c.screen(EditorScreen.class);
        if (!screen.builds()
            .canCompareFill()) throw new AssertionError("No preview");
    }

    private static void holdOriginal(ClientTest c, boolean pressed) {
        LwjglInput.key(c.screen(), Keyboard.KEY_O, 'o', pressed);
        if (state(c.screen(EditorScreen.class)).original != pressed) throw new AssertionError("Hold " + pressed);
    }

    @GameTest(timeoutTicks = 900)
    public static void recolorArea(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("open Recolor", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.RECOLOR))
            .awaitClient("preview bricks", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.active() == null) throw new AssertionError(draft.status());
            })
            .click(FormaUi.label("Limit area"))
            .awaitClient("highlight the group before picking a replacement", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.areaHighlight() != draft.active()) throw new AssertionError("Missing group highlight");
            })
            .capture("area-highlight")
            .click(FormaUi.label("Cancel"))
            .client("choose bricks", c -> state(c.screen(EditorScreen.class)).recolor.set(STONE_BRICKS.block()))
            .click(FormaUi.label("Limit area"))
            .awaitClient("the full draft is still visible", c -> checkAreaPreview(c.screen(EditorScreen.class), 25))
            .capture("area-start")
            .rightClick(FormaUi.block("first corner", platform.first))
            .rightClick(FormaUi.block("second corner", platform.center))
            .awaitClient("only inside", c -> checkAreaPreview(c.screen(EditorScreen.class), 9))
            .capture("area-inside")
            .client("undo the area", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("whole group again", c -> checkAreaPreview(c.screen(EditorScreen.class), 25))
            .client("redo the area", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("area restored", c -> checkAreaPreview(c.screen(EditorScreen.class), 9))
            .click(FormaUi.label("Protect inside"))
            .awaitClient("only outside", c -> checkAreaPreview(c.screen(EditorScreen.class), 16))
            .capture("area-protect")
            .resizeWindow(850, 513)
            .awaitClient("keep the draft through resize", c -> checkAreaPreview(c.screen(EditorScreen.class), 16))
            .capture("area-compact")
            .click(FormaUi.label("Only inside"))
            .awaitClient("switch sides at compact width", c -> checkAreaPreview(c.screen(EditorScreen.class), 9))
            .resizeWindow(1920, 1080)
            .key(Keyboard.KEY_ESCAPE, '\0')
            .awaitClient("back to the unmodified draft", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.RECOLOR || state.selection.count() != 25
                    || !state.targetPreviewStatus.equals("25 blocks in preview"))
                    throw new AssertionError(state.targetPreviewStatus);
            })
            .click(FormaUi.label("Limit area"))
            .click(FormaUi.label("Protect inside"))
            .rightClick(FormaUi.block("first corner", platform.first))
            .rightClick(FormaUi.block("second corner", platform.center))
            .click(FormaUi.label("Use area"))
            .awaitClient("confirmed only in the draft", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.RECOLOR || state.selection.count() != 25
                    || state.recolor.active()
                        .count() != 16
                    || !state.recolor.roles()
                        .get(1).excluded
                    || !state.targetPreviewStatus.equals("16 blocks in preview")
                    || Minecraft.getMinecraft().theWorld.getBlock(platform.last.x, platform.last.y, platform.last.z)
                        != Blocks.stone)
                    throw new AssertionError(state.targetPreviewStatus);
            })
            .capture("area-draft")
            .succeed();
    }

    private static void checkAreaPreview(EditorScreen screen, int count) {
        EditorState state = state(screen);
        if (!state.recolor.limiting() || !screen.viewport()
            .canCompare()
            || screen.builds()
                .canRecolor()
            || !state.targetPreviewStatus.equals(count + " blocks in preview"))
            throw new AssertionError("Expected " + count + " in area preview, got " + state.targetPreviewStatus);
    }

    @GameTest(timeoutTicks = 1200)
    public static void recolorBuilding(GameTestHelper helper) {
        int[] frames = { 0 };
        Platform platform = platform(helper, Blocks.stone);
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform);
        scenario.client("open recolor", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.RECOLOR))
            .awaitClient("count source materials", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.active() == null || draft.active()
                    .count() != 25) throw new AssertionError(draft.status());
            })
            .capture("recolor-roles")
            .client("Alt-drag a world block to the group", c -> {
                var screen = c.screen(EditorScreen.class);
                Point start = FormaUi.viewportCenter(c.mainWindow());
                Point end = FormaUi.centerOfHelp("Add materials from the color browser")
                    .apply(c.mainWindow());
                LwjglInput.key(screen, Keyboard.KEY_LMENU, '\0', true);
                try {
                    LwjglInput.mouse(screen, start.x, start.y, 0, true);
                    LwjglInput.mouse(screen, end.x, end.y, 0, false);
                } finally {
                    LwjglInput.key(screen, Keyboard.KEY_LMENU, '\0', false);
                }
            })
            .awaitClient("world drag changes only draft layers", c -> {
                var group = state(c.screen(EditorScreen.class)).recolor.active();
                if (group.size() != 2 || !group.material(1)
                    .equals(STONE.block())) throw new AssertionError("Alt-drag did not add Stone");
            })
            .click(FormaUi.label("Reset all"))
            .client("hover group", c -> {
                Point point = FormaUi.centerOfHelp("Edit materials")
                    .apply(c.mainWindow());
                LwjglInput.move(c.screen(), point.x, point.y);
            })
            .awaitClient("keep group highlighted", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.highlight != draft.active() || ++frames[0] < 5) throw new AssertionError("Group hover");
            })
            .capture("recolor-hover")
            .client("preview magenta glass", c -> {
                LwjglInput.move(c.screen(), 1, 1);
                state(c.screen(EditorScreen.class)).recolor.set(new BlockVariant("minecraft:stained_glass", 2));
            })
            .awaitClient("glass replaces terrain", c -> {
                var screen = c.screen(EditorScreen.class);
                if (state(screen).recolor.highlight != null || !screen.builds()
                    .canRecolor()
                    || !com.worive.forma.client.viewport.MoveHiding
                        .hides(Minecraft.getMinecraft().theWorld, platform.first.x, platform.first.y, platform.first.z)
                    || ++frames[0] < 12) throw new AssertionError("Original terrain still visible");
            })
            .capture("recolor-glass")
            .click(FormaUi.help("open filters", "Combine block properties"))
            .click(FormaUi.help("solid glass", "Only · Full cubes"))
            .click(FormaUi.help("transparent textures", "Only · Transparent"))
            .click(FormaUi.help("exclude gravity", "Exclude · Falling blocks"))
            .capture("recolor-filters")
            .resizeWindow(1280, 720)
            .capture("recolor-compact")
            .click(FormaUi.help("close filters", "Combine block properties"))
            .capture("recolor-chips")
            .click(FormaUi.help("remove transparent rule", "Remove filter · Transparent"))
            .click(FormaUi.label("Block filters (2)"))
            .click(FormaUi.help("close two filters", "Combine block properties"))
            .resizeWindow(1920, 1080)
            .click(FormaUi.help("reset filters", "Clear color, pattern"))
            .click(FormaUi.label("Reset all"))
            .click(FormaUi.button("edit this group", b -> b.help.startsWith("Edit materials") && b.primary))
            .click(FormaUi.label("Gradient"))
            .click(FormaUi.help("select X gradient", "Width · West to east"))
            .click(FormaUi.widget("layer weight", w -> w instanceof Slider s && s.help.equals("Relative weight")))
            .key(Keyboard.KEY_3, '3')
            .key(Keyboard.KEY_RETURN, '\r')
            .click(FormaUi.label("All blocks"))
            .click(FormaUi.label("+ Add block"))
            .awaitClient("use the docked color browser", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!state(screen).recolor.appending() || workspace(screen).input.popupOpen()
                    || !(workspace(screen).input.focusedWidget() instanceof TextField))
                    throw new AssertionError("Group Add did not target sidebar search");
            });
        type(scenario, "stonebrick").key(Keyboard.KEY_DOWN, '\0')
            .key(Keyboard.KEY_END, '\0')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("add from sidebar", c -> {
                var role = state(c.screen(EditorScreen.class)).recolor.active();
                if (role.size() != 2 || role.pattern()
                    .stops()
                    .get(0)
                    .weight() != 3
                    || !role.material(1)
                        .equals(STONE_BRICKS.block()))
                    throw new AssertionError("Expected Stone Bricks in the second layer");
            })
            .click(FormaUi.help("target selected layer", "Choose a replacement for the selected row"))
            .key(Keyboard.KEY_BACK, '\b')
            .click(FormaUi.label("All blocks"))
            .click(FormaUi.label("Staggered"))
            .click(
                FormaUi.widget(
                    "spread",
                    w -> w instanceof Slider slider && slider.help.startsWith("How many blocks neighboring")))
            .click(FormaUi.label("Reverse"))
            .awaitClient("group uses both materials", c -> {
                var screen = c.screen(EditorScreen.class);
                var group = state(screen).recolor.active();
                if (group.size() != 2 || !group.pattern()
                    .clustered()
                    || group.pattern()
                        .spread() <= 1
                    || !group.material(0)
                        .equals(STONE_BRICKS.block())
                    || !screen.builds()
                        .canRecolor())
                    throw new AssertionError("Group gradient missing");
            })
            .capture("recolor-group-gradient")
            .click(FormaUi.label("Follow base"))
            .click(
                FormaUi.widget(
                    "fade height",
                    w -> w instanceof Slider slider && slider.help.startsWith("Height of the fade")))
            .key(Keyboard.KEY_RETURN, '\r')
            .key(Keyboard.KEY_8, '8')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("set a fade relative to each column", c -> {
                var gradient = state(c.screen(EditorScreen.class)).recolor.active()
                    .pattern();
                if (gradient.fadeHeight() != 8 || !gradient.direction()
                    .vertical() || !gradient.clustered()) throw new AssertionError("Lost fade or stagger settings");
            })
            .capture("recolor-follow-base")
            .click(FormaUi.help("select Y gradient", "Height · Top layer listed first"))
            .client("add a top texture", c -> state(c.screen(EditorScreen.class)).recolor.append(COBBLESTONE.block()))
            .click(FormaUi.label("Cobblestone"))
            .capture("recolor-layers")
            .click(FormaUi.label("Save as"))
            .client(
                "name the layers",
                c -> ((TextField) workspace(c.screen(EditorScreen.class)).input.focusedWidget()).set("hqa layers"))
            .click(FormaUi.label("Save"))
            .click(FormaUi.label("Blocks"))
            .client("middle-click the top layer", c -> {
                Point row = FormaUi.centerOfHelp("Cobblestone · Click to replace")
                    .apply(c.mainWindow());
                LwjglInput.mouse(c.screen(), row.x, row.y, 2, true);
                LwjglInput.mouse(c.screen(), row.x, row.y, 2, false);
            })
            .awaitClient("remove just the top layer", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.currentPalette() != null || draft.active()
                    .size() != 2
                    || !draft.active()
                        .material(1)
                        .equals(STONE.block()))
                    throw new AssertionError("Wrong layer");
            })
            .click(FormaUi.help("select replacement", "Choose a replacement for the selected row"))
            .key(Keyboard.KEY_DOWN, '\0')
            .client("drop a sidebar tile on the selected build without an intermediate mouse event", c -> {
                var screen = c.screen(EditorScreen.class);
                var workspace = workspace(screen);
                Rect grid = workspace.input.focusedWidget().bounds;
                Rectangle tile = FormaUi.toScreen(screen, workspace, new Rect(grid.x, grid.y, 36, 36));
                Point end = FormaUi.viewportCenter(c.mainWindow());
                LwjglInput.mouse(screen, (int) tile.getCenterX(), (int) tile.getCenterY(), 0, true);
                LwjglInput.mouse(screen, end.x, end.y, 0, false);
            })
            .awaitClient("drop appends even when replacing", c -> {
                if (state(c.screen(EditorScreen.class)).recolor.active()
                    .size() != 3) throw new AssertionError("Viewport drop did not add a layer");
            })
            .click(FormaUi.label("Groups"))
            .click(FormaUi.label("Reset all"))
            .click(FormaUi.help("manage groups", "Group tools ·"))
            .click(FormaUi.label("Split"))
            .client("cut out one corner", c -> {
                var screen = c.screen(EditorScreen.class);
                state(screen).selection.commit(new Cuboid(platform.first, platform.first), false);
            })
            .click(FormaUi.label("Create group"))
            .awaitClient("roles keep their own positions", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.roles()
                    .size() != 2
                    || draft.active()
                        .count() != 1)
                    throw new AssertionError("Missing split");
            })
            .click(FormaUi.label("Solo"))
            .capture("recolor-isolate")
            .click(FormaUi.label("Return to building"))
            .click(FormaUi.label("Rescan"))
            .awaitClient("scan the whole source again", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.active() == null || draft.active()
                    .count() != 25) throw new AssertionError("Lost source");
            })
            .click(FormaUi.label("Restore draft"))
            .awaitClient(
                "recover the split after rescanning",
                c -> {
                    if (state(c.screen(EditorScreen.class)).recolor.roles()
                        .size() != 2) throw new AssertionError("Lost split");
                })
            .click(FormaUi.help("undo restore", "Undo last color change"))
            .click(FormaUi.label("Palettes"))
            .capture("recolor-library")
            .click(FormaUi.label("Generate"))
            .capture("recolor-generate")
            .click(FormaUi.label("Randomize"))
            .awaitClient("generate from the resource pack", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .canRecolor()) throw new AssertionError("No matching material");
            })
            .click(FormaUi.label("Reset all"))
            .click(FormaUi.label("Groups"))
            .click(FormaUi.label("+ Add block"))
            .capture("recolor-picker")
            .click(FormaUi.label("Groups"))
            .resizeWindow(960, 540)
            .click(FormaUi.help("replace group output", "Replace the selected material in the color browser"))
            .awaitClient("keep both panels beside the build at minimum size", c -> {
                var screen = c.screen(EditorScreen.class);
                var ui = workspace(screen);
                if (state(screen).recolor.appending() || ui.input.popupOpen()
                    || ui.viewport().x < 260
                    || ui.viewport().width < 330)
                    throw new AssertionError("Expected docked browser beside the build, viewport " + ui.viewport());
            })
            .click(FormaUi.help("browser filters", "Combine block properties"))
            .click(FormaUi.help("exclude transparency", "Exclude · Transparent"))
            .click(FormaUi.help("require crafting recipe", "Only · Has recipe"))
            .capture("recolor-picker-filters")
            .click(FormaUi.help("close browser filters", "Combine block properties"))
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("Block filters (2)"))
            .click(FormaUi.help("clear shared filters", "Clear color, pattern"))
            .click(FormaUi.help("close shared filters", "Combine block properties"))
            .client("preview brick", c -> state(c.screen(EditorScreen.class)).recolor.set(STONE_BRICKS.block()))
            .awaitClient("preview all cells", c -> {
                var screen = c.screen(EditorScreen.class);
                var state = state(screen);
                if (!screen.builds()
                    .canRecolor() || state.previewMaterials == null
                    || state.previewMaterials.counts()
                        .total() != 25)
                    throw new AssertionError(state.targetPreviewStatus);
            })
            .capture("recolor-preview")
            .client("hold original building", c -> holdOriginal(c, true))
            .awaitClient(
                "no hidden palette apply",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .builds()
                        .canRecolor()) throw new AssertionError("Original is still actionable");
                })
            .client("release original building", c -> holdOriginal(c, false))
            .click(FormaUi.label("Before"))
            .awaitClient(
                "show original",
                c -> { if (!state(c.screen(EditorScreen.class)).original) throw new AssertionError("Not comparing"); })
            .click(FormaUi.label("After"))
            .awaitClient(
                "return to preview",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .canRecolor()) throw new AssertionError("Lost draft");
                })
            .click(FormaUi.label("Save as"))
            .click(
                FormaUi.widget(
                    "palette name",
                    w -> w instanceof TextField field && field.help.startsWith("Name a building")))
            .client(
                "name palette",
                c -> ((TextField) workspace(c.screen(EditorScreen.class)).input.focusedWidget()).set("hqa bricks"))
            .click(FormaUi.label("Save"))
            .click(FormaUi.label("Groups"))
            .click(FormaUi.label("Reset all"))
            .awaitClient(
                "reset keeps the original build",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .builds()
                        .canRecolor()) throw new AssertionError("Still has changes");
                })
            .click(FormaUi.label("Palettes"))
            .click(FormaUi.label("hqa bricks · 1 group"))
            .awaitClient("restore saved materials", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .canRecolor()
                    || !state(screen).recolor.active()
                        .output()
                        .equals(STONE_BRICKS.block()))
                    throw new AssertionError("Palette did not restore brick");
            })
            .capture("recolor-saved")
            .click(FormaUi.label("Restore draft"))
            .awaitClient(
                "recover unsaved materials",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .builds()
                        .canRecolor()) throw new AssertionError("Lost original materials");
                })
            .click(FormaUi.button("next building palette", b -> b.help.equals("Next palette")))
            .awaitClient("cycle starts with saved layers", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.active()
                    .size() != 3
                    || !draft.currentPalette()
                        .name()
                        .equals("hqa layers"))
                    throw new AssertionError("Saved gradient missing");
            })
            .click(FormaUi.label("Delete"))
            .click(FormaUi.label("Confirm delete"))
            .click(FormaUi.label("hqa bricks · 1 group"))
            .click(FormaUi.label("Delete"))
            .click(FormaUi.label("Confirm delete"))
            .awaitServer("preview has not written", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Apply palette"))
            .awaitServer("one edit applied", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient(
                "recoverable result",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .canRecoverResult()) throw new AssertionError("waiting");
                })
            .client("undo applied palette", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitServer("one undo restores the build", () -> platform.assertAll(Blocks.stone))
            .awaitClient("the palette is editable again", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .canRecolor() || !state(screen).recolor.canUndoColor())
                    throw new AssertionError("Waiting for the restored color draft");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void recolorGroups(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stonebrick);
        for (int x : new int[] { 0, 4 }) for (int z : new int[] { 0, 4 }) helper.setBlock(x, 0, z, Blocks.nether_brick);
        for (int z = 1; z < 4; z++) {
            helper.setBlock(1, 0, z, Blocks.redstone_block);
            helper.setBlock(3, 0, z, Blocks.redstone_block);
        }
        helper.setBlock(2, 0, 1, Blocks.quartz_block);
        helper.setBlock(2, 0, 2, Blocks.gold_block);
        helper.setBlock(2, 0, 3, Blocks.quartz_block);
        helper.setBlock(2, 0, 0, Blocks.obsidian);
        helper.setBlock(2, 0, 4, Blocks.obsidian);
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("open group overview", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.RECOLOR))
            .awaitClient("count six distinct materials", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.roles()
                    .size() != 6
                    || draft.active()
                        .count() != 10)
                    throw new AssertionError(draft.status());
            })
            .client("preview two independent groups", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                draft.active().name = "Paving";
                draft.append(COBBLESTONE.block());
                draft.select(
                    draft.roles()
                        .get(1));
                draft.active().name = "Side accents";
                draft.set(new BlockVariant("minecraft:wool", 11));
                draft.append(new BlockVariant("minecraft:wool", 3));
            })
            .click(FormaUi.label("Blocks"))
            .click(FormaUi.label("Gradient"))
            .click(FormaUi.help("along the sides", "Depth · North to south"))
            .awaitClient("both groups have a visible preview", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .canRecolor()
                    || state(screen).recolor.active()
                        .pattern() == null)
                    throw new AssertionError("Waiting for the side gradient");
            })
            .capture("recolor-accents")
            .click(FormaUi.label("Generate"))
            .click(FormaUi.label("Group gradient"))
            .click(FormaUi.help("map north to south", "North to south"))
            .capture("recolor-gradient-helper")
            .click(FormaUi.label("Groups"))
            .capture("recolor-multiple")
            .resizeWindow(1280, 720)
            .capture("recolor-multiple-compact")
            .resizeWindow(1000, 562)
            .capture("recolor-laptop")
            .click(FormaUi.label("Reset all"))
            .click(FormaUi.help("undo reset", "Undo last color change"))
            .click(FormaUi.help("redo reset", "Redo color change"))
            .click(FormaUi.help("undo color", "Undo color change"))
            .awaitClient("one undo restores both edited groups", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.roles()
                    .get(0)
                    .size() != 2
                    || draft.roles()
                        .get(1)
                        .size() != 2)
                    throw new AssertionError("Reset lost group edits");
            })
            .click(
                FormaUi.widget(
                    "filter materials",
                    w -> w instanceof TextField field && field.help.startsWith("Filter by block name")));
        type(scenario, "glowstone").rightClick(FormaUi.block("gold center", platform.center))
            .awaitClient("pick gold through the preview", c -> {
                if (!state(c.screen(EditorScreen.class)).recolor.active()
                    .source()
                    .registry()
                    .equals("minecraft:gold_block")) throw new AssertionError("Wrong group");
            })
            .capture("recolor-filter-active")
            .click(FormaUi.help("clear material filter", "Clear block search"))
            .resizeWindow(880, 660)
            .capture("recolor-narrow")
            .resizeWindow(1280, 720)
            .click(FormaUi.catalogRow(Tool.BOX))
            .click(FormaUi.help("clear region", "Clear all regions and pending picks"))
            .click(FormaUi.label("Undo selection"))
            .click(FormaUi.catalogRow(Tool.RECOLOR))
            .awaitClient("the same selection recovers both groups", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.roles()
                    .size() != 6
                    || draft.roles()
                        .get(0)
                        .size() != 2
                    || draft.roles()
                        .get(1)
                        .size() != 2)
                    throw new AssertionError("Restored selection lost group edits");
            })
            .click(
                FormaUi.widget(
                    "group filter",
                    w -> w instanceof TextField field && field.help.startsWith("Search group names")));
        type(scenario, "quartz").key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("find an offscreen group", c -> {
                var group = state(c.screen(EditorScreen.class)).recolor.active();
                if (!group.source()
                    .registry()
                    .equals("minecraft:quartz_block")) throw new AssertionError(group.name);
            })
            .capture("recolor-filtered")
            .click(FormaUi.help("clear group filter", "Clear group search"))
            .click(FormaUi.label("Lock"))
            .resizeWindow(1920, 1080)
            .click(FormaUi.help("manage groups", "Group tools ·"))
            .capture("recolor-manage")
            .awaitClient("retain the edits and lock across layout changes", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (!draft.active().locked || draft.roles()
                    .get(1)
                    .size() != 2
                    || draft.roles()
                        .get(0)
                        .size() != 2)
                    throw new AssertionError("Group changed while navigating");
            })
            .awaitServer("preview preserves the floor", () -> helper.assertBlockPresent(Blocks.redstone_block, 1, 0, 1))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void workspaceImpact(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("configure masked Replace", c -> {
            armChips(c);
            EditorState state = state((EditorScreen) c.screen());
            state.replaceSources.clear();
            state.replaceSources.add(new EditorState.MatchEntry(STONE));
            state.globalMask.blocks.add(new EditorState.MatchEntry(COBBLESTONE));
        })
            .awaitClient("mask excludes all matches", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                EditorState.Impact impact = screen.builds()
                    .impact();
                if (impact == null || impact.matched() != 25
                    || impact.masked() != 25
                    || impact.changes() != 0
                    || screen.builds()
                        .canFill())
                    throw new AssertionError("Masked preview " + impact);
            })
            .capture("masked-replace")
            .resizeWindow(680, 410)
            .capture("compact-masked-replace")
            .click(FormaUi.label("Edit mask"))
            .capture("compact-edit-mask")
            .resizeWindow(1920, 1080)
            .capture("edit-mask")
            .click(FormaUi.label("Use mask for Fill / Replace"))
            .awaitClient("ignoring the mask restores all matches", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || impact.changes() != 25) throw new AssertionError("Preview " + impact);
            })
            .click(FormaUi.label("Use mask for Fill / Replace"))
            .awaitClient("restoring the mask blocks all matches", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || impact.masked() != 25) throw new AssertionError("Preview " + impact);
            })
            .click(FormaUi.widget("close mask", w -> "Collapse Mask".equals(w.tooltip(0, 0))))
            .client("identical output", c -> {
                EditorState state = state((EditorScreen) c.screen());
                state.globalMask.clear();
                state.material = STONE;
            })
            .awaitClient("identical output disabled", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (screen.builds()
                    .impact() == null || screen.builds()
                        .canFill())
                    throw new AssertionError("Identical output");
            })
            .client("choose bricks", c -> state((EditorScreen) c.screen()).material = STONE_BRICKS)
            .awaitClient("all 25 will change", c -> {
                EditorState.Impact impact = ((EditorScreen) c.screen()).builds()
                    .impact();
                if (impact == null || impact.changes() != 25) throw new AssertionError("Preview " + impact);
            })
            .capture("ready-replace")
            .awaitClient("hover the exact replacement", c -> {
                Point action = FormaUi.centerOfHelp("25 matched")
                    .apply(c.mainWindow());
                if (action == null) throw new AssertionError("Missing replacement");
                LwjglInput.move(c.screen(), action.x, action.y);
            })
            .awaitClient("only incoming stone bricks appear in the bill", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                String tooltip = workspace(screen).input.tooltip();
                if (!tooltip.contains("minecraft:stonebrick") || !tooltip.contains("Right-click")
                    || state(screen).previewMaterials == null
                    || state(screen).previewMaterials.counts()
                        .total() != 25)
                    throw new AssertionError(tooltip);
            })
            .click(FormaUi.label("Show original"))
            .awaitClient("restore the original platform before capture", c -> {
                BlockPos pos = platform.center;
                if (!state(c.screen(EditorScreen.class)).original
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Original still hidden by the preview");
            })
            // Angelica can still be uploading terrain when the visibility mask clears. Keep both frames.
            .capture("original-transition")
            .capture("original")
            .click(FormaUi.label("Show result"))
            .server("preview leaves the world unchanged", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Replace 25"))
            .awaitServer("server agrees", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient("result offers recovery", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .canRecoverResult()
                    || !workspace(screen).toastTexts()
                        .contains(
                            screen.builds()
                                .resultMessage()))
                    throw new AssertionError("Waiting for the completed edit");
            })
            .client("switch to Move", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.MOVE))
            .capture("after-switch")
            .client("set a move offset", c -> state(c.screen(EditorScreen.class)).moveOffset = new BlockPos(1, 0, 0))
            .awaitClient(
                "Move ready despite result",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .canMove()) throw new AssertionError("Move disabled");
                })
            .client("clear the offset", c -> state(c.screen(EditorScreen.class)).clearMove())
            .click(FormaUi.button("Undo toast", b -> b.primary && "Undo".equals(b.label.get())))
            .awaitServer("toast undo restored stone", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Review recent edits"))
            .capture("recovery")
            .escape()
            .click(FormaUi.label("Isolate"))
            .capture("isolated")
            .click(FormaUi.label("Show world"))
            .withinTicks(300)
            .awaitClient("Move remains idle after results expire", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!workspace(screen).toastTexts()
                    .isEmpty() || screen.builds()
                        .busy()
                    || screen.builds()
                        .canMove())
                    throw new AssertionError("Waiting for results to expire");
            })
            .awaitClient("return to Move", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (state.tool != Tool.MOVE || state.isolated) throw new AssertionError("Still isolated");
            })
            .click(FormaUi.help("interface", "Workspace settings"))
            .capture("interface")
            .click(FormaUi.label("Keybindings"))
            .capture("keybindings")
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void isolatedGlass(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.gold_block);
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++)
            helper.setBlock(x, 1, z, x < 2 ? Blocks.glass : Blocks.stained_glass, x < 2 ? 0 : 3);
        helper.afterTest(() -> {
            for (int x = 0; x < PLATFORM_SIZE; x++)
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, 1, z, Blocks.air);
        });
        lookingDownAtPlatform(helper).client("select glass over gold", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            Cuboid box = new Cuboid(platform.first, platform.at(4, 4));
            screen.state().selection.commit(box, false);
            camera(screen).lookAlong(0, 90);
            camera(screen).frame(List.of(box), null);
        })
            .click(FormaUi.label("Isolate"))
            .awaitClient("glass is pickable over the gold", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!screen.state().isolated || screen.state().isolationLoading)
                    throw new AssertionError("Loading glass");
                PathTargets.assertTopPick(screen.viewport(), platform.at(2, 2));
            })
            .capture("glass-over-gold")
            .client(
                "cut away the glass roof",
                c -> c.screen(EditorScreen.class)
                    .state().guides.cutaway.layers(1))
            .awaitClient(
                "gold exposed by cut",
                c -> PathTargets.assertTopPick(
                    c.screen(EditorScreen.class)
                        .viewport(),
                    platform.center))
            .capture("glass-removed")
            .client(
                "restore the glass roof",
                c -> c.screen(EditorScreen.class)
                    .state().guides.cutaway.layers(0))
            .awaitClient(
                "glass restored",
                c -> PathTargets.assertTopPick(
                    c.screen(EditorScreen.class)
                        .viewport(),
                    platform.at(2, 2)))
            .capture("glass-restored")
            .click(FormaUi.label("Show world"))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void isolationScale(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("select loaded terrain", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.INSPECT);
            BlockPos min = new BlockPos(platform.center.x - 64, 0, platform.center.z - 32);
            state(screen).selection.commit(new Cuboid(min, min.add(new BlockPos(127, 255, 63))), false);
        })
            .awaitClient("terrain delivered", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                int x0 = platform.center.x - 64, z0 = platform.center.z - 32;
                for (int x = x0 & ~15; x <= x0 + 127; x += 16) for (int z = z0 & ~15; z <= z0 + 63; z += 16)
                    if (!world.blockExists(x, 0, z) || world.getChunkFromBlockCoords(x, z)
                        .isEmpty()) throw new AssertionError("Waiting for chunk at " + x + ", " + z);
            })
            .click(FormaUi.label("Isolate"))
            .awaitClient("all two million cells processed", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.isolated || state.isolationLoading || state.selection.count() != 2_097_152)
                    throw new AssertionError("Waiting for the isolated terrain");
            })
            .capture("million")
            .server("change the selected center", () -> helper.setBlock(2, 0, 2, Blocks.gold_block))
            .awaitClient("gold received", c -> {
                BlockPos pos = platform.center;
                if (Minecraft.getMinecraft().theWorld.getBlock(pos.x, pos.y, pos.z) != Blocks.gold_block)
                    throw new AssertionError("Waiting for gold");
            })
            .capture("refreshed")
            .client("retain two separate cells", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.selection.commit(new Cuboid(platform.center, platform.center), false);
                state.selection.commit(new Cuboid(platform.first, platform.first), true);
            })
            .capture("sparse")
            .click(FormaUi.label("Show world"))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void fillThenUndoAndRedoFromEditMenu(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("switch to stone-brick Fill", WorkspaceTests::selectStoneBrickFill)
            .click(FormaUi.label("Show original"))
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("Enter only restores the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).original || screen.builds()
                    .busy()) throw new AssertionError("Unexpected Fill");
                assertComparableFill(c);
            })
            .server("comparison does not write", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Fill 25"))
            .withinTicks(200)
            .awaitServer("platform is stone bricks", () -> platform.assertAll(Blocks.stonebrick))
            .capture("filled")
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Undo"))
            .withinTicks(200)
            .awaitServer("undo restored stone", () -> platform.assertAll(Blocks.stone))
            .awaitClient("the fill preview is editable after undo", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).original || !screen.builds()
                    .canFill()) throw new AssertionError("Waiting for editable preview");
                assertComparableFill(c);
                if (!workspace(screen).toastTexts()
                    .contains("Undid 25 blocks")) throw new AssertionError("Waiting for the restored floor");
                assertHidden(platform.center, true);
            })
            .capture("fill-undone")
            .awaitClient("the same fill is ready again", WorkspaceTests::assertComparableFill)
            .server("resuming the preview leaves stone", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Redo"))
            .withinTicks(200)
            .awaitServer("redo brought the bricks back", () -> platform.assertAll(Blocks.stonebrick))
            .succeed();
    }

    private static void selectStoneBrickFill(ClientTest client) {
        EditorScreen screen = client.screen(EditorScreen.class);
        workspace(screen).selectTool(Tool.FILL);
        EditorState state = state(screen);
        Material savedMaterial = state.material;
        boolean savedWeighted = state.weightedFill;
        client.afterTest(() -> {
            state.material = savedMaterial;
            state.weightedFill = savedWeighted;
        });
        state.replacing = false;
        state.fillMode = Fill.Mode.VOLUME;
        state.material = STONE_BRICKS;
        state.weightedFill = false;
    }

    private static final ClientTarget FILL_OUTPUT = FormaUi.help("fill output chip", "Choose a block from the palette");
    private static final ClientTarget REPLACE_SOURCE = FormaUi.button(
        "cobblestone source chip",
        b -> b.help.equals("Change this block") && "Cobblestone".equals(b.label.get()));
    private static final Material COBBLESTONE = new Material("Cobblestone", "minecraft:cobblestone", 0, null);
    private static final Material STONE_BRICKS = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
    private static final Material STONE = new Material("Stone", "minecraft:stone", 0, null);

    /** Fill tool, Replace on, with cobblestone as the one Replace source chip and stone bricks as the output. */
    private static void armChips(ClientTest c) {
        EditorState state = state((EditorScreen) c.screen());
        Material output = state.material;
        boolean replacing = state.replacing;
        c.afterTest(() -> {
            state.material = output;
            state.replacing = replacing;
            state.replaceSources.clear();
            state.globalMask.clear();
        });
        workspace((EditorScreen) c.screen()).selectTool(Tool.FILL);
        state.material = STONE_BRICKS;
        state.replacing = true;
        state.replaceSources.clear();
        state.replaceSources.add(new EditorState.MatchEntry(COBBLESTONE));
    }

    @GameTest(timeoutTicks = 1500)
    public static void droppingAChipPreviewsReplaceUntilConfirmed(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("arm the chips", c -> {
            armChips(c);
            state(c.screen(EditorScreen.class)).replaceSources.add(new EditorState.MatchEntry(STONE));
        })
            .drag(REPLACE_SOURCE)
            .to(FormaUi::viewportCenter)
            .overFrames(8)
            .withinTicks(200)
            .awaitClient("drop previews all 25 matches without submitting", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState.Impact impact = screen.builds()
                    .impact();
                if (impact == null || impact.changes() != 25
                    || !state(screen).replacing
                    || !state(screen).material.registry.equals("minecraft:cobblestone")
                    || screen.builds()
                        .busy())
                    throw new AssertionError("Waiting for the dropped Replace output");
            })
            .awaitServer("drop leaves the platform untouched", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Replace 25"))
            .awaitServer("platform is cobblestone, not stone bricks", () -> platform.assertAll(Blocks.cobblestone))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Undo"))
            .withinTicks(200)
            .awaitServer("one undo restored stone", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void droppingAChipHonorsTheMask(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(0, 0, 0, Blocks.dirt);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("arm the chips and a stone-only mask", c -> {
            armChips(c);
            EditorState state = state(c.screen(EditorScreen.class));
            state.replaceSources.add(new EditorState.MatchEntry(STONE));
            state.replaceSources.add(new EditorState.MatchEntry(new Material("Dirt", "minecraft:dirt", 0, null)));
            state.globalMask.blocks.add(new EditorState.MatchEntry(STONE));
        })
            .drag(REPLACE_SOURCE)
            .to(FormaUi::viewportCenter)
            .overFrames(8)
            .withinTicks(200)
            .click(FormaUi.label("Replace 24"))
            .awaitServer("stone became cobblestone and the dirt corner stayed", () -> {
                helper.assertBlockPresent(Blocks.dirt, 0, 0, 0);
                helper.assertBlockPresent(Blocks.cobblestone, 1, 0, 0);
                helper.assertBlockPresent(Blocks.cobblestone, PLATFORM_SIZE - 1, 0, PLATFORM_SIZE - 1);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void droppingAChipOnAFieldAddsItThere(GameTestHelper helper) {
        FormaUi.openWithoutSelection(ClientTest.scenario(helper))
            .client("arm the chips", WorkspaceTests::armChips)
            .drag(FILL_OUTPUT)
            .to(FormaUi.centerOfHelp("Add a block to match"))
            .overFrames(8)
            .awaitClient("stone bricks joined the Replace sources", c -> {
                List<EditorState.MatchEntry> sources = state((EditorScreen) c.screen()).replaceSources;
                if (sources.size() != 2 || !"minecraft:stonebrick".equals(sources.get(1).material.registry)) {
                    throw new AssertionError("Replace sources are " + sources.size());
                }
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void historyRowLooksAtItsEdit(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        double[] before = new double[1];
        selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("switch to stone-brick Fill", WorkspaceTests::selectStoneBrickFill)
            .click(FormaUi.label("Fill 25"))
            .withinTicks(200)
            .awaitServer("platform is stone bricks", () -> platform.assertAll(Blocks.stonebrick))
            .client("note camera distance", c -> before[0] = distance(c.screen(), platform.center))
            .click(FormaUi.help("recent history", "Recent edits and recovery"))
            .capture("recent-fill")
            .click(FormaUi.label("Open full history"))
            .awaitClient("full history accepts keys without activating a row", c -> {
                var focus = workspace(c.screen(EditorScreen.class)).input.focusedWidget();
                if (focus == null || !focus.getClass()
                    .getSimpleName()
                    .equals("HistoryList")) throw new AssertionError("Expected keyboard focus on history");
            })
            .key(Keyboard.KEY_HOME, '\0')
            .capture("history-jump")
            .key(Keyboard.KEY_END, '\0')
            .key(Keyboard.KEY_RIGHT, '\0')
            .server("framing leaves the edit intact", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient("camera framed the edit", c -> {
                double after = distance(c.screen(), platform.center);
                if (Math.abs(after - before[0]) < 0.5) {
                    throw new AssertionError("Camera distance " + after + ", was " + before[0]);
                }
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Clear history"))
            .capture("review-clear")
            .click(FormaUi.label("Cancel"))
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo survived cancellation", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.help("toolbar redo", "Redo the next edit"))
            .awaitServer("redo restored bricks", () -> platform.assertAll(Blocks.stonebrick))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Clear history"))
            .click(FormaUi.label("Confirm"))
            .awaitClient("history cleared", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                if (!builds.timeline().entries.isEmpty() || builds.canRecoverResult())
                    throw new AssertionError("History still available");
            })
            .awaitServer("clearing preserved bricks", () -> platform.assertAll(Blocks.stonebrick))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void multipartSelectionHistory(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        ClientTarget select = FormaUi.button("Select menu", b -> "Select".equals(b.label.get()) && b.help.isEmpty());
        Symmetry mirror = Symmetry.OFF.centered(new Cuboid(platform.first, platform.last));
        selectPlatform(lookingDownAtPlatform(helper), platform).client("keep a fixed mirror plane", c -> {
            EditorState state = state(c.screen(EditorScreen.class));
            Symmetry previous = state.symmetry;
            state.symmetry = mirror;
            c.afterTest(() -> {
                state.symmetry = previous;
                state.operation = EditorState.Operation.REPLACE;
                state.clearSelection();
            });
        })
            .click(FormaUi.label("Subtract"))
            .rightClick(FormaUi.block("start gap", pos(helper.absolute(2, 0, 0))))
            .capture("pending-subtract")
            .rightClick(FormaUi.block("end gap", pos(helper.absolute(2, 0, 4))))
            .awaitClient("cut a column", c -> assertCount(c.screen(), 20))
            .click(FormaUi.label("Add"))
            .rightClick(FormaUi.block("bridge", platform.center))
            .rightClick(FormaUi.block("one block", platform.center))
            .awaitClient("bridge is a second part", c -> assertCount(c.screen(), 21))
            .client("focus the cut part", c -> state(c.screen(EditorScreen.class)).selection.activate(0))
            .click(select)
            .click(FormaUi.label("Modify selection…"))
            .capture("arrange-selection")
            .click(FormaUi.help("align low faces", "Align low faces"))
            .awaitClient("bridge overlaps the left edge", c -> assertCount(c.screen(), 20))
            .click(select)
            .click(FormaUi.label("Undo selection"))
            .awaitClient("recover bridge", c -> assertCount(c.screen(), 21))
            .click(select)
            .click(FormaUi.label("Modify selection…"))
            .click(FormaUi.label("Shift"))
            .click(FormaUi.label("Up"))
            .click(FormaUi.button("apply shift", b -> b.primary && "Shift".equals(b.label.get())))
            .awaitClient("shift both parts", c -> assertMultipart(c.screen(EditorScreen.class), platform, 1, mirror))
            .click(select)
            .click(FormaUi.label("Undo selection"))
            .awaitClient("undo shift", c -> assertMultipart(c.screen(EditorScreen.class), platform, 0, mirror))
            .click(select)
            .click(FormaUi.label("Redo selection"))
            .awaitClient("redo shift", c -> assertMultipart(c.screen(EditorScreen.class), platform, 1, mirror))
            .click(FormaUi.label("Clear"))
            .awaitClient("clear both parts", c -> assertCount(c.screen(), 0))
            .capture("select-after-clear")
            .click(FormaUi.help("undo clear", "Undo the last selection change"))
            .awaitClient("recover clear", c -> assertMultipart(c.screen(EditorScreen.class), platform, 1, mirror))
            .server("world untouched", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    private static void assertMultipart(EditorScreen screen, Platform platform, int dy, Symmetry mirror) {
        EditorState state = state(screen);
        assertCount(screen, 21);
        BlockPos at = platform.center;
        if (state.selection.parts()
            .size() != 2 || state.selection.activeIndex() != 0
            || state.selection.activeBox() != null
            || !state.selection.allows(at.x, at.y + dy, at.z)
            || state.selection.allows(at.x, at.y + dy, at.z + 1)
            || !state.selection.allows(at.x + 1, at.y + dy, at.z)
            || !mirror.equals(state.symmetry))
            throw new AssertionError("Lost selection geometry, focus or mirror plane");
    }

    @GameTest(timeoutTicks = 900)
    public static void clearDropsTheSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).click(FormaUi.label("Clear"))
            .awaitClient("selection is empty", c -> {
                List<Cuboid> boxes = state((EditorScreen) c.screen()).selection.disjointSnapshot();
                if (!boxes.isEmpty()) throw new AssertionError("Selection is " + boxes);
            })
            .server("world untouched", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void swapPalettePairs(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        for (int x = 0; x < PLATFORM_SIZE; x++) helper.setBlock(x, 0, 1, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("prepare two inverse rows", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.FILL);
            EditorState state = state(screen);
            boolean replacing = state.replacing, paired = state.replacePaired;
            boolean weighted = state.weightedFill, started = state.fillMixStarted;
            var sources = List.copyOf(state.replaceSources);
            var outputs = List.copyOf(state.fillMix);
            c.afterTest(() -> {
                state.replacing = replacing;
                state.replacePaired = paired;
                state.weightedFill = weighted;
                state.fillMixStarted = started;
                state.replaceSources.clear();
                state.replaceSources.addAll(sources);
                state.fillMix.clear();
                state.fillMix.addAll(outputs);
            });
            state.replacing = true;
            state.weightedFill = false;
            state.replaceSources.clear();
            state.replaceSources.add(new EditorState.MatchEntry(mix("minecraft:stone", 1).material));
            state.replaceSources.add(new EditorState.MatchEntry(mix("minecraft:cobblestone", 1).material));
            state.fillMix.clear();
            state.fillMix.add(mix("minecraft:cobblestone", 1));
            state.fillMix.add(mix("minecraft:stone", 1));
        })
            .click(FormaUi.label("Pairs"))
            .awaitClient("both source rows change", c -> {
                EditorState.Impact impact = c.screen(EditorScreen.class)
                    .builds()
                    .impact();
                if (impact == null || impact.changes() != 25) throw new AssertionError("Preview " + impact);
            })
            .capture("paired-palette")
            .click(FormaUi.label("Replace 25"))
            .awaitServer("each original block swaps exactly once", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++)
                    helper.assertBlockPresent(z == 1 ? Blocks.stone : Blocks.cobblestone, x, 0, z);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("one undo restores both rows", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++)
                    helper.assertBlockPresent(z == 1 ? Blocks.cobblestone : Blocks.stone, x, 0, z);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void saveSelectionPalette(GameTestHelper helper) {
        File file = new File(
            Loader.instance()
                .getConfigDir(),
            "forma-materials.cfg");
        String name = "hqastripes";
        helper.afterTest(() -> {
            MaterialSets saved = EditorPreferences.materialSets(file);
            if (saved.find(name) != null) saved.delete(saved.find(name));
        });
        Platform platform = platform(helper, Blocks.stone);
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) helper.getWorld()
            .setBlock(
                platform.block(x, z).x,
                platform.block(x, z).y,
                platform.block(x, z).z,
                Blocks.wool,
                z == 1 ? 4 : 14,
                3);
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform).client("prepare Paint", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.PAINT);
            EditorState state = state(screen);
            boolean weighted = state.weightedFill, started = state.fillMixStarted;
            var before = List.copyOf(state.fillMix);
            c.afterTest(() -> {
                state.fillMix.clear();
                state.fillMix.addAll(before);
                state.weightedFill = weighted;
                state.fillMixStarted = started;
            });
            state.weightedFill = false;
        })
            .click(FormaUi.help("Paint output picker", "Choose a block from the palette"))
            .click(FormaUi.label("Sets"))
            .click(FormaUi.widget("set name", w -> w instanceof TextField f && f.help.startsWith("Name such")));
        type(scenario, name).click(FormaUi.label("Save selection"))
            .awaitClient("save exact wool colors without switching Paint", c -> {
                var set = EditorPreferences.materialSets(file)
                    .find(name);
                if (state(c.screen(EditorScreen.class)).weightedFill || set == null
                    || !"4:1".equals(set.ratio())
                    || !set.entries()
                        .get(0)
                        .block()
                        .equals(new BlockVariant("minecraft:wool", 14))
                    || !set.entries()
                        .get(1)
                        .block()
                        .equals(new BlockVariant("minecraft:wool", 4)))
                    throw new AssertionError("Unexpected palette " + set);
            })
            .capture("saved-stripes")
            .click(FormaUi.label("Load"))
            .awaitClient("load exact frequency mix", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.usesFillMix() || state.fillMix.size() != 2
                    || state.fillMix.get(0).weight != 4
                    || state.fillMix.get(1).weight != 1
                    || state.fillMix.get(0).material.block()
                        .metadata() != 14
                    || state.fillMix.get(1).material.block()
                        .metadata() != 4)
                    throw new AssertionError("Wrong Paint output");
            })
            .click(FormaUi.label("Damp"))
            .awaitClient("weathering the saved mix", c -> {
                if (state(c.screen(EditorScreen.class)).patternMode != EditorState.PatternMode.DAMP)
                    throw new AssertionError("Damp pattern not active");
            })
            .capture("damp-pattern")
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void sampleSelectionAsMix(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        for (int x = 0; x < PLATFORM_SIZE; x++) helper.setBlock(x, 0, 1, Blocks.cobblestone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("open Paint without a previous mix", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.PAINT);
            EditorState state = state(screen);
            boolean weighted = state.weightedFill, started = state.fillMixStarted;
            var previous = List.copyOf(state.fillMix);
            c.afterTest(() -> {
                state.fillMix.clear();
                state.fillMix.addAll(previous);
                state.weightedFill = weighted;
                state.fillMixStarted = started;
            });
            state.weightedFill = false;
        })
            .click(FormaUi.help("Paint output picker", "Choose a block from the palette"))
            .click(FormaUi.label("Sets"))
            .capture("sample-selection")
            .click(
                FormaUi.button(
                    "sample selected materials",
                    b -> "Mix from region".equals(b.label.get()) && b.enabled.getAsBoolean()))
            .awaitClient("Paint uses the selected 4 to 1 mix", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (workspace(screen).input.popupOpen() || !state.usesFillMix()
                    || state.fillMix.size() != 2
                    || !state.fillMix.get(0).material.registry.equals("minecraft:stone")
                    || state.fillMix.get(0).weight != 4
                    || !state.fillMix.get(1).material.registry.equals("minecraft:cobblestone")
                    || state.fillMix.get(1).weight != 1) throw new AssertionError("Wrong sampled output");
            })
            .capture("sampled-paint")
            .server("sampling leaves the selection untouched", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++)
                    helper.assertBlockPresent(z == 1 ? Blocks.cobblestone : Blocks.stone, x, 0, z);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 2000)
    public static void materialSetSavesLoadsRenamesAndDeletes(GameTestHelper helper) {
        File file = new File(
            Loader.instance()
                .getConfigDir(),
            "forma-materials.cfg");
        helper.afterTest(() -> {
            MaterialSets saved = EditorPreferences.materialSets(file);
            for (String name : new String[] { "hqarubble", "hqagravel" }) {
                if (saved.find(name) != null) saved.delete(saved.find(name));
            }
        });
        Platform platform = platform(helper, Blocks.dirt);
        ClientTarget nameField = FormaUi
            .widget("set name", widget -> widget instanceof TextField field && field.help.startsWith("Name such"));
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform)
            .client("Fill with stone and cobblestone 3:1", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                workspace(screen).selectTool(Tool.FILL);
                EditorState state = state(screen);
                EditorState.PatternMode prior = state.patternMode;
                int scale = state.clusterScale;
                long seed = state.patternSeed;
                c.afterTest(() -> {
                    state.patternMode = prior;
                    state.clusterScale = scale;
                    state.patternSeed = seed;
                });
                state.patternMode = EditorState.PatternMode.CLUSTERED;
                state.clusterScale = 11;
                state.patternSeed = 273L;
                state.fillMix.clear();
                state.fillMix.add(mix("minecraft:stone", 3));
                state.fillMix.add(mix("minecraft:cobblestone", 1));
                state.fillMixStarted = true;
                state.weightedFill = true;
            })
            .click(FormaUi.label("Add block"))
            .click(FormaUi.label("Sets"))
            .click(nameField);
        type(scenario, "hqarubble").click(FormaUi.label("Save"))
            .awaitClient("set saved to the config file", c -> {
                MaterialSets.Set set = EditorPreferences.materialSets(file)
                    .find("hqarubble");
                if (set == null || !"3:1".equals(set.ratio())
                    || !set.entries()
                        .get(0)
                        .block()
                        .equals(new BlockVariant("minecraft:stone", 0)))
                    throw new AssertionError("Saved " + set);
            })
            .capture("material-sets")
            .client("forget the mix", c -> {
                EditorState state = state((EditorScreen) c.screen());
                state.fillMix.clear();
                state.patternMode = EditorState.PatternMode.RANDOM;
                state.patternSeed = 1L;
                state.clusterScale = 2;
                state.weightedFill = false;
            })
            .click(FormaUi.label("Load"))
            .awaitClient("mix loaded into Fill", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                EditorState state = state(screen);
                if (workspace(screen).input.popupOpen() || !state.usesFillMix()
                    || state.patternMode != EditorState.PatternMode.CLUSTERED
                    || state.patternSeed != 273L
                    || state.clusterScale != 11
                    || state.fillMix.size() != 2
                    || state.fillMix.get(0).weight != 3
                    || !state.fillMix.get(1).material.registry.equals("minecraft:cobblestone")) {
                    throw new AssertionError("Mix " + state.fillMix.size() + " weighted=" + state.weightedFill);
                }
            })
            .click(FormaUi.label("Fill 25"))
            .withinTicks(200)
            .awaitServer("platform holds only the mix", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) {
                    for (int z = 0; z < PLATFORM_SIZE; z++) {
                        TestPos at = helper.absolute(x, 0, z);
                        Block block = helper.getWorld()
                            .getBlock(at.x(), at.y(), at.z());
                        if (block != Blocks.stone && block != Blocks.cobblestone) {
                            throw new AssertionError("Found " + block.getUnlocalizedName());
                        }
                    }
                }
            })
            .click(FormaUi.label("Single"))
            .client("start Paint without a mix", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                state.fillMix.clear();
                workspace(screen).selectTool(Tool.PAINT);
            })
            .click(FormaUi.help("Paint output picker", "Choose a block from the palette"))
            .click(FormaUi.label("Sets"))
            .click(FormaUi.label("Load"))
            .awaitClient("Paint reuses the saved Fill ratio", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.usesFillMix() || state.fillMix.size() != 2 || state.fillMix.get(0).weight != 3)
                    throw new AssertionError("Missing Paint mix");
            })
            .click(FormaUi.label("Gradient"))
            .click(FormaUi.label("Reverse"))
            .awaitClient("reversing moves each block with its weight", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                EditorState.MixEntry last = state.fillMix.get(1);
                if (last.weight != 3 || !last.material.block()
                    .equals(STONE.block())) throw new AssertionError("Reversed mix lost its weights");
            })
            .capture("paint-reversed")
            .click(FormaUi.label("Random"))
            .click(FormaUi.label("Single"))
            .client("sample stone bricks with the eyedropper", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                EditorState state = state(screen);
                state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
                workspace(screen).pickMaterial();
                state.material = null;
            })
            .click(FormaUi.help("output picker", "Choose a block from the palette"))
            .click(FormaUi.button("recent stone bricks", b -> b.help.endsWith("minecraft:stonebrick · 0")))
            .awaitClient("recent block is the output", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (state.material == null || !state.material.registry.equals("minecraft:stonebrick")) {
                    throw new AssertionError("Output " + state.material);
                }
            })
            .click(FormaUi.help("output picker", "Choose a block from the palette"))
            .click(FormaUi.label("Sets"))
            .click(nameField);
        for (int i = 0; i < "hqarubble".length(); i++) scenario.key(Keyboard.KEY_BACK, '\b');
        type(scenario, "hqagravel").click(FormaUi.label("Rename"))
            .awaitClient("rename waits for confirmation", c -> assertSaved(file, "hqarubble", "hqagravel"))
            .click(FormaUi.label("Confirm rename"))
            .awaitClient("renamed", c -> assertSaved(file, "hqagravel", "hqarubble"))
            .click(FormaUi.label("Delete"))
            .awaitClient("delete waits for confirmation", c -> assertSaved(file, "hqagravel", null))
            .click(FormaUi.label("Confirm delete"))
            .awaitClient("deleted", c -> assertSaved(file, null, "hqagravel"))
            .succeed();
    }

    private static EditorState.MixEntry mix(String registry, int weight) {
        EditorState.MixEntry entry = new EditorState.MixEntry(new Material(registry, registry, 0, null));
        entry.weight = weight;
        return entry;
    }

    private static void assertSaved(File file, String present, String absent) {
        MaterialSets sets = EditorPreferences.materialSets(file);
        if (present != null && sets.find(present) == null || absent != null && sets.find(absent) != null) {
            throw new AssertionError("Saved sets " + sets.sets());
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void wandMaterials(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        for (int z = 0; z < PLATFORM_SIZE; z++) {
            helper.setBlock(1, 0, z, Blocks.cobblestone);
            helper.setBlock(3, 0, z, Blocks.cobblestone);
            helper.setBlock(4, 0, z, Blocks.brick_block);
        }
        Point[] end = new Point[1];
        int[] frames = { 0 };
        lookingDownAtPlatform(helper).client("hold on stone", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            c.afterTest(LwjglInput::release);
            workspace(screen).selectTool(Tool.WAND);
            Point start = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.block(0, 2));
            end[0] = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.block(1, 2));
            LwjglInput.mouse(screen, start.x, start.y, 1, true);
        })
            .awaitClient("only touching stone", c -> {
                if (state(c.screen(EditorScreen.class)).visibleSelection()
                    .count() != 5) throw new AssertionError("Expected first strip");
            })
            .client("sample cobblestone as well", c -> LwjglInput.dragMove(c.screen(), end[0].x, end[0].y))
            .awaitClient("follow both materials but stop at bricks", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.visibleSelection()
                    .count() != 20 || state.wand.samples() != 2
                    || state.selection.count() != 0)
                    throw new AssertionError(
                        "Expected 20 blocks from two samples, got " + state.visibleSelection()
                            .count());
            })
            .awaitClient("keep both materials selected while terrain uploads", c -> {
                if (state(c.screen(EditorScreen.class)).visibleSelection()
                    .count() != 20 || ++frames[0] < 24) throw new AssertionError("Waiting for stable preview");
            })
            .capture("wand-materials")
            .client("release commits the stroke once", c -> {
                LwjglInput.mouse(c.screen(), end[0].x, end[0].y, 1, false);
                assertCount(c.screen(), 20);
                state(c.screen(EditorScreen.class)).selection.undo();
                assertCount(c.screen(), 0);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void wandDrag(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Point[] pick = new Point[2];
        selectPlatform(lookingDownAtPlatform(helper), platform).client("open Recolor", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            c.afterTest(LwjglInput::release);
            c.afterTest(() -> state(screen).wandRange = 8);
            state(screen).wandRange = 2;
            workspace(screen).selectTool(Tool.RECOLOR);
        })
            .awaitClient("preview bricks", c -> {
                var draft = state(c.screen(EditorScreen.class)).recolor;
                if (draft.active() == null) throw new AssertionError(draft.status());
                draft.set(STONE_BRICKS.block());
            })
            .click(FormaUi.label("Limit area"))
            .click(FormaUi.label("Wand"))
            .rightClick(FormaUi.block("first corner", platform.first))
            .awaitClient("one click selects nine", c -> assertCount(c.screen(), 9))
            .client("hold the other corner", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Point p = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.last);
                if (p == null) throw new AssertionError("Corner outside view");
                pick[0] = p;
                pick[1] = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.block(3, 4));
                LwjglInput.mouse(screen, p.x, p.y, 1, true);
                LwjglInput.key(screen, Keyboard.KEY_LSHIFT, '\0', true);
            })
            .awaitClient("add from original selection", c -> checkWand(c.screen(EditorScreen.class), 17))
            .client("sweep one block", c -> LwjglInput.dragMove(c.screen(), pick[1].x, pick[1].y))
            .awaitClient("stroke extends before scrolling", c -> checkWand(c.screen(EditorScreen.class), 19))
            .client("drag back over the first sample", c -> LwjglInput.dragMove(c.screen(), pick[0].x, pick[0].y))
            .awaitClient("revisiting preserves both samples", c -> checkWand(c.screen(EditorScreen.class), 19))
            .client("increase gap", c -> LwjglInput.scroll(c.screen(), pick[1].x, pick[1].y, 120))
            .awaitClient("preview larger area", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                checkWand(screen, 19);
                if (state(screen).wand.gap() != 1) throw new AssertionError("Gap did not change");
            })
            .capture("wand-drag")
            .client("intersect", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LMENU, '\0', true))
            .awaitClient("two overlapping blocks", c -> checkWand(c.screen(EditorScreen.class), 2))
            .client("subtract", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LSHIFT, '\0', false))
            .awaitClient("seven remain", c -> checkWand(c.screen(EditorScreen.class), 7))
            .client("release and undo once", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                LwjglInput.mouse(screen, pick[1].x, pick[1].y, 1, false);
                LwjglInput.key(screen, Keyboard.KEY_LMENU, '\0', false);
                EditorState state = state(screen);
                assertCount(screen, 7);
                if (state.wand != null || state.wandGap != 0
                    || state.wandRange != 2
                    || state.operation != EditorState.Operation.REPLACE)
                    throw new AssertionError("Wand settings leaked");
                transformChord(c, Keyboard.KEY_Z, 'z');
                assertCount(screen, 9);
                LwjglInput.key(screen, Keyboard.KEY_LMENU, '\0', true);
                LwjglInput.mouse(screen, pick[0].x, pick[0].y, 1, true);
            })
            .awaitClient("Alt held before press", c -> checkWand(c.screen(EditorScreen.class), 8))
            .client("release Alt", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LMENU, '\0', false))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .client("escape leaves the area and redo intact", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                LwjglInput.mouse(screen, pick[0].x, pick[0].y, 1, false);
                if (state(screen).wand != null || !state(screen).recolor.limiting())
                    throw new AssertionError("Escape should cancel just the drag");
                assertCount(screen, 9);
                transformChord(c, Keyboard.KEY_Y, 'y');
                assertCount(screen, 7);
            })
            .succeed();
    }

    private static void checkWand(EditorScreen screen, int count) {
        assertCount(screen, 9);
        EditorState state = state(screen);
        if (state.wand == null || state.visibleSelection()
            .count() != count) throw new AssertionError(
                "Wand preview has " + state.visibleSelection()
                    .count() + ", expected " + count);
        checkAreaPreview(screen, count);
    }

    @GameTest(timeoutTicks = 900)
    public static void wandMatchesAnyNonAirAcrossAGap(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Point[] pick = new Point[1];
        for (int z = 0; z < PLATFORM_SIZE; z++) {
            helper.setBlock(2, 0, z, Blocks.air);
            helper.setBlock(3, 0, z, Blocks.cobblestone);
        }
        lookingDownAtPlatform(helper).client("pick the magic wand", c -> {
            EditorScreen screen = (EditorScreen) c.screen();
            EditorState state = state(screen);
            c.afterTest(() -> {
                state.wandMatch = SelectionShapes.Match.EXACT;
                state.wandGap = 0;
                state.wandRange = 8;
                state.operation = EditorState.Operation.REPLACE;
                state.clearSelection();
            });
            workspace(screen).selectTool(Tool.WAND);
        })
            .rightClick(FormaUi.block("stone corner", platform.first))
            .awaitClient("exact match stops at the air column", c -> assertCount(c.screen(), 2 * PLATFORM_SIZE))
            .click(FormaUi.label("Non-air"))
            .click(FormaUi.label("Add"))
            .awaitClient("Wand operation button is clickable", c -> {
                if (state((EditorScreen) c.screen()).operation != EditorState.Operation.ADD)
                    throw new AssertionError("Wand mode did not change");
            })
            .click(FormaUi.label("Replace"))
            .client("bridge the air column for one pick", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                c.afterTest(LwjglInput::release);
                Point p = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.first);
                if (p == null) throw new AssertionError("Corner outside view");
                pick[0] = p;
                LwjglInput.mouse(screen, p.x, p.y, 1, true);
                LwjglInput.scroll(screen, p.x, p.y, 120);
            })
            .awaitClient("wheel changes only the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertCount(screen, 2 * PLATFORM_SIZE);
                if (state(screen).visibleSelection()
                    .count() != 4 * PLATFORM_SIZE) throw new AssertionError("Wand did not reach across air");
            })
            .capture("wand-gap")
            .client("release restores default gap", c -> {
                LwjglInput.mouse(c.screen(), pick[0].x, pick[0].y, 1, false);
                assertCount(c.screen(), 4 * PLATFORM_SIZE);
                if (state(c.screen(EditorScreen.class)).wandGap != 0) throw new AssertionError("Gap leaked");
            })
            .click(
                FormaUi.widget(
                    "wand gap input",
                    w -> w instanceof Slider slider && slider.help.startsWith("Air blocks a connection")))
            .key(Keyboard.KEY_RETURN, '\r')
            .key(Keyboard.KEY_BACK, '\0')
            .key(Keyboard.KEY_1, '1')
            .key(Keyboard.KEY_RETURN, '\0')
            .awaitClient(
                "typed a one-block gap",
                c -> {
                    if (state((EditorScreen) c.screen()).wandGap != 1)
                        throw new AssertionError("Wand gap did not change");
                })
            .rightClick(FormaUi.block("stone corner", platform.first))
            .awaitClient("non-air jumps the air column", c -> assertCount(c.screen(), 4 * PLATFORM_SIZE))
            .capture("wand")
            .client("switch to Lasso", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.POLYGON))
            .click(FormaUi.label("Intersect"))
            .awaitClient("Lasso mode is clickable", c -> {
                if (state((EditorScreen) c.screen()).operation != EditorState.Operation.INTERSECT)
                    throw new AssertionError("Lasso mode did not change");
            })
            .client("switch to Shape Select", c -> workspace((EditorScreen) c.screen()).selectTool(Tool.SHAPE_SELECT))
            .click(FormaUi.label("Subtract"))
            .awaitClient("Shape Select mode is clickable", c -> {
                if (state((EditorScreen) c.screen()).operation != EditorState.Operation.SUBTRACT)
                    throw new AssertionError("Shape Select mode did not change");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void densePolygonIsolation(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        lookingDownAtPlatform(helper).client("trace a sloped eight-point loop", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.POLYGON);
            var state = state(screen);
            state.operation = EditorState.Operation.REPLACE;
            BlockPos base = platform.center.add(new BlockPos(-55, 0, -80));
            for (BlockPos p : List.of(
                new BlockPos(25, 0, 0),
                new BlockPos(86, 0, 0),
                new BlockPos(109, 0, 41),
                new BlockPos(109, 0, 120),
                new BlockPos(79, 0, 160),
                new BlockPos(24, 0, 160),
                new BlockPos(0, 60, 112),
                new BlockPos(0, 0, 36))) state.addPolygonPoint(base.add(p), 256);
            camera(screen).frame(state.polygonBoxes(256), null);
        })
            .capture("dense-preview")
            .click(FormaUi.label("Select polygon"))
            .awaitClient(
                "large surface selected",
                c -> {
                    if (state(c.screen(EditorScreen.class)).selection.count() < 10000)
                        throw new AssertionError("Incomplete surface");
                })
            .capture("dense-committed")
            .client("undo to points", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .key(Keyboard.KEY_DELETE, '\0')
            .awaitClient(
                "Delete clears all points",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).polygon.isEmpty())
                        throw new AssertionError("Points remain");
                })
            .client(
                "select the platform",
                c -> state(c.screen(EditorScreen.class)).selection
                    .commit(new Cuboid(platform.first, platform.last), false))
            .click(FormaUi.label("Isolate"))
            .client("switch to Fill", c -> {
                armChips(c);
                state(c.screen(EditorScreen.class)).replacing = false;
            })
            .awaitClient("isolated fill ready", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!state(screen).isolated || !screen.builds()
                    .canCompareFill()) throw new AssertionError("Lost isolation or preview");
            })
            .click(FormaUi.label("Fill 25"))
            .awaitServer("isolated fill applied", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient("fill entered client history", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                if (builds.busy() || !builds.completedFill()) throw new AssertionError("Waiting for Fill result");
            })
            .client("undo isolated fill", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitServer("isolated fill undone", () -> platform.assertAll(Blocks.stone))
            .click(FormaUi.label("Show world"))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void polygonThenShapeSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("trace an intersection", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            int radius = state.solidX;
            EditorState.SolidMode previous = state.solidMode;
            c.afterTest(() -> {
                state.solidMode = previous;
                state.solidX = radius;
                state.operation = EditorState.Operation.REPLACE;
                state.clearSelection();
            });
            workspace(screen).selectTool(Tool.POLYGON);
        })
            .click(FormaUi.label("Intersect"))
            .rightClick(FormaUi.block("first point", platform.first))
            .rightClick(FormaUi.block("second point", platform.block(2, 0)))
            .rightClick(FormaUi.block("third point", platform.center))
            .rightClick(FormaUi.block("fourth point", platform.block(0, 2)))
            .awaitClient("outline still pending", c -> assertCount(c.screen(), 25))
            .capture("polygon-preview")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .awaitClient(
                "Escape backs up one point",
                c -> {
                    if (state(c.screen(EditorScreen.class)).polygon.size() != 3)
                        throw new AssertionError("Wrong points");
                })
            .rightClick(FormaUi.block("fourth point again", platform.block(0, 2)))
            .click(FormaUi.label("Keep overlap"))
            .awaitClient("keep the 3x3", c -> assertCount(c.screen(), 9))
            .client("undo polygon", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("restore the first area and editable points", c -> {
                assertCount(c.screen(), 25);
                if (state(c.screen(EditorScreen.class)).polygon.size() != 4) throw new AssertionError("Lost points");
            })
            .client("redo polygon", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("recommit polygon", c -> assertCount(c.screen(), 9))
            .client("open Shape Select", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.SHAPE_SELECT))
            .click(FormaUi.label("Sphere"))
            .click(FormaUi.label("Subtract"))
            .rightClick(FormaUi.block("center", platform.center))
            .rightClick(FormaUi.block("zero radius", platform.center))
            .awaitClient("sphere still pending", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.solidX != 0 || !platform.center.equals(state.solidCenter))
                    throw new AssertionError("Expected a single-block preview");
                assertCount(c.screen(), 9);
            })
            .resizeWindow(680, 410)
            .capture("shape-select-compact")
            .click(FormaUi.label("Subtract shape"))
            .awaitClient("removed one block from the selection", c -> assertCount(c.screen(), 8))
            .click(FormaUi.help("undo shape selection", "Undo the last selection change"))
            .awaitClient("restored overlap", c -> assertCount(c.screen(), 9))
            .resizeWindow(1920, 1080)
            .server("world untouched", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void floodAndErasePreviewMatchTheWorldEdit(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos top = platform.center.add(new BlockPos(0, 1, 0));
        helper.afterTest(
            () -> { for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) helper.setBlock(x, 1, z, Blocks.air); });
        lookingDownAtPlatform(helper).client("set up a five-block flood", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            workspace(screen).selectTool(Tool.FLOOD);
            state.floodMode = Flood.Mode.DOWNWARD;
            state.floodRadius = state.floodDepth = 1;
            state.material = STONE_BRICKS;
            c.afterTest(() -> {
                state.floodMode = Flood.Mode.RECURSIVE;
                state.floodRadius = 8;
                state.floodDepth = 5;
                state.eraseMode = Erase.Mode.REGION;
                state.eraseMatch = false;
            });
        })
            .rightClick(FormaUi.block("flood center", platform.center))
            .awaitClient("five blocks would fill", c -> assertFiveBlockPreview(c.screen()))
            .capture("flood-preview")
            .click(FormaUi.label("Fill air"))
            .awaitServer("the flood only covered the cross", () -> {
                for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) helper.assertBlockPresent(
                    Math.abs(x - 2) + Math.abs(z - 2) <= 1 ? Blocks.stonebrick : Blocks.air,
                    x,
                    1,
                    z);
            })
            .client("set erase to blocks of the new variant", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                workspace(screen).selectTool(Tool.ERASE);
                state.eraseMode = Erase.Mode.CONNECTED;
                state.eraseRadius = 2;
                state.eraseMatch = true;
            })
            .rightClick(FormaUi.block("connected erase center", top))
            .awaitClient("five blocks would erase", c -> assertFiveBlockPreview(c.screen()))
            .capture("erase-pinned")
            .escape()
            .awaitClient("Escape leaves only the hover preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.hoveringTarget() || !state.targetPreviewStatus.equals("5 blocks in preview"))
                    throw new AssertionError(state.editPin + " · " + state.targetPreviewStatus);
            })
            .capture("erase-hover")
            .awaitServer("discard kept the flood", () -> helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 2))
            .rightClick(FormaUi.block("repin connected erase", top))
            .awaitClient("erase pinned again", c -> assertFiveBlockPreview(c.screen()))
            .click(FormaUi.label("Erase connected"))
            .awaitServer("only the material from the flood was erased", () -> {
                for (int x = 1; x <= 3; x++)
                    for (int z = 1; z <= 3; z++) helper.assertBlockPresent(Blocks.air, x, 1, z);
                platform.assertAll(Blocks.stone);
            })
            .succeed();
    }

    private static void assertFiveBlockPreview(GuiScreen screen) {
        EditorState state = state((EditorScreen) screen);
        if (state.editPin == null || !state.targetPreviewStatus.equals("5 blocks in preview"))
            throw new AssertionError(state.editPin + " · " + state.targetPreviewStatus);
    }

    private static void narrowTargetInspector(ClientTest c) {
        Workspace ui = workspace(c.screen(EditorScreen.class));
        ToolPreferences.Interface defaults = ToolPreferences.Interface.DEFAULT;
        c.afterTest(() -> ui.restoreInterface(defaults));
        ui.restoreInterface(new ToolPreferences.Interface(4, 256, 7, false, false, 75, 4, true, defaults.viewport()));
    }

    @GameTest(timeoutTicks = 1500)
    public static void liquidPinAndSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos floor = platform.center;
        BlockPos base = floor.add(new BlockPos(0, 1, 0));
        BlockPos top = floor.add(new BlockPos(0, 3, 0));
        WorldServer world = helper.getWorld();
        boolean flowing = WorldEnvironment.flows(world);
        helper.afterTest(() -> {
            for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) helper.setBlock(x, 1, z, Blocks.air);
            helper.setBlock(2, 2, 2, Blocks.air);
            helper.setBlock(2, 3, 2, Blocks.air);
            if (WorldEnvironment.flows(world) != flowing) WorldEnvironment.toggleFlow(world);
        });
        if (flowing) WorldEnvironment.toggleFlow(world);
        lookingDownAtPlatform(helper).client("select only the bottom of the future fall", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            c.afterTest(() -> {
                state.surfaceMode = EditorState.SurfaceMode.FILL;
                state.surfaceLava = state.removeFlowing = false;
                state.floodRadius = 8;
                state.floodDepth = 5;
            });
            workspace(screen).selectTool(Tool.SURFACE);
            state.selection.commit(new Cuboid(base, base), false);
            state.surfaceMode = EditorState.SurfaceMode.FILL;
            state.surfaceLava = state.removeFlowing = false;
            state.floodRadius = state.floodDepth = 1;
        })
            .rightClick(FormaUi.block("basin floor", floor))
            .awaitClient("water above the floor", c -> assertFiveBlockPreview(c.screen()))
            .capture("fill-water")
            .click(FormaUi.label("Fill with water"))
            .awaitServer("pin takes precedence over selection", () -> {
                helper.assertBlockPresent(Blocks.water, 2, 1, 2);
                helper.assertBlockPresent(Blocks.water, 3, 1, 2);
            })
            .click(FormaUi.label("Drain"))
            .awaitClient("drain keeps the liquid pin without a stale fill preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!base.equals(state.editPin) || !state.targetPreviewStatus.isEmpty())
                    throw new AssertionError(state.editPin + " · " + state.targetPreviewStatus);
            })
            .capture("drain-pinned")
            .click(FormaUi.label("Drain liquid"))
            .awaitServer("connected water drained", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                helper.assertBlockPresent(Blocks.air, 3, 1, 2);
            })
            .click(FormaUi.label("Waterfall"))
            .click(FormaUi.label("Lava"))
            .client("raise the fall above the floor", c -> state(c.screen(EditorScreen.class)).editPin = top)
            .awaitClient("fall stops at the floor", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("3 blocks in preview")) throw new AssertionError(status);
            })
            .capture("lava-fall")
            .click(FormaUi.label("Pour lava"))
            .awaitServer("fall ends at the floor", () -> {
                for (int y = 1; y <= 3; y++) helper.assertBlockPresent(Blocks.lava, 2, y, 2);
                platform.assertAll(Blocks.stone);
            })
            .click(FormaUi.label("Still"))
            .click(FormaUi.label("Remove flowing blocks"))
            .client("request 150% with a narrow inspector", WorkspaceTests::narrowTargetInspector)
            .resizeWindow(1020, 615)
            .capture("still-pinned")
            .click(FormaUi.label("Use selection"))
            .awaitClient(
                "pin released",
                c -> {
                    if (state(c.screen(EditorScreen.class)).editPin != null) throw new AssertionError("Still pinned");
                })
            .capture("still-selection")
            .awaitServer("unpin was not an edit", () -> helper.assertBlockPresent(Blocks.lava, 2, 1, 2))
            .click(FormaUi.label("Remove flow"))
            .awaitServer("only the selected non-source was removed", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                helper.assertBlockPresent(Blocks.lava, 2, 2, 2);
                helper.assertBlockPresent(Blocks.lava, 2, 3, 2);
            })
            .resizeWindow(1920, 1080)
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void floodLimitsAndSeedModes(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        lookingDownAtPlatform(helper).client("preview connected air beyond the model limit", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.FLOOD);
            EditorState state = state(screen);
            c.afterTest(() -> {
                state.floodMode = Flood.Mode.RECURSIVE;
                state.floodRadius = 8;
                state.floodDepth = 5;
            });
            state.floodMode = Flood.Mode.RECURSIVE;
            state.material = STONE_BRICKS;
            state.floodRadius = state.floodDepth = Flood.MAX_RANGE;
        })
            .rightClick(FormaUi.block("floor", platform.center))
            .awaitClient("limited air preview starts above the floor", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.center.add(new BlockPos(0, 1, 0))
                    .equals(state.editPin) || !state.targetPreviewStatus.startsWith("Partial preview"))
                    throw new AssertionError(state.editPin + " · " + state.targetPreviewStatus);
            })
            .capture("partial-flood")
            .click(FormaUi.label("Matching"))
            .awaitClient("switching seed types releases the air pin", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.editPin != null || state.floodMode != Flood.Mode.MATCHING)
                    throw new AssertionError("Air pin reused");
            })
            .client("narrow the radius", c -> state(c.screen(EditorScreen.class)).floodRadius = 1)
            .rightClick(FormaUi.block("solid seed", platform.center))
            .awaitClient("matching uses the block itself", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                assertFiveBlockPreview(c.screen());
                if (!platform.center.equals(state.editPin)) throw new AssertionError(state.editPin);
            })
            .client("narrow inspector at 150%", WorkspaceTests::narrowTargetInspector)
            .capture("matching-flood")
            .escape()
            .awaitClient(
                "release the match",
                c -> {
                    if (state(c.screen(EditorScreen.class)).editPin != null) throw new AssertionError("Still pinned");
                })
            .awaitServer("no flood was applied", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                platform.assertAll(Blocks.stone);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void eraseColumnExcludesPinLayer(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos top = platform.center.add(new BlockPos(0, 1, 0));
        helper.afterTest(() -> helper.setBlock(2, 1, 2, Blocks.air));
        helper.setBlock(2, 1, 2, Blocks.gold_block);
        lookingDownAtPlatform(helper).client("use a three-wide column", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.ERASE);
            EditorState state = state(screen);
            c.afterTest(() -> {
                state.eraseMode = Erase.Mode.REGION;
                state.eraseRadius = 4;
                state.eraseHeight = 8;
            });
            state.eraseMode = Erase.Mode.BELOW;
            state.eraseRadius = state.eraseHeight = 1;
            state.eraseMatch = false;
        })
            .rightClick(FormaUi.block("gold cap", top))
            .awaitClient("square below the pin", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!top.equals(state.editPin) || !"9 blocks in preview".equals(state.targetPreviewStatus))
                    throw new AssertionError(state.editPin + " · " + state.targetPreviewStatus);
            })
            .client("request 150% with a narrow inspector", WorkspaceTests::narrowTargetInspector)
            .resizeWindow(1020, 615)
            .awaitClient("scaled compact workspace", c -> {
                Workspace ui = workspace(c.screen(EditorScreen.class));
                if (ui.input.screen().width != 1020 || ui.input.screen().height != 615)
                    throw new AssertionError("Waiting for compact layout");
            })
            .capture("column-compact")
            .click(FormaUi.label("Unpin"))
            .awaitClient(
                "cancel the column",
                c -> {
                    if (state(c.screen(EditorScreen.class)).editPin != null) throw new AssertionError("Still pinned");
                })
            .awaitServer("no change", () -> platform.assertAll(Blocks.stone))
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("Above"))
            .client("pin the base below the cap", c -> state(c.screen(EditorScreen.class)).editPin = platform.center)
            .awaitClient("only the cap above", c -> {
                String status = state(c.screen(EditorScreen.class)).targetPreviewStatus;
                if (!status.equals("1 block in preview")) throw new AssertionError(status);
            })
            .click(FormaUi.label("Erase above"))
            .awaitServer("the base survives", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                platform.assertAll(Blocks.stone);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void intersectThenKeepMasked(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(2, 0, 2, Blocks.air);
        selectPlatform(lookingDownAtPlatform(helper), platform).client("reset operation and mask later", c -> {
            EditorState state = state((EditorScreen) c.screen());
            c.afterTest(() -> {
                state.operation = EditorState.Operation.REPLACE;
                state.globalMask.clear();
                state.clearSelection();
            });
        })
            .click(FormaUi.label("Intersect"))
            .rightClick(FormaUi.block("inner corner", pos(helper.absolute(1, 0, 1))))
            .rightClick(FormaUi.block("opposite inner corner", pos(helper.absolute(3, 0, 3))))
            .awaitClient("intersect keeps the inner 3x3", c -> assertCount(c.screen(), 9))
            .client("mask only solid blocks", c -> state((EditorScreen) c.screen()).globalMask.solid = true)
            .click(
                FormaUi.button("Select menu", button -> "Select".equals(button.label.get()) && button.help.isEmpty()))
            .click(FormaUi.label("Modify selection…"))
            .click(FormaUi.label("Keep masked"))
            .awaitClient("keep masked drops the air block", c -> {
                assertCount(c.screen(), 8);
                BlockPos hole = pos(helper.absolute(2, 0, 2));
                if (state((EditorScreen) c.screen()).selection.allows(hole.x, hole.y, hole.z))
                    throw new AssertionError("Air block still selected");
            })
            .server("world untouched", () -> helper.assertBlockPresent(Blocks.stone, 1, 0, 1))
            .succeed();
    }

    private static void assertCount(Object screen, long expected) {
        long count = state((EditorScreen) screen).selection.count();
        if (count != expected) throw new AssertionError("Selected " + count + " blocks, expected " + expected);
    }

    private static BlockPos pos(TestPos pos) {
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }

    @GameTest(timeoutTicks = 1500)
    public static void gradientFillUsesPinsPickedInTheWorld(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        OutputPattern[] captured = new OutputPattern[1];
        ClientScenario scenario = selectPlatform(lookingDownAtPlatform(helper), platform)
            .click(FormaUi.member("rail.search", Workspace::toolFilter));
        type(scenario, "fill").click(FormaUi.catalogRow(Tool.FILL))
            .awaitClient("Fill active", c -> assertTool(c.screen(), Tool.FILL))
            .client("choose a two-row mix", c -> {
                EditorState state = state((EditorScreen) c.screen());
                EditorState.PatternMode priorMode = state.patternMode;
                BlockPos priorFrom = state.gradientFrom, priorTo = state.gradientTo;
                boolean priorWeighted = state.weightedFill, priorStarted = state.fillMixStarted;
                List<EditorState.MixEntry> priorMix = List.copyOf(state.fillMix);
                c.afterTest(() -> {
                    state.globalMask.clear();
                    state.patternMode = priorMode;
                    state.gradientFrom = priorFrom;
                    state.gradientTo = priorTo;
                    state.weightedFill = priorWeighted;
                    state.fillMixStarted = priorStarted;
                    state.fillMix.clear();
                    state.fillMix.addAll(priorMix);
                });
                state.fillMix.clear();
                // The palette picker is a precondition here; the rows go straight into the mix.
                state.fillMix.add(new EditorState.MixEntry(new Material("White wool", "minecraft:wool", 0, null)));
                state.fillMix.add(new EditorState.MixEntry(new Material("Red wool", "minecraft:wool", 14, null)));
                state.fillMixStarted = true;
                state.weightedFill = true;
            })
            .click(FormaUi.label("Shade"))
            .capture("shade")
            .server("build a recess", () -> {
                helper.setBlock(1, 1, 1, Blocks.stonebrick);
                helper.setBlock(3, 1, 1, Blocks.stonebrick);
            })
            .awaitClient("both pillars are visible", c -> {
                for (int x : new int[] { 1, 3 }) {
                    var at = platform.at(x, 1);
                    if (Minecraft.getMinecraft().theWorld.getBlock(at.x, at.y, at.z) != Blocks.stonebrick)
                        throw new AssertionError("Waiting for stone bricks");
                }
            })
            .click(FormaUi.label("Occlusion"))
            .capture("occlusion")
            .click(FormaUi.label("Fill 25"))
            .awaitServer("recess darkens while open ground stays light", () -> {
                for (int z : new int[] { 1, 3 }) {
                    helper.assertBlockPresent(Blocks.wool, 2, 0, z);
                    TestPos at = helper.absolute(2, 0, z);
                    helper.assertEquals(
                        z == 1 ? 14 : 0,
                        helper.getWorld()
                            .getBlockMetadata(at.x(), at.y(), at.z()),
                        "occlusion at " + z);
                }
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo shading", () -> helper.assertBlockPresent(Blocks.stone, 2, 0, 1))
            .click(FormaUi.label("Show result"))
            .server("clear pillars", () -> {
                helper.setBlock(1, 1, 1, Blocks.air);
                helper.setBlock(3, 1, 1, Blocks.air);
            })
            .click(FormaUi.label("Gradient"))
            .awaitClient("pins default to the selection's long side", c -> {
                EditorState state = state((EditorScreen) c.screen());
                BlockPos from = new BlockPos(platform.first.x, platform.first.y, platform.center.z);
                BlockPos to = new BlockPos(platform.last.x, platform.first.y, platform.center.z);
                if (!from.equals(state.gradientFrom) || !to.equals(state.gradientTo)) {
                    throw new AssertionError("Pins " + state.gradientFrom + " → " + state.gradientTo);
                }
            })
            .click(
                FormaUi.button(
                    "gradient end pin",
                    b -> b.label.get()
                        .startsWith("End")))
            .awaitClient(
                "end pin is armed",
                c -> {
                    if (state((EditorScreen) c.screen()).gradientPicking != 2) throw new AssertionError("Not picking");
                })
            .rightClick(FormaUi.block("platform center", platform.center))
            .awaitClient("end pin moved to the clicked block", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (!platform.center.equals(state.gradientTo) || state.gradientPicking != 0) {
                    throw new AssertionError("End pin " + state.gradientTo + ", picking " + state.gradientPicking);
                }
                if (!state.selection.disjointSnapshot()
                    .get(0).max.equals(platform.last)) throw new AssertionError("The pin click changed the selection");
                captured[0] = state.outputPattern();
            })
            .capture("gradient-pattern")
            .client("show distinct end grain and bark", c -> {
                EditorState state = state((EditorScreen) c.screen());
                state.fillMix.get(0).material = new Material("Birch log", "minecraft:log", 2, null);
                state.globalMask.blocks.add(new EditorState.MatchEntry(STONE));
            })
            .click(FormaUi.widget("open mask", w -> "Expand Mask".equals(w.tooltip(0, 0))))
            .capture("pattern-blocks")
            .click(FormaUi.label("Reserve selection"))
            .awaitClient("one protected box", c -> {
                if (state(c.screen(EditorScreen.class)).globalMask.reservedCount() != 1)
                    throw new AssertionError("Expected a reserved volume");
            })
            .capture("reserved-volume")
            .click(FormaUi.label("Clear reserved"))
            .scroll(FormaUi.label("Reserve selection"), -120)
            .click(FormaUi.label("Any slope"))
            .capture("terrain-mask")
            .client("restore the sampled wool mix", c -> {
                EditorState state = state((EditorScreen) c.screen());
                state.fillMix.get(0).material = new Material("White wool", "minecraft:wool", 0, null);
                state.globalMask.clear();
            })
            .click(FormaUi.label("Fill 25"))
            .withinTicks(200)
            .awaitServer("the platform holds the previewed pattern", () -> {
                OutputPattern pattern = captured[0];
                int reds = 0;
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
                    TestPos pos = helper.absolute(x, 0, z);
                    int expected = pattern.entries()
                        .get(pattern.index(new BlockPos(pos.x(), pos.y(), pos.z())))
                        .material()
                        .block()
                        .metadata();
                    helper.assertBlockPresent(Blocks.wool, x, 0, z);
                    int metadata = helper.getWorld()
                        .getBlockMetadata(pos.x(), pos.y(), pos.z());
                    helper.assertEquals(expected, metadata, "wool at " + x + ", " + z);
                    if (metadata == 14) reds++;
                }
                helper.assertTrue(reds > 0 && reds < PLATFORM_SIZE * PLATFORM_SIZE, "red cells " + reds);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void measurePinsWithoutEditing(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        List<BlockPos> threePins = List.of(platform.first, platform.last, platform.center);
        lookingDownAtPlatform(helper).client("open Inspect", c -> {
            EditorScreen screen = (EditorScreen) c.screen();
            EditorState state = state(screen);
            boolean snap = state.guides.snap;
            state.guides.snap = false;
            c.afterTest(() -> {
                state.guides.snap = snap;
                state.measuring = false;
                state.clearMeasurePins();
            });
            workspace(screen).selectTool(Tool.INSPECT);
        })
            .rightClick(FormaUi.block("inspect stone", platform.first))
            .awaitClient("Inspect pinned the clicked block", c -> {
                if (!platform.first.equals(state(c.screen(EditorScreen.class)).editPin))
                    throw new AssertionError("Expected a pinned stone block");
            })
            .capture("inspect-pinned")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .awaitClient("Escape unpinned without leaving Inspect", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.INSPECT || state.editPin != null)
                    throw new AssertionError("Inspect still pinned or tool changed");
            })
            .click(FormaUi.help("Measure mode", "Right-click to place pins"))
            .rightClick(FormaUi.block("first pin", platform.first))
            .rightClick(FormaUi.block("second pin", platform.last))
            .rightClick(FormaUi.block("third pin", platform.center))
            .awaitClient("three pins measure between block centers", c -> {
                EditorState state = state((EditorScreen) c.screen());
                double total = Math.sqrt(32) + Math.sqrt(8);
                if (!state.measurePins.equals(threePins) || state.measureFocus != 2
                    || Math.abs(Measure.length(state.measurePins) - total) > 1e-9) {
                    throw new AssertionError("Pins " + state.measurePins + " focus " + state.measureFocus);
                }
            })
            .capture("measured")
            .rightClick(FormaUi.block("refocus first pin", platform.first))
            .click(FormaUi.label("Guides"))
            .click(FormaUi.label("Snap to edges"))
            .rightClick(FormaUi.block("refocus third pin", platform.center))
            .awaitClient("snapping keeps the pin on stone", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.center.equals(state.focusedPin()) || !state.guides.snap)
                    throw new AssertionError("Unexpected pin " + state.focusedPin());
            })
            .resizeWindow(680, 410)
            .capture("measured-compact")
            .key(Keyboard.KEY_DELETE, '\0')
            .awaitClient("Delete removed the focused pin", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (!state.measurePins.equals(threePins.subList(0, 2)) || state.measureFocus != 1) {
                    throw new AssertionError("Pins " + state.measurePins + " focus " + state.measureFocus);
                }
            })
            .click(FormaUi.label("Remove pin 2"))
            .awaitClient("only the first pin remains", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.measurePins.equals(List.of(platform.first)) || state.measureFocus != 0)
                    throw new AssertionError("Expected the first pin to remain focused");
            })
            .click(FormaUi.label("Clear pins"))
            .awaitClient("clear resets the measurement", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.measurePins.isEmpty() || state.measureFocus != -1 || !state.measuring)
                    throw new AssertionError("Expected Measure without pins");
            })
            .resizeWindow(1920, 1080)
            .server("world untouched", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void cleanupPinnedCube(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        WorldServer world = helper.getWorld();
        BlockPos at = platform.at(0, 0);
        EntityItem inside = new EntityItem(world, at.x + 1.5, at.y + 0.5, at.z + 1.5, new ItemStack(Blocks.gold_block));
        EntityItem outside = new EntityItem(world, at.x + 3.5, at.y + 0.5, at.z + 3.5, new ItemStack(Blocks.dirt));
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(at.x, at.y, at.z, at.x + 5, at.y + 2, at.z + 5);
        helper.afterTest(() -> {
            for (Object candidate : world.getEntitiesWithinAABB(EntityItem.class, box)) {
                EntityItem item = (EntityItem) candidate;
                if (item.getUniqueID()
                    .equals(inside.getUniqueID())
                    || item.getUniqueID()
                        .equals(outside.getUniqueID()))
                    item.setDead();
            }
        });
        for (EntityItem item : List.of(inside, outside)) {
            item.motionX = item.motionY = item.motionZ = 0;
            item.delayBeforeCanPickup = 1000;
            helper.assertTrue(world.spawnEntityInWorld(item), "spawn test drop");
        }
        lookingDownAtPlatform(helper).client("empty selection", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            boolean mode = state.cleanupRadiusMode;
            int radius = state.cleanupRadius;
            c.afterTest(() -> {
                state.cleanupRadiusMode = mode;
                state.cleanupRadius = radius;
                state.editPin = null;
            });
            workspace(screen).selectTool(Tool.CLEANUP);
            state.cleanupRadiusMode = false;
            state.cleanupRadius = 1;
        })
            .resizeWindow(920, 680)
            .awaitClient("selection mode", c -> FormaUi.assertSelected(c.mainWindow(), "Selection"))
            .capture("cleanup-selection")
            .click(FormaUi.label("Radius"))
            .awaitClient("camera center", c -> FormaUi.assertSelected(c.mainWindow(), "Radius"))
            .capture("cleanup-camera")
            .client("pin at the corner", c -> state(c.screen(EditorScreen.class)).editPin = at)
            .capture("cleanup-pin")
            .click(FormaUi.label("Remove entities…"))
            .capture("cleanup-review")
            .server("review keeps both drops", () -> {
                helper.assertTrue(!inside.isDead && !outside.isDead, "drops intact");
                helper.assertTrue(
                    world.getEntityByID(inside.getEntityId()) == inside && inside.addedToChunk,
                    "loaded drop " + inside);
                helper.assertTrue(
                    inside.posX >= at.x + 1 && inside.posX < at.x + 2
                        && inside.posZ >= at.z + 1
                        && inside.posZ < at.z + 2
                        && inside.posY >= at.y
                        && inside.posY < at.y + 1,
                    "drop at cube corner " + inside);
            })
            .click(FormaUi.label("Confirm"))
            .awaitClient("cleanup provides undo", c -> {
                var builds = c.screen(EditorScreen.class)
                    .builds();
                if (!builds.canRecoverResult()) throw new AssertionError(builds.status());
            })
            .awaitServer(
                "cube includes the diagonal but excludes the far drop",
                () -> helper.assertTrue(inside.isDead && !outside.isDead, "inner " + inside + ", outer " + outside))
            .click(FormaUi.button("Undo toast", b -> b.primary && "Undo".equals(b.label.get())))
            .awaitServer("undo restores the removed drop", () -> {
                for (Object candidate : world.getEntitiesWithinAABB(EntityItem.class, box)) {
                    EntityItem item = (EntityItem) candidate;
                    if (!item.isDead && item.getUniqueID()
                        .equals(inside.getUniqueID()) && !outside.isDead) return;
                }
                throw new AssertionError("Missing original drop");
            })
            .resizeWindow(1920, 1080)
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void biomeTargetsAndRegeneration(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.gold_block);
        helper.setBlock(2, 0, 0, Blocks.cobblestone);
        lookingDownAtPlatform(helper).client("select three columns and exclude cobblestone", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            var target = state.biomeTarget;
            boolean regenerate = state.regenerate;
            c.afterTest(() -> {
                state.globalMask.clear();
                state.biomeTarget = target;
                state.regenerate = regenerate;
            });
            workspace(screen).selectTool(Tool.BIOME);
            state.regenerate = false;
            state.globalMask.blocks.add(new EditorState.MatchEntry(COBBLESTONE));
            state.globalMask.except = true;
            state.selection.commit(new Cuboid(platform.first, platform.block(2, 0)), false);
        })
            .click(FormaUi.label("Formula"))
            .awaitClient("formula target", c -> FormaUi.assertSelected(c.mainWindow(), "Formula"))
            .capture("biome-formula")
            .click(FormaUi.label("Column"))
            .capture("biome-no-column")
            .click(FormaUi.label("Regenerate"))
            .capture("regenerate")
            .click(FormaUi.label("Regenerate terrain"))
            .awaitServer("only the selection regenerates", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
                    if (x == 2 && z == 0) {
                        helper.assertBlockPresent(Blocks.cobblestone, x, 0, z);
                        continue;
                    }
                    TestPos at = helper.absolute(x, 0, z);
                    boolean gold = helper.getWorld()
                        .getBlock(at.x(), at.y(), at.z()) == Blocks.gold_block;
                    helper.assertEquals(x >= 2 || z != 0, gold, "gold at " + x + ", " + z);
                }
            })
            .click(FormaUi.button("Undo toast", b -> b.primary && "Undo".equals(b.label.get())))
            .awaitServer("undo restores selected gold", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
                    helper.assertBlockPresent(x == 2 && z == 0 ? Blocks.cobblestone : Blocks.gold_block, x, 0, z);
                }
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void reviewLightLevel(GameTestHelper helper) {
        BlockPos at = platform(helper, Blocks.stone).first;
        WorldServer world = helper.getWorld();
        int before = world.getSavedLightValue(EnumSkyBlock.Block, at.x, at.y, at.z);
        int level = before == 11 ? 9 : 11;
        helper.afterTest(() -> world.setLightValue(EnumSkyBlock.Block, at.x, at.y, at.z, before));
        lookingDownAtPlatform(helper).client("select one block", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            var mode = state.lightMode;
            var channel = state.lightChannel;
            int value = state.lightLevel;
            c.afterTest(() -> {
                state.lightMode = mode;
                state.lightChannel = channel;
                state.lightLevel = value;
            });
            workspace(screen).selectTool(Tool.LIGHTING);
            state.selection.commit(new Cuboid(at, at), false);
            state.lightLevel = level;
        })
            .resizeWindow(900, 560)
            .click(FormaUi.label("Clear"))
            .click(FormaUi.label("Block"))
            .capture("light-clear")
            .click(FormaUi.label("Set"))
            .capture("light-set")
            .click(FormaUi.label("Set block light to " + level))
            .capture("light-review")
            .click(FormaUi.label("Cancel"))
            .server(
                "cancel preserves light",
                () -> helper.assertEquals(
                    before,
                    world.getSavedLightValue(EnumSkyBlock.Block, at.x, at.y, at.z),
                    "block light"))
            .click(FormaUi.label("Set block light to " + level))
            .click(FormaUi.label("Confirm"))
            .awaitServer(
                "confirmed level",
                () -> helper
                    .assertEquals(level, world.getSavedLightValue(EnumSkyBlock.Block, at.x, at.y, at.z), "block light"))
            .resizeWindow(1920, 1080)
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void plantAboveGrass(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.grass);
        BlockPos at = platform.first.add(new BlockPos(0, 1, 0));
        helper.afterTest(() -> helper.setBlock(0, 1, 0, Blocks.air));
        lookingDownAtPlatform(helper).client("select air above grass", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            int density = state.vegetationDensity;
            var plant = state.vegetation;
            boolean scatter = state.scatter;
            c.afterTest(() -> {
                state.vegetation = plant;
                state.vegetationDensity = density;
                state.scatter = scatter;
            });
            workspace(screen).selectTool(Tool.VEGETATION);
            state.selection.commit(new Cuboid(at, at), false);
            state.vegetationDensity = 100;
        })
            .click(FormaUi.label("Plants"))
            .click(FormaUi.label("Grass"))
            .awaitClient("grass selected", c -> FormaUi.assertSelected(c.mainWindow(), "Grass"))
            .awaitClient("grass appears above soil", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .containsKey(at)) throw new AssertionError("Expected a grass preview");
            })
            .client("lower plant density", c -> state(c.screen(EditorScreen.class)).vegetationDensity = 0)
            .awaitClient("the grass preview disappears at zero density", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .isEmpty()) throw new AssertionError("Expected an empty grass preview");
            })
            .client("restore plant density", c -> state(c.screen(EditorScreen.class)).vegetationDensity = 100)
            .awaitClient("the grass preview returns", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .containsKey(at)) throw new AssertionError("Expected the restored grass preview");
            })
            .server("replace the soil with stone", () -> helper.setBlock(0, 0, 0, Blocks.stone))
            .awaitClient("the new soil updates the preview", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .isEmpty()) throw new AssertionError("Stone should not support a grass preview");
            })
            .server("restore grass soil", () -> helper.setBlock(0, 0, 0, Blocks.grass))
            .awaitClient("the restored soil supports the preview", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .containsKey(at)) throw new AssertionError("Expected grass after restoring the soil");
            })
            .capture("plant-grass")
            .click(FormaUi.label("Plant grass"))
            .awaitServer("planted in selected air", () -> helper.assertBlockPresent(Blocks.tallgrass, 0, 1, 0))
            .click(FormaUi.button("Undo toast", b -> b.primary && "Undo".equals(b.label.get())))
            .awaitServer("undo restores the air", () -> helper.assertBlockPresent(Blocks.air, 0, 1, 0))
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void scatterSchematicsPlacesWhatItPreviews(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.afterTest(() -> {
            for (int x = 0; x < PLATFORM_SIZE; x++)
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, 1, z, Blocks.air);
        });
        BlockClipboard gold = new BlockClipboard(
            new BlockPos(0, 0, 0),
            List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), new BlockVariant("minecraft:gold_block", 0))));
        Map<BlockPos, BlockVariant> previewed = new HashMap<>();
        BlockClipboard diamond = new BlockClipboard(
            new BlockPos(0, 0, 0),
            List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), new BlockVariant("minecraft:diamond_block", 0))));
        lookingDownAtPlatform(helper).client("scatter gold over the air above the platform", c -> {
            EditorScreen screen = (EditorScreen) c.screen();
            EditorState state = state(screen);
            var prior = screen.builds()
                .clipboard();
            long seed = state.vegetationSeed;
            state.vegetationSeed = 42;
            screen.builds()
                .loadClipboard(diamond);
            c.afterTest(() -> {
                screen.builds()
                    .loadClipboard(prior);
                state.vegetationSeed = seed;
                state.scatter = false;
                state.scatterSources.clear();
                state.scatterClipboard = true;
                state.scatterSpacing = 8;
                state.vegetationDensity = 10;
            });
            workspace(screen).selectTool(Tool.VEGETATION);
            state.selection.commit(
                new Cuboid(platform.first.add(new BlockPos(0, 1, 0)), platform.last.add(new BlockPos(0, 1, 0))),
                false);
            state.scatterSources.add(new EditorState.ScatterSource("gold", gold));
            state.scatterClipboard = false;
            state.scatterSpacing = 2;
            state.vegetationDensity = 100;
        })
            .awaitClient("plant mode", c -> FormaUi.assertSelected(c.mainWindow(), "Plants"))
            .capture("vegetation")
            .click(FormaUi.label("Scatter"))
            .click(FormaUi.label("Pin clipboard"))
            .awaitClient("preview shows several copies", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (!state.scatter || state.scatterCopies < 2) {
                    throw new AssertionError("Scatter " + state.scatter + ", previewed copies " + state.scatterCopies);
                }
                var cells = c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview();
                if (cells.size() != state.scatterCopies || new java.util.HashSet<>(cells.values()).size() != 2)
                    throw new AssertionError("Expected both variations: " + cells);
                previewed.putAll(cells);
            })
            .capture("scatter")
            .client("lower scatter density", c -> state(c.screen(EditorScreen.class)).vegetationDensity = 0)
            .awaitClient("density changes the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).scatterScanning || !screen.viewport()
                    .vegetationPreview()
                    .isEmpty()) throw new AssertionError("Expected an empty preview at zero density");
            })
            .client("restore scatter density", c -> state(c.screen(EditorScreen.class)).vegetationDensity = 100)
            .awaitClient("the settings restore the same layout", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview()
                    .equals(previewed)) throw new AssertionError("Restored density changed the layout");
            })
            .click(FormaUi.label("Scatter schematics"))
            .withinTicks(200)
            .awaitServer("both variations match the ghost", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
                    var expected = previewed.get(Platform.pos(helper.absolute(x, 1, z)));
                    helper.assertBlockPresent(
                        expected == null ? Blocks.air
                            : expected.registry()
                                .equals("minecraft:gold_block") ? Blocks.gold_block : Blocks.diamond_block,
                        x,
                        1,
                        z);
                }
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("both sources undo together", () -> {
                for (int x = 0; x < PLATFORM_SIZE; x++)
                    for (int z = 0; z < PLATFORM_SIZE; z++) helper.assertBlockPresent(Blocks.air, x, 1, z);
            })
            .awaitClient("the same distribution returns", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).vegetationSeed != 42 || !screen.viewport()
                    .vegetationPreview()
                    .equals(previewed)) throw new AssertionError("Scatter changed after undo");
            })
            .server("remove the ground beneath a previewed copy", () -> {
                BlockPos copy = previewed.keySet()
                    .iterator()
                    .next();
                helper.getWorld()
                    .setBlockToAir(copy.x, copy.y - 1, copy.z);
            })
            .awaitClient("terrain edits update the preview without a settings change", c -> {
                BlockPos copy = previewed.keySet()
                    .iterator()
                    .next();
                var cells = c.screen(EditorScreen.class)
                    .viewport()
                    .vegetationPreview();
                if (cells.isEmpty() || cells.containsKey(copy))
                    throw new AssertionError("Preview still uses the removed support");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void hollowInteriorHonorsMaskAndUndoesBothFills(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Cuboid region = new Cuboid(platform.at(1, 1), Platform.pos(helper.absolute(3, 4, 3)));
        helper.afterTest(
            () -> {
                for (BlockPos pos : region) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        for (int x = 1; x <= 3; x++)
            for (int y = 1; y <= 4; y++) for (int z = 1; z <= 3; z++) helper.setBlock(x, y, z, Blocks.stone);
        helper.setBlock(2, 2, 2, Blocks.chest);
        lookingDownAtPlatform(helper).client("mask off the upper interior block", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            boolean air = state.hollowWithAir;
            int thickness = state.shellThickness;
            Material material = state.material;
            Integer maxY = state.globalMask.maxY;
            c.afterTest(() -> {
                state.clearSelection();
                state.hollowWithAir = air;
                state.shellThickness = thickness;
                state.material = material;
                state.globalMask.maxY = maxY;
            });
            state.selection.commit(region, false);
            workspace(screen).selectTool(Tool.HOLLOW);
            state.shellThickness = 1;
            state.hollowWithAir = true;
            state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
            state.globalMask.maxY = region.min.y + 1;
        })
            .client("hold Control for exact shell thickness", c -> {
                c.afterTest(LwjglInput::release);
                LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', true);
            })
            .click(FormaUi.widget("shell thickness", w -> w instanceof Slider s && s.help.startsWith("Keep this many")))
            .client("release Control", c -> LwjglInput.key(c.screen(), Keyboard.KEY_LCONTROL, '\0', false))
            .key(Keyboard.KEY_2, '2')
            .awaitClient("draft leaves the shell unchanged", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!workspace(screen).editingText() || state(screen).shellThickness != 1)
                    throw new AssertionError("Expected a pending thickness");
            })
            .capture("hollow-draft")
            .key(Keyboard.KEY_ESCAPE, '\0')
            .capture("hollow-air")
            .click(FormaUi.label("Clear interior"))
            .awaitServer("only the unmasked chest is cleared", () -> assertHollow(helper, Blocks.air, Blocks.stone))
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo restores the chest", () -> assertHollow(helper, Blocks.chest, Blocks.stone))
            .client("remove the height mask", c -> state(c.screen(EditorScreen.class)).globalMask.maxY = null)
            .resizeWindow(850, 513)
            .click(FormaUi.label("Block"))
            .capture("hollow-material")
            .click(FormaUi.label("Fill interior"))
            .awaitServer(
                "both interior blocks are replaced",
                () -> assertHollow(helper, Blocks.stonebrick, Blocks.stonebrick))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Undo"))
            .awaitServer("undo restores both interior blocks", () -> assertHollow(helper, Blocks.chest, Blocks.stone))
            .resizeWindow(1920, 1080)
            .succeed();
    }

    private static void assertHollow(GameTestHelper helper, Block lower, Block upper) {
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++) for (int z = 1; z <= 3; z++) {
            boolean center = x == 2 && z == 2;
            helper.assertBlockPresent(center && y == 2 ? lower : center && y == 3 ? upper : Blocks.stone, x, y, z);
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void pinnedShapeCanBeCancelledPlacedAndUndone(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.afterTest(() -> {
            for (int x = 1; x <= 3; x++)
                for (int y = 1; y <= 3; y++) for (int z = 1; z <= 3; z++) helper.setBlock(x, y, z, Blocks.air);
        });
        lookingDownAtPlatform(helper).client("prepare a three-block cube", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Shape original = state.shape;
            Material material = state.material;
            boolean path = state.pathMode;
            c.afterTest(() -> {
                state.clearShape();
                state.shape = original;
                state.material = material;
                state.pathMode = path;
            });
            workspace(screen).selectTool(Tool.SHAPE);
            state.clearShape();
            state.pathMode = false;
            state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 3, 3, 3);
            state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
        })
            .rightClick(FormaUi.block("anchor", platform.center))
            .awaitClient("cube pinned above the platform", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.at(2, 2)
                    .equals(state.shapePin) || state.affected != 27)
                    throw new AssertionError("Expected 27 preview blocks at the anchor");
            })
            .capture("shape-pinned")
            .click(FormaUi.label("Unpin"))
            .awaitClient(
                "pin cleared",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned()) throw new AssertionError("Still pinned");
                })
            .server("unpin leaves the world alone", () -> assertCube(helper, Blocks.air))
            .rightClick(FormaUi.block("anchor", platform.center))
            .click(FormaUi.label("Place shape"))
            .awaitServer("cube placed", () -> assertCube(helper, Blocks.stonebrick))
            .awaitClient(
                "placement releases the pin",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned()) throw new AssertionError("Still pinned");
                })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo clears the cube", () -> assertCube(helper, Blocks.air))
            .awaitClient("undo restores the editable cube", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (!platform.at(2, 2)
                    .equals(state.shapePin) || state.revisingShape || state.affected != 27)
                    throw new AssertionError("Waiting for pinned cube");
            })
            .succeed();
    }

    private static void assertCube(GameTestHelper helper, Block expected) {
        for (int x = 1; x <= 3; x++)
            for (int y = 1; y <= 3; y++) for (int z = 1; z <= 3; z++) helper.assertBlockPresent(expected, x, y, z);
    }

    @GameTest(timeoutTicks = 900)
    public static void windowWallPlacement(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        ClientScenario scenario = startFacade(helper, platform);
        type(scenario, "window").key(Keyboard.KEY_RETURN, '\r')
            .client("fit two windows", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.shape.type() != Shape.Type.WINDOW_WALL) throw new AssertionError("Expected window wall");
                state.shape = new Shape(Shape.Type.WINDOW_WALL, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 5, 4, 1, 2);
            })
            .rightClick(FormaUi.block("anchor", platform.center))
            .awaitClient("preview excludes openings", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!platform.at(2, 2)
                    .equals(state.shapePin) || state.affected != 16)
                    throw new AssertionError("Expected 16 preview blocks");
                camera(screen).lookAlong(-28, 20);
                camera(screen).frame(List.of(state.shape.bounds(state.shapePin)), null);
            })
            .capture("window-wall")
            .click(FormaUi.label("Place shape"))
            .awaitServer("two windows with a shared pier", () -> {
                for (int x = 0; x < 5; x++) for (int y = 1; y <= 4; y++) helper
                    .assertBlockPresent(x % 2 == 1 && (y == 2 || y == 3) ? Blocks.air : Blocks.stonebrick, x, y, 2);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer(
                "undo clears the wall",
                () -> {
                    for (int x = 0; x < 5; x++)
                        for (int y = 1; y <= 4; y++) helper.assertBlockPresent(Blocks.air, x, y, 2);
                })
            .succeed();
    }

    private static ClientScenario startFacade(GameTestHelper helper, Platform platform) {
        helper.afterTest(() -> {
            for (int x = 0; x < 5; x++)
                for (int z = 0; z < 5; z++) for (int y = 1; y <= 4; y++) helper.setBlock(x, y, z, Blocks.air);
        });
        return lookingDownAtPlatform(helper).client("prepare shape material", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Shape original = state.shape;
            boolean separate = state.separateShapeXZ;
            Material material = state.material;
            boolean path = state.pathMode;
            c.afterTest(() -> {
                state.clearShape();
                state.shape = original;
                state.separateShapeXZ = separate;
                state.material = material;
                state.pathMode = path;
            });
            state.clearShape();
            state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 3, 3, 3);
            state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
            workspace(screen).pickMaterial();
        })
            .click(FormaUi.help("All Tools", "Open All Tools"));
    }

    @GameTest(timeoutTicks = 900)
    public static void roofPlacement(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        ClientScenario scenario = startFacade(helper, platform);
        type(scenario, "roof").key(Keyboard.KEY_RETURN, '\r')
            .client("fit roof to platform", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Shape roof = state.shape;
                if (roof.type() != Shape.Type.GABLE || roof.fill() != Shape.Fill.HOLLOW)
                    throw new AssertionError("Expected a hollow gable");
                state.shape = new Shape(roof.type(), roof.fill(), roof.anchor(), 5, 3, 5);
            })
            .rightClick(FormaUi.block("anchor", platform.center))
            .awaitClient("one preview block per column", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!platform.at(2, 2)
                    .equals(state.shapePin) || state.affected != 25)
                    throw new AssertionError("Expected 25 preview blocks");
                camera(screen).lookAlong(-28, 20);
                camera(screen).frame(List.of(state.shape.bounds(state.shapePin)), null);
            })
            .capture("gable-preview")
            .server("preview leaves the world alone", () -> assertRoof(helper, Blocks.air))
            .click(FormaUi.label("Place shape"))
            .awaitServer("ridge and hollow underside", () -> assertRoof(helper, Blocks.stonebrick))
            .awaitClient(
                "release the pin",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned()) throw new AssertionError("Still pinned");
                })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo clears the roof", () -> assertRoof(helper, Blocks.air))
            .succeed();
    }

    private static void assertRoof(GameTestHelper helper, Block expected) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 1; y <= 3; y++)
            helper.assertBlockPresent(y == 3 - Math.abs(2 - x) ? expected : Blocks.air, x, y, z);
    }

    @GameTest(timeoutTicks = 1500)
    public static void sectionMaterials(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos pin = platform.at(0, 0);
        Cuboid region = new Cuboid(pin, pin.add(new BlockPos(15, 5, 0)));
        WorldServer world = helper.getWorld();
        helper.afterTest(() -> { for (BlockPos p : region) world.setBlockToAir(p.x, p.y, p.z); });
        for (int x = 0; x < 4; x++) for (int y = 1; y <= 6; y++) helper.setBlock(
            x,
            y,
            0,
            y == 1 || y == 6 ? Blocks.stonebrick : x == 0 || x == 3 ? Blocks.brick_block : Blocks.glass);
        BlockVariant brick = new BlockVariant("minecraft:brick_block", 0);
        BlockVariant stone = new BlockVariant("minecraft:stonebrick", 0);
        BlockVariant birch = new BlockVariant("minecraft:planks", 2);
        int[] frames = { 0 };
        var piers = FormaUi
            .button("pier material", b -> b.help.startsWith("Change ") && b.help.endsWith("minecraft:brick_block · 0"));
        var beams = FormaUi
            .button("beam material", b -> b.help.startsWith("Change ") && b.help.endsWith("minecraft:stonebrick · 0"));
        var wood = FormaUi
            .button("birch", b -> !b.help.startsWith("Change ") && b.help.endsWith("minecraft:planks · 2"));
        ClientScenario scenario = lookingDownAtPlatform(helper).client("select a glazed wall bay", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Material old = state.material;
            c.afterTest(() -> {
                state.clearShape();
                state.selection.clear();
                state.material = old;
            });
            workspace(screen).selectTool(Tool.BOX);
            state.target = new EditorState.Target(platform.center, "Birch planks", "minecraft:planks", 2);
            workspace(screen).pickMaterial();
            state.selection.commit(new Cuboid(pin, pin.add(new BlockPos(3, 5, 0))), false);
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Repeat selection…"))
            .awaitClient("preview three new bays with glass", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.editingSection()) throw new AssertionError(
                    screen.builds()
                        .status());
                state.shapeRepeat = state.shapeRepeat.resized(3);
                camera(screen).lookAlong(-19, 12);
                camera(screen).frame(List.of(region), null);
                if (state.affected != 72) throw new AssertionError("Waiting for all copies");
            })
            .capture("section-source")
            .click(piers);
        type(scenario, "glowstone").key(Keyboard.KEY_DOWN, '\0')
            .awaitClient("hover changes only the preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                Workspace ui = workspace(screen);
                if (!ui.sectionPreview()
                    .output(brick)
                    .registry()
                    .equals("minecraft:glowstone")
                    || !state(screen).section()
                        .substitutions()
                        .isEmpty()
                    || ++frames[0] < 10) throw new AssertionError("Waiting for temporary output");
            })
            .capture("section-hover")
            .escape()
            .client("cancel leaves source untouched", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!state(screen).section()
                    .substitutions()
                    .isEmpty() || workspace(screen).input.popupOpen()) throw new AssertionError("Unexpected change");
            })
            .click(piers)
            .click(wood)
            .click(beams)
            .click(wood)
            .awaitClient("keep both rows when outputs match", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.section()
                    .output(brick)
                    .equals(birch)
                    || !state.section()
                        .output(stone)
                        .equals(birch))
                    throw new AssertionError("Missing assignment");
            })
            .click(FormaUi.help("undo material", "Undo material change"))
            .client("undo only the beams", c -> {
                var section = state(c.screen(EditorScreen.class)).section();
                if (!section.output(stone)
                    .equals(stone)
                    || !section.output(brick)
                        .equals(birch))
                    throw new AssertionError("Wrong palette undo");
            })
            .click(FormaUi.help("redo material", "Redo material change"))
            .click(FormaUi.label("Reset all"))
            .client("restore the selection palette", c -> {
                if (!state(c.screen(EditorScreen.class)).section()
                    .substitutions()
                    .isEmpty()) throw new AssertionError("Incomplete reset");
            })
            .click(FormaUi.help("undo reset", "Undo material change"))
            .capture("section-merged")
            .client("point at just the original stone courses", c -> {
                Point point = FormaUi.centerOfHelp("Change Stone Bricks across the group")
                    .apply(c.mainWindow());
                LwjglInput.move(c.screen(), point.x, point.y);
            })
            .awaitClient("identify the courses after merging", c -> {
                if (!stone.equals(state(c.screen(EditorScreen.class)).sectionHighlight))
                    throw new AssertionError("Missing highlight");
            })
            .capture("section-highlight")
            .click(FormaUi.label("Names"))
            .click(FormaUi.widget("beam name", w -> w instanceof TextField f && f.help.startsWith("Name Stone Bricks")))
            .key(Keyboard.KEY_B, 'b')
            .key(Keyboard.KEY_E, 'e')
            .key(Keyboard.KEY_A, 'a')
            .key(Keyboard.KEY_M, 'm')
            .click(FormaUi.label("Done"))
            .awaitClient("name follows the original beam", c -> {
                if (!"beam".equals(
                    state(c.screen(EditorScreen.class)).section()
                        .roles()
                        .get(stone)))
                    throw new AssertionError("Beam name missing");
            })
            .capture("named-section")
            .click(FormaUi.catalogRow(Tool.BOX))
            .click(FormaUi.catalogRow(Tool.SHAPE))
            .awaitClient("switching tools preserves the group and its local history", c -> {
                var s = state(c.screen(EditorScreen.class));
                if (!s.editingSection() || !s.canNavigateMaterials(true)
                    || s.shapeRepeat.count() != 3
                    || !"beam".equals(
                        s.section()
                            .roles()
                            .get(stone)))
                    throw new AssertionError("Lost section draft");
            })
            .click(FormaUi.label("Place group"))
            .awaitClient("placement confirmed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).editingSection()) throw new AssertionError(
                    screen.builds()
                        .status());
                state(screen).selection.clear();
            })
            .server("verify every new block and original", () -> {
                for (int x = 0; x < 16; x++) for (int y = 1; y <= 6; y++) {
                    boolean beam = y == 1 || y == 6;
                    boolean glass = !beam && (x % 4 == 1 || x % 4 == 2);
                    helper.assertBlockPresent(
                        glass ? Blocks.glass : x >= 4 ? Blocks.planks : beam ? Blocks.stonebrick : Blocks.brick_block,
                        x,
                        y,
                        0);
                    if (world.getBlockMetadata(pin.x + x, pin.y + y - 1, pin.z) != (glass || x < 4 ? 0 : 2))
                        throw new AssertionError("Variant mismatch");
                }
            })
            .awaitClient("point at a saved beam with no selection", c -> {
                var screen = c.screen(EditorScreen.class);
                if (state(screen).selection.count() != 0) throw new AssertionError("Expected no selection");
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, pin.add(new BlockPos(9, 5, 0)));
                if (point == null) throw new AssertionError("Beam is out of view");
                LwjglInput.move(screen, point.x, point.y);
            })
            .key(Keyboard.KEY_G, 'g')
            .awaitClient("reopen the merged palette", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!state(screen).revisingShape || state(screen).section()
                    .substitutions()
                    .size() != 2) throw new AssertionError("Missing saved palette");
                if (!"beam".equals(
                    state(screen).section()
                        .roles()
                        .get(stone)))
                    throw new AssertionError("Lost material role");
                camera(screen).frame(List.of(region), null);
            })
            .click(FormaUi.label("Detach bay…"))
            .awaitClient(
                "target the pointed middle bay",
                c -> {
                    if (state(c.screen(EditorScreen.class)).detachBay() != 2) throw new AssertionError("Wrong bay");
                })
            .click(FormaUi.label("Detach bay"))
            .awaitClient(
                "release middle bay",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned())
                        throw new AssertionError("Waiting for detach");
                })
            .server("customize the released window", () -> helper.setBlock(8, 3, 0, Blocks.gold_block))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("only two bays still linked", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).affected != 48 || state(screen).detachedBounds() == null)
                    throw new AssertionError("Waiting for released bay");
                camera(screen).lookAlong(-19, 12);
                camera(screen).frame(List.of(region), null);
            })
            .click(FormaUi.help("restore lintels", "Restore Stone Bricks in this group"))
            .resizeWindow(960, 540)
            .awaitClient("only the lintels follow the original again", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.section()
                    .output(brick)
                    .equals(birch)
                    || !state.section()
                        .output(stone)
                        .equals(stone))
                    throw new AssertionError("Merged the rows");
                camera(screen).frame(List.of(region), null);
            })
            .capture("section-split")
            .client("compare the existing group", c -> holdOriginal(c, true))
            .capture("section-before")
            .client("resume the revised preview", c -> holdOriginal(c, false))
            .click(FormaUi.label("Apply revision"))
            .awaitClient("finish revision", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned()) throw new AssertionError(
                    screen.builds()
                        .status());
                workspace(screen).selectTool(Tool.BOX);
                camera(screen).frame(List.of(region), null);
                if (++frames[0] < 23) throw new AssertionError("Rendering");
            })
            .server("released bay and hand edit survive palette change", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 8, 3, 0);
                helper.assertBlockPresent(Blocks.planks, 8, 6, 0);
                for (int x : new int[] { 4, 12 }) {
                    helper.assertBlockPresent(Blocks.stonebrick, x, 6, 0);
                    helper.assertBlockPresent(Blocks.planks, x, 2, 0);
                    helper.assertBlockPresent(Blocks.glass, x + 1, 2, 0);
                }
            })
            .capture("section-result")
            .resizeWindow(1920, 1080)
            .click(FormaUi.help("undo revision", "Undo the last edit"))
            .awaitServer("recover the previous look", () -> {
                for (int x : new int[] { 4, 12 }) helper.assertBlockPresent(Blocks.planks, x, 6, 0);
                helper.assertBlockPresent(Blocks.gold_block, 8, 3, 0);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void repeatMiddle(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos start = platform.at(0, 2);
        Cuboid region = new Cuboid(start, start.add(new BlockPos(5, 10, 1)));
        helper.afterTest(
            () -> {
                for (BlockPos pos : region) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        for (int x = 0; x < 3; x++) {
            helper.setBlock(x, 1, 2, Blocks.stonebrick);
            for (int y = 2; y <= 4; y++) helper.setBlock(x, y, 2, x == 1 ? Blocks.glass : Blocks.brick_block);
            helper.setBlock(x, 4, 3, Blocks.planks);
            helper.setBlock(x, 5, 2, Blocks.gold_block);
        }
        lookingDownAtPlatform(helper).client("select the whole facade", c -> {
            var screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.BOX);
            var state = state(screen);
            state.selection.commit(new Cuboid(start, start.add(new BlockPos(2, 4, 1))), false);
            c.afterTest(() -> {
                state.clearShape();
                state.selection.clear();
            });
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Repeat selection…"))
            .awaitClient("repeat three floors vertically", c -> {
                var screen = c.screen(EditorScreen.class);
                var state = state(screen);
                if (!state.editingSection()) throw new AssertionError("Waiting for capture");
                state.shapeRepeat = new ShapeRepeat(3, ShapeRepeat.Direction.UP, 0);
                camera(screen).lookAlong(154, 12);
                camera(screen).frame(List.of(region), null);
            })
            .click(FormaUi.label("Keep ends"))
            .awaitClient("one base and one cap", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (state.affected != 42 || !state.shapeRepeat.fixedEnds())
                    throw new AssertionError("Preview " + state.affected);
            })
            .capture("tower-middle")
            .click(FormaUi.label("Place group"))
            .awaitServer("three balconies, one roof", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 4, 1, 2);
                for (int y = 2; y <= 10; y++) {
                    helper.assertBlockPresent(Blocks.glass, 4, y, 2);
                    helper.assertBlockPresent(y % 3 == 1 ? Blocks.planks : Blocks.air, 4, y, 3);
                }
                helper.assertBlockPresent(Blocks.gold_block, 4, 11, 2);
            })
            .awaitClient("placement confirmed", c -> {
                var screen = c.screen(EditorScreen.class);
                if (state(screen).editingSection() || screen.builds()
                    .busy()) throw new AssertionError("Waiting for placement");
                workspace(screen).selectTool(Tool.BOX);
                state(screen).selection.clear();
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("shorten the saved tower", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || !state.shapeRepeat.fixedEnds()) throw new AssertionError("Lost ends");
                state.shapeRepeat = state.shapeRepeat.resized(2);
            })
            .awaitClient(
                "two modules",
                c -> {
                    if (state(c.screen(EditorScreen.class)).affected != 30)
                        throw new AssertionError("Waiting for preview");
                })
            .awaitClient(
                "old roof hidden in the settled preview",
                c -> assertHidden(start.add(new BlockPos(4, 10, 0)), true))
            .capture("tower-shorter")
            .click(FormaUi.label("Apply revision"))
            .awaitServer("roof moves down", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 4, 8, 2);
                helper.assertBlockPresent(Blocks.air, 4, 11, 2);
                helper.assertBlockPresent(Blocks.air, 4, 10, 3);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo restores the taller tower", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 4, 11, 2);
                helper.assertBlockPresent(Blocks.glass, 4, 8, 2);
                helper.assertBlockPresent(Blocks.planks, 4, 10, 3);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void repeatSelection(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos start = platform.at(0, 2);
        WorldServer world = helper.getWorld();
        Cuboid region = new Cuboid(start, start.add(new BlockPos(7, 2, 0)));
        helper.afterTest(() -> { for (BlockPos pos : region) world.setBlockToAir(pos.x, pos.y, pos.z); });
        for (int y = 1; y <= 3; y++) helper.setBlock(0, y, 2, Blocks.brick_block);
        helper.setBlock(1, 3, 2, Blocks.stonebrick);
        helper.setBlock(3, 1, 2, Blocks.gold_block);
        BlockClipboard[] clipboard = new BlockClipboard[1];
        lookingDownAtPlatform(helper).client("select a brick pier with a stone lintel", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            workspace(screen).selectTool(Tool.BOX);
            EditorState state = state(screen);
            state.selection.commit(new Cuboid(start, start.add(new BlockPos(1, 2, 0))), false);
            clipboard[0] = screen.builds()
                .clipboard();
            c.afterTest(() -> {
                state.clearShape();
                state.selection.clear();
            });
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Repeat selection…"))
            .awaitClient("two matching copies without replacing the clipboard", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.editingSection() || !screen.builds()
                    .canPlaceShape()
                    || state.affected != 8
                    || clipboard[0] != screen.builds()
                        .clipboard())
                    throw new AssertionError(
                        screen.builds()
                            .status() + " "
                            + state.affected
                            + " "
                            + state.repeatPreviewProblem);
                camera(screen).lookAlong(-18, 12);
                camera(screen).frame(List.of(region), null);
            })
            .capture("section-preview")
            .resizeWindow(960, 540)
            .awaitClient("compact inspector", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.screen().width != 960)
                    throw new AssertionError("Waiting for compact layout");
                camera(screen).frame(List.of(region), null);
            })
            .capture("section-compact")
            .click(FormaUi.label("Place group"))
            .awaitServer("two copies preserve the opening", () -> {
                for (int x = 0; x <= 4; x += 2) {
                    helper.assertBlockPresent(Blocks.brick_block, x, 1, 2);
                    helper.assertBlockPresent(Blocks.stonebrick, x + 1, 3, 2);
                }
                helper.assertBlockPresent(Blocks.gold_block, 3, 1, 2);
            })
            .awaitClient("placement confirmed and preview closed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).editingSection() || screen.builds()
                    .busy()) throw new AssertionError("Waiting for placement confirmation");
                workspace(screen).selectTool(Tool.BOX);
                state(screen).selection.clear();
                camera(screen).frame(List.of(region), null);
            })
            .capture("section-built")
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("extend the saved group", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || !state.editingSection()) throw new AssertionError("Missing section");
                state.shapeRepeat = state.shapeRepeat.resized(3);
            })
            .awaitClient("three sections in the reopened preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).affected != 12) throw new AssertionError("Waiting for third section");
                camera(screen).frame(List.of(region), null);
            })
            .capture("section-revision")
            .click(FormaUi.label("Apply revision"))
            .awaitServer("third copy", () -> {
                helper.assertBlockPresent(Blocks.brick_block, 6, 1, 2);
                helper.assertBlockPresent(Blocks.stonebrick, 7, 3, 2);
            })
            .awaitClient(
                "group revision confirmed",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned())
                        throw new AssertionError("Waiting for revision");
                })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .resizeWindow(960, 540)
            .click(FormaUi.label("Detach bay…"))
            .awaitClient("highlight middle pier without removing it", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.detachBay() != 2 || !screen.builds()
                    .canPlaceShape() || !state.detachedBounds().min.equals(platform.at(4, 2)))
                    throw new AssertionError("Wrong bay");
                camera(screen).lookAlong(-18, 12);
                camera(screen).frame(List.of(region), null);
            })
            .capture("detach-bay")
            .click(FormaUi.label("Cancel"))
            .click(FormaUi.label("Detach bay…"))
            .click(FormaUi.label("Detach bay"))
            .awaitClient("detach confirmed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned() || screen.builds()
                    .outcome() != BuildResult.Outcome.COMPLETED) throw new AssertionError(
                        screen.builds()
                            .status());
            })
            .server("customize middle pier", () -> {
                helper.assertBlockPresent(Blocks.brick_block, 4, 1, 2);
                helper.setBlock(4, 2, 2, Blocks.diamond_block);
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("shrink past the detached pier", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.revisingShape || state.shapeRepeat.opening() != 2 || state.detachedBounds() == null)
                    throw new AssertionError("Lost detached bay");
                state.shapeRepeat = state.shapeRepeat.resized(1);
                camera(screen).frame(List.of(region), null);
            })
            .click(FormaUi.label("Apply revision"))
            .awaitServer("custom pier survives shrinking", () -> {
                helper.assertBlockPresent(Blocks.air, 6, 1, 2);
                helper.assertBlockPresent(Blocks.diamond_block, 4, 2, 2);
                helper.assertBlockPresent(Blocks.stonebrick, 5, 3, 2);
            })
            .awaitClient("shrink confirmed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned()) throw new AssertionError("Waiting for shrink");
                workspace(screen).selectTool(Tool.BOX);
                camera(screen).frame(List.of(region), null);
            })
            .capture("detached-detail")
            .resizeWindow(1920, 1080)
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo shrink keeps hand edit", () -> {
                helper.assertBlockPresent(Blocks.brick_block, 6, 1, 2);
                helper.assertBlockPresent(Blocks.diamond_block, 4, 2, 2);
                helper.setBlock(4, 2, 2, Blocks.brick_block);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitClient("ownership restored", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .busy()
                    || !screen.builds()
                        .status()
                        .contains("Undid bay detachment"))
                    throw new AssertionError(
                        screen.builds()
                            .status());
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo extension", () -> {
                helper.assertBlockPresent(Blocks.air, 6, 1, 2);
                helper.assertBlockPresent(Blocks.stonebrick, 5, 3, 2);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo copies only", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                helper.assertBlockPresent(Blocks.air, 5, 3, 2);
                helper.assertBlockPresent(Blocks.brick_block, 0, 1, 2);
                helper.assertBlockPresent(Blocks.gold_block, 3, 1, 2);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void repeatedArchRevision(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos pin = platform.at(2, 2);
        Shape arch = new Shape(Shape.Type.ARCH, Shape.Fill.HOLLOW, Shape.Anchor.BASE_CENTER, 7, 5, 1);
        ShapeRepeat full = new ShapeRepeat(5, ShapeRepeat.Direction.WEST, 2, 3);
        ShapeRepeat shortGroup = full.resized(4);
        BlockPos doorway = pin.add(new BlockPos(-21, 0, 0));
        Cuboid bounds = full.bounds(arch, pin, BlockTransform.NONE);
        BlockPos terrain = bounds.min;
        BlockPos offset = new BlockPos(0, 0, 4);
        BlockPos conflict = pin.add(new BlockPos(-12, 0, 0));
        List<BlockPos> preview = new ArrayList<>();
        WorldServer world = helper.getWorld();
        helper.afterTest(() -> {
            for (BlockPos cell : bounds) world.setBlockToAir(cell.x, cell.y, cell.z);
            for (BlockPos cell : bounds.translated(offset)) world.setBlockToAir(cell.x, cell.y, cell.z);
        });
        int[] history = { 0 };
        lookingDownAtPlatform(helper)
            .server(
                "a buried block under the last pier",
                () -> world.setBlock(terrain.x, terrain.y, terrain.z, Blocks.cobblestone))
            .client("prepare five bays", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                Shape original = state.shape;
                ShapeRepeat repeat = state.shapeRepeat;
                Material material = state.material;
                boolean path = state.pathMode;
                boolean separate = state.separateShapeXZ;
                c.afterTest(() -> {
                    state.clearShape();
                    state.shape = original;
                    state.shapeRepeat = repeat;
                    state.separateShapeXZ = separate;
                    state.material = material;
                    state.pathMode = path;
                });
                workspace(screen).selectTool(Tool.SHAPE);
                state.clearShape();
                state.pathMode = false;
                state.shape = arch;
                state.separateShapeXZ = true;
                state.shapeRepeat = new ShapeRepeat(5, ShapeRepeat.Direction.EAST, 0);
                state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
                workspace(screen).pickMaterial();
                history[0] = screen.builds()
                    .timeline().position;
            })
            .rightClick(FormaUi.block("anchor", platform.center))
            .click(FormaUi.label("East +X"))
            .click(FormaUi.label("West −X"))
            .click(FormaUi.widget("gap", w -> w instanceof Slider s && s.help.startsWith("Blocks to leave untouched")))
            .key(Keyboard.KEY_2, '2')
            .key(Keyboard.KEY_RETURN, '\r')
            .click(FormaUi.label("Leave opening"))
            .awaitClient("preview spans 43 blocks west with an open middle bay", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!pin.equals(state.shapePin) || !full.equals(state.shapeRepeat)
                    || state.affected != arch.blockCount() * 4
                    || !screen.builds()
                        .canPlaceShape())
                    throw new AssertionError(state.shapeRepeat + " at " + state.shapePin + " · " + state.affected);
                preview.clear();
                preview.addAll(state.shapeBlocks(pin, 256));
                if (preview.contains(doorway) || !preview.contains(terrain) || !preview.contains(conflict))
                    throw new AssertionError("Wrong span");
                camera(screen).lookAlong(-18, 12);
                camera(screen).frame(List.of(bounds), null);
            })
            .capture("repeated-arches")
            .resizeWindow(960, 540)
            .awaitClient("compact group inspector", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.screen().width != 960)
                    throw new AssertionError("Waiting for compact layout");
                camera(screen).frame(List.of(bounds), null);
            })
            .capture("repeated-compact")
            .click(FormaUi.label("Place group"))
            .resizeWindow(1920, 1080)
            .awaitClient("one edit for the whole group", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned() || screen.builds()
                    .timeline().position != history[0] + 1) throw new AssertionError(
                        screen.builds()
                            .status());
                state(screen).shapeRepeat = ShapeRepeat.SINGLE;
            })
            .server("every block and gap matches", () -> {
                for (BlockPos cell : bounds) {
                    Block expected = preview.contains(cell) ? Blocks.stonebrick : Blocks.air;
                    if (world.getBlock(cell.x, cell.y, cell.z) != expected)
                        throw new AssertionError("Mismatch at " + cell);
                }
            })
            .server("customize the open bay", () -> world.setBlock(doorway.x, doorway.y, doorway.z, Blocks.gold_block))
            .capture("repeated-built")
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Use a copy"))
            .awaitClient("a copy must clear the original", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!full.equals(state.shapeRepeat) || state.revisingShape
                    || screen.builds()
                        .canPlaceShape())
                    throw new AssertionError("Overlapping copy");
                state.shapePin = pin.add(offset);
            })
            .click(FormaUi.label("Place group"))
            .awaitServer("copy includes every arch", () -> {
                for (BlockPos cell : preview) {
                    BlockPos copied = cell.add(offset);
                    if (world.getBlock(copied.x, copied.y, copied.z) != Blocks.stonebrick)
                        throw new AssertionError("Missing copy at " + copied);
                }
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo only the copy", () -> {
                for (BlockPos cell : preview) {
                    BlockPos copied = cell.add(offset);
                    if (!world.isAirBlock(copied.x, copied.y, copied.z)
                        || world.getBlock(cell.x, cell.y, cell.z) != Blocks.stonebrick)
                        throw new AssertionError("Linked copy at " + copied);
                }
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("saved group reopens as one draft", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || !full.equals(state.shapeRepeat)
                    || !preview.equals(state.shapeBlocks(pin, 256))) throw new AssertionError("Wrong reopened group");
            })
            .click(FormaUi.label("Apply revision"))
            .awaitClient("unchanged geometry adds no undo step", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .outcome() != BuildResult.Outcome.UNCHANGED || !state(screen).revisingShape
                    || screen.builds()
                        .timeline().position != history[0] + 1)
                    throw new AssertionError(
                        screen.builds()
                            .status());
                state(screen).shapeRepeat = shortGroup;
            })
            .awaitClient("the last arch leaves the preview", c -> {
                if (state(c.screen(EditorScreen.class)).affected != arch.blockCount() * 3)
                    throw new AssertionError("Stale group preview");
            })
            .capture("repeated-shrink")
            .click(FormaUi.label("Apply revision"))
            .awaitServer(
                "restore terrain under the last arch",
                () -> {
                    if (world.getBlock(terrain.x, terrain.y, terrain.z) != Blocks.cobblestone)
                        throw new AssertionError("Lost terrain");
                })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("all four arches return", () -> {
                if (world.getBlock(doorway.x, doorway.y, doorway.z) != Blocks.gold_block)
                    throw new AssertionError("Replaced custom doorway");
                for (BlockPos cell : preview) if (world.getBlock(cell.x, cell.y, cell.z) != Blocks.stonebrick)
                    throw new AssertionError("Missing block at " + cell);
            })
            .click(FormaUi.help("toolbar redo", "Redo the next edit"))
            .awaitServer("redo restores the terrain", () -> {
                if (world.getBlock(terrain.x, terrain.y, terrain.z) != Blocks.cobblestone)
                    throw new AssertionError("Lost terrain on redo");
            })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("remove the second arch", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || !shortGroup.equals(state.shapeRepeat))
                    throw new AssertionError("Stale design");
                state.shapeRepeat = ShapeRepeat.SINGLE;
            })
            .server("hand edit a linked pier", () -> world.setBlock(conflict.x, conflict.y, conflict.z, Blocks.dirt))
            .click(FormaUi.label("Apply revision"))
            .awaitClient("a conflicting revision stays open", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!conflict.equals(state(screen).shapeConflict) || screen.builds()
                    .canPlaceShape()
                    || screen.builds()
                        .timeline().position != history[0] + 2)
                    throw new AssertionError(
                        screen.builds()
                            .status());
            })
            .capture("repeated-conflict")
            .click(FormaUi.label("Show block"))
            .click(FormaUi.label("Cancel"))
            .server("the hand edit and the rest of the group survive", () -> {
                if (world.getBlock(conflict.x, conflict.y, conflict.z) != Blocks.dirt
                    || world.getBlock(pin.x - 6, pin.y, pin.z) != Blocks.stonebrick)
                    throw new AssertionError("Conflicting revision wrote blocks");
                world.setBlock(conflict.x, conflict.y, conflict.z, Blocks.stonebrick);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo shrink", () -> {
                if (world.getBlock(terrain.x, terrain.y, terrain.z) != Blocks.stonebrick)
                    throw new AssertionError("Missing last pier");
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo the entire group", () -> {
                if (world.getBlock(doorway.x, doorway.y, doorway.z) != Blocks.gold_block)
                    throw new AssertionError("Undid custom doorway");
                for (BlockPos cell : preview) {
                    Block expected = cell.equals(terrain) ? Blocks.cobblestone : Blocks.air;
                    if (world.getBlock(cell.x, cell.y, cell.z) != expected)
                        throw new AssertionError("Leftover at " + cell);
                }
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void architecturalTrim(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos pin = platform.at(2, 2);
        WorldServer world = helper.getWorld();
        Shape arch = new Shape(Shape.Type.ARCH, Shape.Fill.HOLLOW, Shape.Anchor.BASE_CENTER, 9, 7, 2);
        ShapeRepeat repeat = new ShapeRepeat(3, ShapeRepeat.Direction.EAST, 1);
        Cuboid bounds = repeat.bounds(arch, pin, BlockTransform.NONE);
        List<BlockPos> blocks = repeat.blocks(arch, pin, BlockTransform.NONE, 256, 1000);
        Set<BlockPos> ring = repeat.trimBlocks(arch, pin, BlockTransform.NONE);
        helper.afterTest(() -> { for (BlockPos pos : blocks) world.setBlockToAir(pos.x, pos.y, pos.z); });
        int[] frames = { 0 };
        ClientScenario scenario = lookingDownAtPlatform(helper).client("prepare three stone arches", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Shape original = state.shape;
            Material material = state.material, trim = state.shapeTrim;
            ShapeRepeat prior = state.shapeRepeat;
            boolean path = state.pathMode, separate = state.separateShapeXZ;
            c.afterTest(() -> {
                state.clearShape();
                state.shape = original;
                state.shapeRepeat = prior;
                state.shapeTrim = trim;
                state.material = material;
                state.pathMode = path;
                state.separateShapeXZ = separate;
            });
            workspace(screen).selectTool(Tool.SHAPE);
            state.clearShape();
            state.pathMode = false;
            state.shape = arch;
            state.separateShapeXZ = true;
            state.shapeRepeat = repeat;
            state.shapeTrim = null;
            state.shapePin = pin;
            state.target = new EditorState.Target(platform.center, "Birch planks", "minecraft:planks", 2);
            workspace(screen).pickMaterial();
            state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
            workspace(screen).pickMaterial();
            camera(screen).lookAlong(-18, 10);
            camera(screen).frame(List.of(bounds), null);
        })
            .click(FormaUi.help("arch material", "Choose a separate block"));
        type(scenario, "glowstone").key(Keyboard.KEY_DOWN, '\0')
            .awaitClient("browse an alternate ring without committing", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!workspace(screen).previewingTrim() || state(screen).shapeTrim != null || ++frames[0] < 10)
                    throw new AssertionError("Waiting for trim preview");
            })
            .capture("trim-picker")
            .escape()
            .awaitClient("cancel keeps the original materials", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (workspace(screen).input.popupOpen() || state(screen).shapeTrim != null
                    || !state(screen).material.registry.equals("minecraft:stonebrick"))
                    throw new AssertionError("Picker changed the saved output");
            })
            .click(FormaUi.help("arch material", "Choose a separate block"))
            .click(FormaUi.button("birch trim", b -> b.help.endsWith("minecraft:planks · 2")))
            .awaitClient("birch ring across the whole group", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.shapeTrim == null || state.shapeTrim.metadata != 2
                    || state.affected != blocks.size()
                    || !screen.builds()
                        .canPlaceShape())
                    throw new AssertionError(
                        screen.builds()
                            .status());
                camera(screen).frame(List.of(bounds), null);
            })
            .capture("trim-preview")
            .resizeWindow(960, 540)
            .scroll(FormaUi.label("Leave opening"), -120)
            .scroll(FormaUi.label("Leave opening"), -120)
            .scroll(FormaUi.label("Leave opening"), -120)
            .capture("trim-compact")
            .click(FormaUi.help("compact arch material", "Choose a separate block"))
            .escape()
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("Place group"))
            .awaitClient("placement confirmed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned()) throw new AssertionError(
                    screen.builds()
                        .status());
                state(screen).shapeTrim = null;
                workspace(screen).selectTool(Tool.BOX);
                camera(screen).frame(List.of(bounds), null);
            })
            .client("start counting terrain frames", c -> frames[0] = 0)
            .server("match trim and pier variants", () -> {
                for (BlockPos pos : blocks) {
                    boolean accent = ring.contains(pos);
                    if (world.getBlock(pos.x, pos.y, pos.z) != (accent ? Blocks.planks : Blocks.stonebrick)
                        || world.getBlockMetadata(pos.x, pos.y, pos.z) != (accent ? 2 : 0))
                        throw new AssertionError("Mismatch at " + pos);
                }
            })
            .awaitClient("let the placed chunks render", c -> {
                for (BlockPos pos : blocks) {
                    if (Minecraft.getMinecraft().theWorld.getBlock(pos.x, pos.y, pos.z)
                        != (ring.contains(pos) ? Blocks.planks : Blocks.stonebrick))
                        throw new AssertionError("Waiting for block at " + pos);
                }
                if (++frames[0] < 40) throw new AssertionError("Waiting for terrain rendering");
            })
            .capture("trim-built")
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .click(FormaUi.label("Reopen"))
            .awaitClient("restore trim and repeats", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!state.revisingShape || state.shapeTrim == null
                    || !state.shapeTrim.block()
                        .equals(new BlockVariant("minecraft:planks", 2))
                    || !state.shapeRepeat.equals(repeat)) throw new AssertionError("Lost trim");
                camera(screen).frame(List.of(bounds), null);
            })
            .click(FormaUi.help("reset trim", "Use the main block for the trim"))
            .capture("trim-reset")
            .click(FormaUi.label("Apply revision"))
            .awaitServer("ring follows base material", () -> {
                for (BlockPos pos : blocks)
                    if (world.getBlock(pos.x, pos.y, pos.z) != Blocks.stonebrick) throw new AssertionError("Old trim");
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo restores birch", () -> {
                for (BlockPos pos : ring) if (world.getBlock(pos.x, pos.y, pos.z) != Blocks.planks
                    || world.getBlockMetadata(pos.x, pos.y, pos.z) != 2) throw new AssertionError("Missing birch trim");
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer(
                "undo whole group",
                () -> {
                    for (BlockPos pos : blocks)
                        if (!world.isAirBlock(pos.x, pos.y, pos.z)) throw new AssertionError("Leftover block");
                })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void arcadeRevision(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        int[] frames = { 0 };
        List<BlockPos> touched = new ArrayList<>();
        helper.afterTest(
            () -> {
                for (BlockPos pos : touched) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        ClientScenario scenario = lookingDownAtPlatform(helper).client("start with the box tool", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            Shape original = state.shape;
            Material material = state.material;
            boolean path = state.pathMode;
            c.afterTest(() -> {
                state.clearShape();
                state.shape = original;
                state.material = material;
                state.pathMode = path;
            });
            workspace(screen).selectTool(Tool.SHAPE);
            state.clearShape();
            state.pathMode = false;
            state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 3, 3, 3);
            state.target = new EditorState.Target(platform.center, "Stone Bricks", "minecraft:stonebrick", 0);
            workspace(screen).pickMaterial();
            if (state.material.icon == null) throw new AssertionError("Expected the catalog block sprite");
        })
            .click(FormaUi.help("All Tools", "Open All Tools"));
        type(scenario, "arcade").key(Keyboard.KEY_RETURN, '\r')
            .rightClick(FormaUi.block("anchor", platform.center))
            .client("frame the three arches", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.shape.type() != Shape.Type.ARCADE || state.shape.bays() != 3
                    || !platform.at(2, 2)
                        .equals(state.shapePin))
                    throw new AssertionError("Expected three anchored bays");
                touched.addAll(state.shapeBlocks(state.shapePin, 256));
                camera(screen).lookAlong(-20, 15);
                camera(screen).frame(List.of(state.shape.bounds(state.shapePin)), null);
            })
            .capture("arcade-preview")
            .click(FormaUi.label("Place shape"))
            .awaitClient(
                "placement releases the pin",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned()) throw new AssertionError("Still pinned");
                })
            .server("middle arch is open", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 2, 7, 2);
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
            })
            .awaitClient("render arcade-built", c -> {
                BlockPos pos = platform.at(6, 2);
                if (Minecraft.getMinecraft().theWorld.getBlock(pos.x, pos.y, pos.z) != Blocks.stonebrick
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Waiting for the pier to render");
                if (frames[0]++ < 10) throw new AssertionError("Waiting for chunk rebuild");
                frames[0] = 0;
            })
            .capture("arcade-built")
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Saved builds…"))
            .awaitClient(
                "saved designs arrived",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .builds()
                        .timeline().designs.isEmpty()) throw new AssertionError("Missing arcade");
                })
            .capture("saved-builds")
            .click(FormaUi.label("Reopen"))
            .awaitClient(
                "reopen the saved arcade",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).revisingShape)
                        throw new AssertionError("Waiting for preview");
                })
            .client("change the bay count", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!state.revisingShape || !platform.at(2, 2)
                    .equals(state.shapePin)) throw new AssertionError("Original anchor was lost");
                state.shape = state.shape.withBays(4);
                touched.addAll(state.shapeBlocks(state.shapePin, 256));
            })
            .awaitClient("render arcade-revision", c -> {
                BlockPos oldPier = platform.at(6, 2);
                if (!MoveHiding.hides(Minecraft.getMinecraft().theWorld, oldPier.x, oldPier.y, oldPier.z))
                    throw new AssertionError("Previous pier still visible");
                if (frames[0]++ < 10) throw new AssertionError("Waiting for chunk rebuild");
                frames[0] = 0;
            })
            .capture("arcade-revision")
            .server("revision is still a preview", () -> helper.assertBlockPresent(Blocks.air, 2, 1, 2))
            .server("someone changes a pier", () -> helper.setBlock(6, 1, 2, Blocks.gold_block))
            .click(FormaUi.label("Apply revision"))
            .awaitClient("locate the changed pier and retain the draft", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (!platform.at(6, 2)
                    .equals(
                        screen.builds()
                            .conflict())
                    || !state(screen).revisingShape) throw new AssertionError("Missing conflict or revision draft");
            })
            .capture("arcade-conflict")
            .click(FormaUi.label("Show block"))
            .client("look beneath the draft", c -> LwjglInput.key(c.screen(), Keyboard.KEY_O, 'o', true))
            .awaitClient("changed block visible", c -> {
                BlockPos pos = platform.at(6, 2);
                var world = Minecraft.getMinecraft().theWorld;
                if (distance(c.screen(), pos) > 5 || world.getBlock(pos.x, pos.y, pos.z) != Blocks.gold_block
                    || MoveHiding.hides(world, pos.x, pos.y, pos.z))
                    throw new AssertionError("Waiting to see the changed pier");
            })
            .capture("arcade-inspect")
            .client("return to the revision", c -> {
                LwjglInput.key(c.screen(), Keyboard.KEY_O, 'o', false);
                EditorScreen screen = c.screen(EditorScreen.class);
                camera(screen).frame(List.of(state(screen).shape.bounds(state(screen).shapePin)), null);
            })
            .click(FormaUi.label("Resume preview"))
            .server("restore the original pier and retry", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
                helper.assertBlockPresent(Blocks.gold_block, 6, 1, 2);
                helper.setBlock(6, 1, 2, Blocks.stonebrick);
            })
            .click(FormaUi.label("Apply revision"))
            .awaitServer("new central pier", () -> helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 2))
            .awaitClient(
                "revision closes",
                c -> {
                    if (state(c.screen(EditorScreen.class)).shapePinned()) throw new AssertionError("Still pinned");
                })
            .awaitClient("render arcade-four", c -> {
                BlockPos pos = platform.at(2, 2);
                if (Minecraft.getMinecraft().theWorld.getBlock(pos.x, pos.y, pos.z) != Blocks.stonebrick
                    || MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z))
                    throw new AssertionError("Waiting for the pier to render");
                if (frames[0]++ < 10) throw new AssertionError("Waiting for chunk rebuild");
                frames[0] = 0;
            })
            .capture("arcade-four")
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("original arch returns", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 2, 7, 2);
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("all bays removed", () -> {
                for (BlockPos pos : touched) if (!helper.getWorld()
                    .isAirBlock(pos.x, pos.y, pos.z)) throw new AssertionError("Block left at " + pos);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void curvedDeckPreviewPlacementAndUndo(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        Map<BlockPos, BlockVariant> preview = new HashMap<>();
        helper.afterTest(
            () -> {
                for (BlockPos pos : preview.keySet()) helper.getWorld()
                    .setBlockToAir(pos.x, pos.y, pos.z);
            });
        ClientScenario scenario = lookingDownAtPlatform(helper)
            .client("prepare smooth stone brick path and recent birch", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                workspace(screen).selectTool(Tool.SHAPE);
                c.afterTest(() -> {
                    state.clearShape();
                    state.pathMode = false;
                    state.path = new BlockPath(0, false, false);
                    state.deck = null;
                    state.deckEdge = null;
                    state.globalMask.clear();
                });
                state.clearShape();
                state.pathMode = true;
                state.path = new BlockPath(0, true, false);
                state.target = new EditorState.Target(platform.center, "Birch planks", "minecraft:planks", 2);
                workspace(screen).pickMaterial();
                state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
            })
            .click(FormaUi.help("All Tools", "Open All Tools"));
        type(scenario, "bridge").capture("bridge-search")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("bridge starts a road", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.tool != Tool.SHAPE || !state.pathMode || state.deck == null)
                    throw new AssertionError("Search did not select a road");
            })
            .click(FormaUi.help("deck edge material", "Override the pin materials along both edges"))
            .click(FormaUi.button("birch edge", b -> b.help.endsWith("minecraft:planks · 2")))
            .click(FormaUi.label("Raised curbs"))
            .rightClick(FormaUi.block("entrance", platform.block(0, 0)))
            .rightClick(FormaUi.block("bend", platform.block(4, 0)))
            .click(FormaUi.label("Round"))
            .awaitClient("round keeps the pins", c -> {
                assertPins(c.screen(), 2, 1);
                if (state(c.screen(EditorScreen.class)).deck != null) throw new AssertionError("Still a road");
            })
            .click(FormaUi.label("Road"))
            .rightClick(FormaUi.block("exit", platform.block(4, 4)))
            .awaitClient("five-wide preview", c -> {
                assertPins(c.screen(), 3, 2);
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.deck.width() != 5 || !state.deck.curbs()) throw new AssertionError(state.deck);
                preview.clear();
                preview.putAll(state.pathCells(256));
                if (state.affected != preview.size()) throw new AssertionError("Preview count " + state.affected);
            })
            .key(Keyboard.KEY_UP, '\0')
            .awaitClient("moving the exit updates the deck and curbs", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                Map<BlockPos, BlockVariant> cells = state.pathCells(256);
                BlockPos end = state.focusedPathPin()
                    .pos();
                if (end.equals(platform.at(4, 4)) || cells.equals(preview) || state.affected != cells.size())
                    throw new AssertionError("Stale deck preview at " + end);
                BlockVariant edge = new BlockVariant("minecraft:planks", 2);
                if (!state.material.block()
                    .equals(cells.get(end))
                    || cells.containsKey(new BlockPos(end.x, end.y + 1, end.z))
                    || cells.entrySet()
                        .stream()
                        .noneMatch(entry -> entry.getKey().y == end.y + 1 && edge.equals(entry.getValue())))
                    throw new AssertionError("Missing birch curbs or blocked exit");
                preview.clear();
                preview.putAll(cells);
            })
            .client(
                "mask off the curb layer",
                c -> state(c.screen(EditorScreen.class)).globalMask.maxY = platform.at(0, 0).y)
            .awaitClient("preview drops only the raised curbs", c -> {
                long surface = preview.keySet()
                    .stream()
                    .filter(pos -> pos.y == platform.at(0, 0).y)
                    .count();
                if (state(c.screen(EditorScreen.class)).affected != surface) throw new AssertionError("Masked preview");
            })
            .client("extend the masked deck into unloaded chunks", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                state.addPathPoint(platform.center.add(new BlockPos(640, 0, 0)));
            })
            .awaitClient("unloaded deck cannot be confirmed", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.affected <= preview.size() || screen.builds()
                    .canPlaceShape()) throw new AssertionError("Waiting for the incomplete deck preview");
            })
            .client("return to loaded terrain", c -> state(c.screen(EditorScreen.class)).removePathPoint())
            .awaitClient("complete masked preview can be placed", c -> {
                if (!c.screen(EditorScreen.class)
                    .builds()
                    .canPlaceShape()) throw new AssertionError("Masked deck still unavailable");
            })
            .client("include the curbs again", c -> state(c.screen(EditorScreen.class)).globalMask.clear())
            .awaitClient(
                "full deck restored",
                c -> {
                    if (state(c.screen(EditorScreen.class)).affected != preview.size())
                        throw new AssertionError("Missing curbs");
                })
            .capture("curved-deck")
            .resizeWindow(1280, 720)
            .capture("compact-road")
            .resizeWindow(1920, 1080)
            .click(FormaUi.label("Place path"))
            .withinTicks(200)
            .awaitServer("deck and curbs match every previewed variant", () -> assertDeck(helper, platform, preview))
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("one undo clears the deck and curbs", () -> assertDeck(helper, platform, Map.of()))
            .succeed();
    }

    private static void assertDeck(GameTestHelper helper, Platform platform, Map<BlockPos, BlockVariant> preview) {
        WorldServer world = helper.getWorld();
        int placed = 0;
        for (int x = -4; x <= 9; x++) for (int z = -4; z <= 9; z++) {
            BlockPos base = platform.at(x, z);
            for (int y = base.y; y <= base.y + 1; y++) {
                BlockPos pos = new BlockPos(base.x, y, base.z);
                BlockVariant expected = preview.get(pos);
                Block block = world.getBlock(pos.x, y, pos.z);
                if (expected == null && block == Blocks.air) continue;
                if (expected == null || !expected.registry()
                    .equals(Block.blockRegistry.getNameForObject(block))
                    || world.getBlockMetadata(pos.x, y, pos.z) != expected.metadata())
                    throw new AssertionError("At " + pos + " expected " + expected + ", got " + block);
                placed++;
            }
        }
        if (placed != preview.size()) throw new AssertionError("Placed " + placed + " of " + preview.size());
    }

    @GameTest(timeoutTicks = 1500)
    public static void steppedPathPreviewMatchesThePlacedStairs(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.afterTest(() -> {
            for (int x = 0; x < PLATFORM_SIZE; x++)
                for (int y = 1; y <= 4; y++) for (int z = 0; z < PLATFORM_SIZE; z++) {
                    helper.setBlock(x, y, z, Blocks.air);
                }
        });
        BlockPos end = platform.at(4, 2);
        Map<BlockPos, BlockVariant> previewed = new HashMap<>();
        lookingDownAtPlatform(helper).client("draw a stone brick path", c -> {
            EditorScreen screen = (EditorScreen) c.screen();
            EditorState state = state(screen);
            workspace(screen).selectTool(Tool.SHAPE);
            c.afterTest(() -> {
                state.clearShape();
                state.pathMode = false;
                state.path = new BlockPath(0, false, false);
            });
            state.clearShape();
            state.pathMode = true;
            state.path = new BlockPath(0, false, false);
            state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
        })
            .rightClick(FormaUi.block("start pin", platform.block(0, 2)))
            .rightClick(FormaUi.block("end pin", platform.block(4, 2)))
            .rightClick(FormaUi.block("detour pin", platform.block(2, 4)))
            .awaitClient("three pins, the last focused", c -> assertPins(c.screen(), 3, 2))
            .click(pathPoint("midpoint between pins", platform.at(2, 2)))
            .awaitClient("inserted between the original pins", c -> {
                assertPins(c.screen(), 4, 1);
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.at(2, 2)
                    .equals(
                        state.focusedPathPin()
                            .pos())
                    || !end.equals(
                        state.pathPoints.get(2)
                            .pos()))
                    throw new AssertionError(state.pathPoints);
            })
            .capture("path-inserted")
            .key(Keyboard.KEY_DELETE, '\0')
            .awaitClient(
                "Delete clears the full path",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).pathPoints.isEmpty())
                        throw new AssertionError("Pins remain");
                })
            .client("undo clearing the path", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("path and focused pin restored", c -> assertPins(c.screen(), 4, 1))
            .click(FormaUi.help("remove inserted pin", "Remove the focused pin"))
            .awaitClient("removed the inserted pin", c -> assertPins(c.screen(), 3, 1))
            .click(pathPoint("detour pin", platform.at(2, 4)))
            .awaitClient("refocused the detour", c -> assertPins(c.screen(), 3, 2))
            .capture("path-pins")
            .click(FormaUi.help("remove detour", "Remove the focused pin"))
            .awaitClient("removed the focused pin", c -> assertPins(c.screen(), 2, 1))
            .click(pathPoint("return focus to the viewport", end))
            .key(Keyboard.KEY_PRIOR, '\0')
            .key(Keyboard.KEY_PRIOR, '\0')
            .awaitClient("the focused pin rose two blocks", c -> {
                BlockPos pin = state((EditorScreen) c.screen()).focusedPathPin()
                    .pos();
                if (!pin.equals(new BlockPos(end.x, end.y + 2, end.z))) throw new AssertionError("Pin at " + pin);
            })
            .click(FormaUi.label("Stairs"))
            .awaitClient("preview counts the stepped cells", c -> {
                EditorState state = state((EditorScreen) c.screen());
                Map<BlockPos, BlockVariant> cells = state.pathCells(Minecraft.getMinecraft().theWorld.getHeight());
                if (!state.stepping() || state.affected != cells.size()) {
                    throw new AssertionError("Stepping " + state.stepping() + ", preview " + state.affected);
                }
                previewed.clear();
                previewed.putAll(cells);
            })
            .click(FormaUi.label("Place path"))
            .withinTicks(200)
            .awaitServer("the world holds exactly the previewed blocks", () -> {
                if (previewed.values()
                    .stream()
                    .noneMatch(
                        block -> block.registry()
                            .equals("minecraft:stone_brick_stairs")))
                    throw new AssertionError("No stairs previewed");
                previewed.forEach((cell, block) -> {
                    Block placed = helper.getWorld()
                        .getBlock(cell.x, cell.y, cell.z);
                    int meta = helper.getWorld()
                        .getBlockMetadata(cell.x, cell.y, cell.z);
                    if (!Block.blockRegistry.getNameForObject(placed)
                        .equals(block.registry()) || meta != block.metadata()) {
                        throw new AssertionError(
                            "At " + cell + " expected " + block + ", found " + placed + " #" + meta);
                    }
                });
            })
            .succeed();
    }

    private static void assertPins(Object screen, int count, int focused) {
        EditorState state = state((EditorScreen) screen);
        if (state.pathPoints.size() != count || state.focusedPin != focused) {
            throw new AssertionError(state.pathPoints.size() + " pins, focused " + state.focusedPin);
        }
    }

    @GameTest(timeoutTicks = 1200)
    public static void closeOutline(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        var outline = new Cuboid(platform.at(0, 0), platform.at(4, 4));
        helper.afterTest(
            () -> {
                for (BlockPos p : outline) helper.getWorld()
                    .setBlockToAir(p.x, p.y, p.z);
            });
        lookingDownAtPlatform(helper).client("draw a one-block outline", c -> {
            var screen = c.screen(EditorScreen.class);
            var state = state(screen);
            workspace(screen).selectTool(Tool.SHAPE);
            state.clearShape();
            var oldPath = state.path;
            var oldMaterial = state.material;
            c.afterTest(() -> {
                state.clearShape();
                state.pathMode = false;
                state.path = oldPath;
                state.material = oldMaterial;
            });
            state.pathMode = true;
            state.path = new BlockPath(0, false, false);
            state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        })
            .rightClick(FormaUi.block("start", platform.block(0, 0)))
            .rightClick(FormaUi.block("second", platform.block(4, 0)))
            .rightClick(FormaUi.block("third", platform.block(4, 4)))
            .rightClick(FormaUi.block("fourth", platform.block(0, 4)))
            .rightClick(FormaUi.block("return to start", platform.block(0, 0)))
            .awaitClient("four pins close the outline", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (!state.path.closed() || state.pathPoints.size() != 4 || state.affected != 16)
                    throw new AssertionError("Closed " + state.path.closed() + " cells " + state.affected);
            })
            .capture("closed-outline")
            .click(FormaUi.label("Place path"))
            .awaitServer("outline leaves center empty", () -> {
                for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper
                    .assertBlockPresent(x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.stonebrick : Blocks.air, x, 1, z);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void pathCubeRefocusesAPinAndItsTangentChangesPlacement(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos corner = platform.at(4, 0);
        Map<BlockPos, BlockVariant> previewed = new HashMap<>();
        helper.afterTest(
            () -> previewed.keySet()
                .forEach(
                    pos -> helper.getWorld()
                        .setBlockToAir(pos.x, pos.y, pos.z)));
        ClientTarget cube = pathPoint("middle pin's white cube", corner);
        ClientTarget tangent = ClientTarget.of("incoming tangent handle", window -> {
            EditorScreen screen = editor(window);
            Rectangle area = screen == null ? null : incomingTangent(screen, 0);
            return area == null ? null : new ClickTarget(corner, area, () -> true);
        });
        lookingDownAtPlatform(helper).client("start a smooth path", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            c.afterTest(() -> {
                state.clearShape();
                state.pathMode = false;
                state.path = new BlockPath(0, false, false);
            });
            workspace(screen).selectTool(Tool.SHAPE);
            state.clearShape();
            state.pathMode = true;
            state.path = new BlockPath(0, true, false);
            state.material = new Material("Stone Bricks", "minecraft:stonebrick", 0, null);
        })
            .rightClick(FormaUi.block("first pin", platform.block(0, 0)))
            .rightClick(FormaUi.block("middle pin", platform.block(4, 0)))
            .rightClick(FormaUi.block("last pin", platform.block(4, 4)))
            .awaitClient("last pin focused", c -> assertPins(c.screen(), 3, 2))
            .client(
                "inspect without losing the path",
                c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.INSPECT))
            .capture("paused-path")
            .click(FormaUi.label("Resume"))
            .awaitClient("resumed last pin", c -> assertPins(c.screen(), 3, 2))
            .click(FormaUi.label("Shape"))
            .click(FormaUi.label("Path"))
            .awaitClient("path still has all pins after exploring shapes", c -> assertPins(c.screen(), 3, 2))
            .click(FormaUi.help("undo pin", "Undo pin edit"))
            .awaitClient("only last pin undone", c -> assertPins(c.screen(), 2, 1))
            .click(FormaUi.help("redo pin", "Redo pin edit"))
            .awaitClient("last pin restored", c -> assertPins(c.screen(), 3, 2))
            .click(cube)
            .awaitClient("the white cube focused the middle pin", c -> assertPins(c.screen(), 3, 1))
            .drag(tangent)
            .to(window -> {
                EditorScreen screen = editor(window);
                Rectangle area = screen == null ? null : incomingTangent(screen, 90);
                return area == null ? null : new Point(area.x + area.width / 2, area.y + area.height / 2);
            })
            .overFrames(8)
            .awaitClient("the incoming handle strengthened its span and changed the preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                EditorState.PathPin pin = state.focusedPathPin();
                if (!corner.equals(pin.pos()) || pin.incoming() < 175 || pin.outgoing() != BlockPath.DEFAULT_STRENGTH) {
                    throw new AssertionError("Unexpected tangent edit: " + pin);
                }
                Map<BlockPos, BlockVariant> cells = state.pathCells(Minecraft.getMinecraft().theWorld.getHeight());
                if (state.affected != cells.size() || cells.keySet()
                    .stream()
                    .noneMatch(pos -> pos.z < corner.z)) {
                    throw new AssertionError("The stronger bend was not previewed: " + cells.keySet());
                }
                previewed.clear();
                previewed.putAll(cells);
            })
            .click(FormaUi.label("Handles · All"))
            .capture("path-move")
            .click(FormaUi.label("Handles · Move"))
            .capture("path-rotate")
            .click(FormaUi.label("Handles · Rotate"))
            .capture("smooth-path-handles")
            .click(FormaUi.label("Place path"))
            .awaitServer("each previewed cell was placed", () -> {
                WorldServer world = helper.getWorld();
                previewed.forEach((pos, block) -> {
                    if (world.getBlock(pos.x, pos.y, pos.z) != Blocks.stonebrick
                        || world.getBlockMetadata(pos.x, pos.y, pos.z) != block.metadata()) {
                        throw new AssertionError("Missing previewed cell at " + pos);
                    }
                });
            })
            .succeed();
    }

    private static ClientTarget pathPoint(String description, BlockPos position) {
        return ClientTarget.of(description, window -> {
            EditorScreen screen = editor(window);
            if (screen == null) return null;
            Rect bounds = PathTargets.pin(screen.viewport(), pathMetrics(screen), position);
            Rectangle area = bounds == null ? null : FormaUi.toScreen(screen, workspace(screen), bounds);
            return area == null ? null : new ClickTarget(position, area, () -> true);
        });
    }

    private static ScreenMetrics pathMetrics(EditorScreen screen) {
        Minecraft mc = Minecraft.getMinecraft();
        return new ScreenMetrics(
            mc.displayWidth,
            mc.displayHeight,
            workspace(screen).scale(mc.displayWidth, mc.displayHeight));
    }

    private static Rectangle incomingTangent(EditorScreen screen, int extend) {
        Workspace workspace = workspace(screen);
        Rect bounds = PathTargets
            .incoming(screen.viewport(), pathMetrics(screen), workspace.viewport(), state(screen), extend);
        return bounds == null ? null : FormaUi.toScreen(screen, workspace, bounds);
    }

    @GameTest(timeoutTicks = 900)
    public static void snapToGroundDropsMoveOntoThePlatform(GameTestHelper helper) {
        TestPos source = helper.absolute(2, FLOAT_HEIGHT, 2);
        BlockPos original = new BlockPos(source.x(), source.y(), source.z());
        selectFloatingBlock(helper)
            .client("switch to Move", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.MOVE))
            .capture("idle-move")
            .client("idle Move keeps the original block visible", c -> {
                TestPos at = helper.absolute(2, FLOAT_HEIGHT, 2);
                if (MoveHiding.hides(Minecraft.getMinecraft().theWorld, at.x(), at.y(), at.z()))
                    throw new AssertionError("Move hid the selected block before it moved");
            })
            .click(
                FormaUi
                    .widget("Move X", w -> w instanceof TextField field && field.help.startsWith("X blocks to move")))
            .key(Keyboard.KEY_2, '2')
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitClient("typed offset moves the preview", c -> {
                if (!new BlockPos(2, 0, 0).equals(state(c.screen(EditorScreen.class)).moveOffset))
                    throw new AssertionError("Expected a two-block X offset");
            })
            .capture("sideways-move")
            .client("modeled preview replaces the source", c -> {
                assertHidden(original, true);
                c.afterTest(LwjglInput::release);
                holdOriginal(c, true);
            })
            .awaitClient("source revealed with offset intact", c -> {
                assertHidden(original, false);
                if (!new BlockPos(2, 0, 0).equals(state(c.screen(EditorScreen.class)).moveOffset))
                    throw new AssertionError("Lost offset");
            })
            .capture("move-original")
            .client("release original", c -> holdOriginal(c, false))
            .awaitClient("source hidden again", c -> assertHidden(original, true))
            .click(FormaUi.label("Reset"))
            .click(FormaUi.label("Snap to ground"))
            .capture("offset-move")
            .awaitClient("move offset rests the block on the platform", c -> {
                BlockPos offset = state(c.screen(EditorScreen.class)).moveOffset;
                if (!new BlockPos(0, -FLOAT_HEIGHT + 1, 0).equals(offset)) {
                    throw new AssertionError("Move offset " + offset);
                }
            })
            .client("expand beyond the block preview limit", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                BlockPos min = state.selection.activeBox().min;
                state.selection.commit(new Cuboid(min, min.add(new BlockPos(95, 63, 95))), false);
                state.moveOffset = new BlockPos(2, 0, 0);
            })
            .capture("bounds-only-move")
            .client("bounds-only preview keeps the source visible", c -> {
                TestPos at = helper.absolute(2, FLOAT_HEIGHT, 2);
                if (MoveHiding.hides(Minecraft.getMinecraft().theWorld, at.x(), at.y(), at.z()))
                    throw new AssertionError("Move hid terrain without drawing a block preview");
            })
            .server("world untouched", () -> helper.assertBlockPresent(Blocks.gold_block, 2, FLOAT_HEIGHT, 2))
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void snapToGroundDropsTheFirstStackCopy(GameTestHelper helper) {
        selectFloatingBlock(helper)
            .client("switch to Stack", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.STACK))
            .click(FormaUi.label("Snap to ground"))
            .capture("stack-first-copy")
            .awaitClient("step rests the first copy on the platform", c -> {
                BlockPos step = state(c.screen(EditorScreen.class)).stackStep();
                if (!new BlockPos(1, -FLOAT_HEIGHT + 1, 0).equals(step)) throw new AssertionError("Step " + step);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void pinnedPasteMatchesWrites(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(1, 0, 4, Blocks.cobblestone);
        helper.setBlock(3, 0, 4, Blocks.cobblestone);
        BlockPos first = new BlockPos(0, 0, 0);
        BlockPos last = new BlockPos(4, 0, 0);
        BlockPos extent = new BlockPos(4, 0, 2);
        BlockVariant dirt = new BlockVariant("minecraft:dirt", 0);
        BlockVariant air = new BlockVariant("minecraft:air", 0);
        BlockClipboard clipboard = BlockClipboard.restored(
            extent,
            List.of(new BlockClipboard.Cell(first, dirt), new BlockClipboard.Cell(last, dirt)),
            List.of(
                new Cuboid(first, new BlockPos(1, 0, 0)),
                new Cuboid(new BlockPos(3, 0, 0), last),
                new Cuboid(extent, extent)),
            Set.of(new BlockPos(3, 0, 0)),
            List.of());
        BlockPos placed = platform.block(1, 0);
        BlockPos cleared = platform.block(1, 1);
        BlockPos protectedBlock = platform.block(1, 4);
        BlockPos protectedAir = platform.block(3, 4);
        lookingDownAtPlatform(helper).client("load a disjoint clipboard with one omission", c -> {
            EditorState state = state(c.screen(EditorScreen.class));
            boolean airBefore = state.pasteAir;
            BlockEntities modeBefore = state.blockEntities;
            c.afterTest(() -> {
                state.globalMask.clear();
                state.pasteAir = airBefore;
                state.blockEntities = modeBefore;
            });
            c.screen(EditorScreen.class)
                .builds()
                .loadClipboard(clipboard);
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .client("turn, mirror and pin over the platform", c -> {
                c.afterTest(LwjglInput::release);
                EditorState state = state(c.screen(EditorScreen.class));
                state.pasteAnchor = platform.block(0, 1);
                state.pasteTransform = BlockTransform.NONE.rotated(1, 1)
                    .mirrored(2);
                state.pasteAir = true;
            })
            .awaitClient(
                "only copied air clears blocks",
                c -> assertPastePreview(
                    c.screen(EditorScreen.class),
                    Map.of(placed, dirt, cleared, air, protectedBlock, dirt, protectedAir, air)))
            .client("compare pinned paste", c -> holdOriginal(c, true))
            .awaitClient("restore the terrain under the ghost", c -> assertHidden(placed, false))
            .capture("paste-original")
            .client("release original", c -> holdOriginal(c, false))
            .awaitClient(
                "restore the turned paste at its pin",
                c -> assertPastePreview(
                    c.screen(EditorScreen.class),
                    Map.of(placed, dirt, cleared, air, protectedBlock, dirt, protectedAir, air)))
            .server("protect a ghost and a clear with block entities", () -> {
                helper.setBlock(1, 0, 4, Blocks.chest);
                helper.setBlock(3, 0, 4, Blocks.chest);
            })
            .client("skip block entities", c -> state(c.screen(EditorScreen.class)).blockEntities = BlockEntities.SKIP)
            .awaitClient(
                "both chests stay visible",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .client("count placements, removals and protected destinations", c -> {
                String totals = state(c.screen(EditorScreen.class)).pasteTotals;
                if (!"1 place · 1 clear · 2 devices".equals(totals)) throw new AssertionError(totals);
            })
            .client(
                "allow block entities",
                c -> state(c.screen(EditorScreen.class)).blockEntities = BlockEntities.WITH_DATA)
            .awaitClient(
                "ghost and clear return",
                c -> assertPastePreview(
                    c.screen(EditorScreen.class),
                    Map.of(placed, dirt, cleared, air, protectedBlock, dirt, protectedAir, air)))
            .client("copy architecture over occupied equipment", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .toggleArchitecture(block -> true)) throw new AssertionError("Missing shell");
            })
            .awaitClient(
                "architecture excludes both occupied cells",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .capture("protected-paste")
            .client("restore full paste", c -> {
                var screen = c.screen(EditorScreen.class);
                if (!screen.builds()
                    .toggleArchitecture(block -> true) || state(screen).blockEntities != BlockEntities.WITH_DATA)
                    throw new AssertionError("Paste preference changed");
            })
            .awaitClient(
                "ordinary paste includes both occupied cells again",
                c -> assertPastePreview(
                    c.screen(EditorScreen.class),
                    Map.of(placed, dirt, cleared, air, protectedBlock, dirt, protectedAir, air)))
            .server("restore the mask targets", () -> {
                helper.setBlock(1, 0, 4, Blocks.cobblestone);
                helper.setBlock(3, 0, 4, Blocks.cobblestone);
            })
            .client(
                "protect cobblestone while pinned",
                c -> state(c.screen(EditorScreen.class)).globalMask.blocks.add(new EditorState.MatchEntry(STONE)))
            .awaitClient(
                "mask removes a ghost and a shell",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .server("change destinations under the stationary pin", () -> {
                helper.setBlock(1, 0, 4, Blocks.stone);
                helper.setBlock(3, 0, 4, Blocks.stone);
            })
            .awaitClient(
                "newly eligible blocks gain a ghost and a shell without moving",
                c -> assertPastePreview(
                    c.screen(EditorScreen.class),
                    Map.of(placed, dirt, cleared, air, protectedBlock, dirt, protectedAir, air)))
            .server("restore protected destinations", () -> {
                helper.setBlock(1, 0, 4, Blocks.cobblestone);
                helper.setBlock(3, 0, 4, Blocks.cobblestone);
            })
            .awaitClient(
                "stationary pin releases protected destinations",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .client("skip air", c -> state(c.screen(EditorScreen.class)).pasteAir = false)
            .awaitClient(
                "only the unmasked ghost remains",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt)))
            .client("restore paste air", c -> state(c.screen(EditorScreen.class)).pasteAir = true)
            .awaitClient(
                "restore the shell",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .capture("pinned-masked-paste")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("paste matches preview", () -> assertPastePlatform(helper, true))
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo restores the platform", () -> assertPastePlatform(helper, false))
            .awaitClient(
                "undo reopens the transformed paste",
                c -> assertPastePreview(c.screen(EditorScreen.class), Map.of(placed, dirt, cleared, air)))
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void stampTerrain(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(3, 1, 3, Blocks.gold_block);
        var zero = new BlockPos(0, 0, 0);
        var clipboard = new BlockClipboard(
            zero,
            List.of(new BlockClipboard.Cell(zero, new BlockVariant("minecraft:dirt", 0))));
        lookingDownAtPlatform(helper).client("load a ground stamp", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            boolean air = state.pasteAir;
            var turn = state.pasteTransform;
            c.afterTest(() -> {
                state.pasteAir = air;
                state.groundMode(false);
                state.pasteTransform = turn;
            });
            state.pasteAir = false;
            screen.builds()
                .loadClipboard(clipboard);
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .click(FormaUi.label("Follow ground"))
            .click(FormaUi.label("Turn 90°"))
            .capture("ground-stamp")
            .rightClick(FormaUi.block("low ground", platform.block(1, 1)))
            .awaitServer("first stamp", () -> helper.assertBlockPresent(Blocks.dirt, 1, 1, 1))
            .awaitClient("next turn", c -> {
                var state = state(c.screen(EditorScreen.class));
                if (!state.stamping() || state.pasteTransform.equals(BlockTransform.NONE))
                    throw new AssertionError("Waiting for next turn");
            })
            .rightClick(FormaUi.block("raised ground", platform.at(3, 3)))
            .awaitServer("raised stamp", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 3, 1, 3);
                helper.assertBlockPresent(Blocks.dirt, 3, 2, 3);
            })
            .escape()
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo leaves first stamp", () -> {
                helper.assertBlockPresent(Blocks.air, 3, 2, 3);
                helper.assertBlockPresent(Blocks.dirt, 1, 1, 1);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void stampGrid(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        helper.setBlock(4, 1, 3, Blocks.gold_block);
        var left = new BlockPos(0, 0, 0);
        var right = new BlockPos(1, 0, 0);
        var clipboard = new BlockClipboard(
            right,
            List.of(
                new BlockClipboard.Cell(left, new BlockVariant("minecraft:dirt", 0)),
                new BlockClipboard.Cell(right, new BlockVariant("minecraft:cobblestone", 0))));
        lookingDownAtPlatform(helper).client("load a two-block stamp", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            boolean air = state.pasteAir;
            c.afterTest(() -> state.pasteAir = air);
            state.pasteAir = false;
            screen.builds()
                .loadClipboard(clipboard);
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .click(FormaUi.label("Stamp grid"))
            .rightClick(FormaUi.block("pin the grid origin", platform.block(3, 1)))
            .awaitClient("first press pins without stamping", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (!platform.at(3, 1)
                    .equals(state.pasteAnchor) || state.stamping() || state.stampOrigin != null)
                    throw new AssertionError("Unexpected first stamp pin " + state.pasteAnchor);
            })
            .server("pin writes nothing", () -> helper.assertBlockPresent(Blocks.air, 3, 1, 1))
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("first row placed", () -> {
                helper.assertBlockPresent(Blocks.dirt, 3, 1, 1);
                helper.assertBlockPresent(Blocks.cobblestone, 4, 1, 1);
            })
            .awaitClient(
                "grid starts after success",
                c -> { if (!state(c.screen(EditorScreen.class)).stamping()) throw new AssertionError("Not stamping"); })
            .capture("stamp-grid")
            .rightClick(FormaUi.block("aim one block left of the grid origin", platform.block(2, 3)))
            .awaitServer("second row snaps two blocks left", () -> {
                helper.assertBlockPresent(Blocks.dirt, 1, 1, 3);
                helper.assertBlockPresent(Blocks.cobblestone, 2, 1, 3);
                helper.assertBlockPresent(Blocks.air, 3, 1, 3);
            })
            .awaitClient(
                "second stamp finished",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).stamping()) throw new AssertionError("Pending stamp");
                })
            .rightClick(FormaUi.block("pin a third stamp", platform.block(3, 3)))
            .awaitClient("occupied footprint stays pinned", c -> {
                if (!platform.at(3, 3)
                    .equals(state(c.screen(EditorScreen.class)).pasteAnchor))
                    throw new AssertionError("Third stamp was not pinned");
            })
            .escape()
            .client("escape ends stamping", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.stampGrid || state.stampOrigin != null || state.pasteAnchor != null)
                    throw new AssertionError("Stamp grid still active");
            })
            .server("no accidental third stamp", () -> {
                helper.assertBlockPresent(Blocks.air, 3, 1, 3);
                helper.assertBlockPresent(Blocks.gold_block, 4, 1, 3);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("one undo removes only the second stamp", () -> {
                helper.assertBlockPresent(Blocks.air, 1, 1, 3);
                helper.assertBlockPresent(Blocks.air, 2, 1, 3);
                helper.assertBlockPresent(Blocks.dirt, 3, 1, 1);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1500)
    public static void pasteLocalUndo(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos first = new BlockPos(0, 0, 0);
        BlockPos last = new BlockPos(2, 0, 0);
        BlockVariant cobble = new BlockVariant("minecraft:cobblestone", 0);
        BlockClipboard row = new BlockClipboard(
            last,
            List.of(
                new BlockClipboard.Cell(first, cobble),
                new BlockClipboard.Cell(new BlockPos(1, 0, 0), cobble),
                new BlockClipboard.Cell(last, cobble)),
            List.of(new Cuboid(first, last)));
        var across = Map.of(platform.at(1, 2), cobble, platform.at(2, 2), cobble, platform.at(3, 2), cobble);
        var turned = Map.of(platform.at(2, 1), cobble, platform.at(2, 2), cobble, platform.at(2, 3), cobble);
        BlockTransform[] rotation = new BlockTransform[1];
        ClientScenario scenario = lookingDownAtPlatform(helper).click(FormaUi.label("View"))
            .click(FormaUi.label("Reset workspace layout"));
        selectPlatform(scenario, platform).client("switch to stone-brick Fill", WorkspaceTests::selectStoneBrickFill)
            .click(FormaUi.label("Fill 25"))
            .awaitServer("fill the platform", () -> platform.assertAll(Blocks.stonebrick))
            .awaitClient(
                "the fill is undoable",
                c -> {
                    if (!c.screen(EditorScreen.class)
                        .builds()
                        .canRecoverResult()) throw new AssertionError("Waiting for Fill");
                })
            .client("load a row for placement", c -> {
                c.afterTest(LwjglInput::release);
                var builds = c.screen(EditorScreen.class)
                    .builds();
                BlockClipboard saved = builds.clipboard();
                c.afterTest(() -> builds.loadClipboard(saved));
                builds.loadClipboard(row);
            })
            .client("start Paste", c -> transformChord(c, Keyboard.KEY_V, 'v'))
            .rightClick(FormaUi.block("pin the row", platform.block(1, 2)))
            .awaitClient("row runs across X", c -> assertPastePreview(c.screen(EditorScreen.class), across))
            .client("turn the pin clockwise", c -> transformChord(c, Keyboard.KEY_R, 'r'))
            .awaitClient("row runs along Z", c -> assertPastePreview(c.screen(EditorScreen.class), turned))
            .client("undo the turn", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("undo restores the X row", c -> assertPastePreview(c.screen(EditorScreen.class), across))
            .client("undo the pin", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient(
                "paste floats again",
                c -> {
                    if (state(c.screen(EditorScreen.class)).pasteAnchor != null)
                        throw new AssertionError("Still pinned");
                })
            .client("undo at the floating baseline", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("explain how to reach world undo", c -> {
                if (!workspace(c.screen(EditorScreen.class)).toastTexts()
                    .contains("No paste adjustments to undo. Use Edit → Undo world edit."))
                    throw new AssertionError("Missing world undo hint");
            })
            .server("baseline undo leaves the fill intact", () -> platform.assertAll(Blocks.stonebrick))
            .client("redo the pin", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("redo restores the X row", c -> assertPastePreview(c.screen(EditorScreen.class), across))
            .client("redo the turn", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("redo restores the Z row", c -> assertPastePreview(c.screen(EditorScreen.class), turned))
            .capture("paste-redone-turn")
            .client("remember the rotation", c -> rotation[0] = state(c.screen(EditorScreen.class)).pasteTransform)
            .click(FormaUi.catalogRow(Tool.FILL))
            .awaitClient("Fill pauses the pinned row", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertTool(screen, Tool.FILL);
                if (!screen.viewport()
                    .pastePreview()
                    .isEmpty()) throw new AssertionError("Paused paste still visible");
            })
            .click(FormaUi.label("View"))
            .click(FormaUi.label("Pin Clipboard"))
            .escape()
            .capture("paste-paused-clipboard")
            .click(FormaUi.label("Resume"))
            .awaitClient("Resume restores the rotated row", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                assertTool(screen, Tool.CLIPBOARD);
                assertPastePreview(screen, turned);
                if (!rotation[0].equals(state(screen).pasteTransform)) throw new AssertionError("Rotation changed");
            })
            .click(FormaUi.help("close Clipboard", "Hide Clipboard"))
            .client("undo the resumed turn", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitClient("undo restores X after Resume", c -> assertPastePreview(c.screen(EditorScreen.class), across))
            .client("redo the resumed turn", c -> transformChord(c, Keyboard.KEY_Y, 'y'))
            .awaitClient("redo restores Z after Resume", c -> assertPastePreview(c.screen(EditorScreen.class), turned))
            .key(Keyboard.KEY_ESCAPE, '\0')
            .awaitClient("Escape removes the paste preview", c -> {
                if (!c.screen(EditorScreen.class)
                    .viewport()
                    .pastePreview()
                    .isEmpty()) throw new AssertionError("Paste still visible");
            })
            .server("cancel leaves the fill intact", () -> platform.assertAll(Blocks.stonebrick))
            .client("undo the world edit", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitServer("one undo restores the stone platform", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void repeatPaste(GameTestHelper helper) {
        Platform platform = platform(helper, Blocks.stone);
        BlockPos first = new BlockPos(0, 0, 0);
        BlockPos last = new BlockPos(2, 0, 0);
        BlockClipboard clipboard = new BlockClipboard(
            last,
            List.of(
                new BlockClipboard.Cell(first, new BlockVariant("minecraft:dirt", 0)),
                new BlockClipboard.Cell(last, new BlockVariant("minecraft:cobblestone", 0))),
            List.of(new Cuboid(first, last)));
        BlockTransform turn = BlockTransform.NONE.rotated(1, 1)
            .mirrored(2);
        lookingDownAtPlatform(helper).client("load a two-material row", c -> {
            EditorState state = state(c.screen(EditorScreen.class));
            boolean repeatBefore = state.keepPlacing;
            c.afterTest(() -> state.keepPlacing = repeatBefore);
            c.screen(EditorScreen.class)
                .builds()
                .loadClipboard(clipboard);
        })
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .click(FormaUi.label("Keep placing"))
            .client("aim the floating preview at the platform", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                var hints = EditorShortcut.footer(state(screen), screen.builds(), true, false, Keyboard.KEY_RSHIFT);
                if (hints.stream()
                    .anyMatch(
                        hint -> hint.action()
                            .equals("Paste")))
                    throw new AssertionError("Offered Paste before pinning");
                Point point = FormaUi.pointNearestCenterOf(screen.viewport(), screen, platform.center);
                if (point == null) throw new AssertionError("Platform outside the viewport");
                LwjglInput.move(screen, point.x, point.y);
            })
            .client("repeat paste shortcut", c -> transformChord(c, Keyboard.KEY_V, 'v'))
            .key(Keyboard.KEY_RETURN, '\r')
            .client("neither shortcut placed a floating preview", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (state(screen).pasteAnchor != null || screen.builds()
                    .busy()) throw new AssertionError("Floating preview was committed");
            })
            .server("no blocks pasted", () -> {
                platform.assertAll(Blocks.stone);
                helper.assertBlockPresent(Blocks.air, 2, 1, 2);
            })
            .client("turn, mirror and pin the first row", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                state.pasteTransform = turn;
                state.pasteAnchor = platform.block(0, 2);
                var hints = EditorShortcut.footer(state, screen.builds(), true, false, Keyboard.KEY_RSHIFT);
                if (!hints.get(0)
                    .action()
                    .equals("Paste")) throw new AssertionError("Missing pinned Paste hint");
            })
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("first row placed", () -> assertRepeatRows(helper, 1))
            .awaitClient("aim again after the first row", c -> assertAiming(c.screen(EditorScreen.class), turn))
            .awaitClient("hover the disabled paste action", c -> {
                Point action = FormaUi.centerOfHelp("Paste here and aim again")
                    .apply(c.mainWindow());
                if (action == null) throw new AssertionError("Missing repeat action");
                LwjglInput.move(c.screen(), action.x, action.y);
            })
            .awaitClient("the tooltip explains how to pin the next paste", c -> {
                String tip = workspace(c.screen(EditorScreen.class)).input.tooltip();
                if (!tip.equals("Right-click a face to pin the preview first"))
                    throw new AssertionError("Tooltip " + tip);
            })
            .capture("repeat-paste-aiming")
            .client(
                "pin only the second target",
                c -> state(c.screen(EditorScreen.class)).pasteAnchor = platform.block(2, 2))
            .capture("repeat-paste-second-pin")
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("both rows placed", () -> assertRepeatRows(helper, 2))
            .awaitClient("aim again after the second row", c -> assertAiming(c.screen(EditorScreen.class), turn))
            .escape()
            .client("cancel the third preview", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.pasteAnchor != null || !state.pasteTransform.identity())
                    throw new AssertionError("Paste preview still active");
            })
            .resizeWindow(680, 410)
            .capture("clipboard-after-cancel")
            .click(FormaUi.label("Preview paste"))
            .click(FormaUi.label("Stop placing"))
            .resizeWindow(1920, 1080)
            .client("stopping from the shelf preserves the clipboard", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                if (screen.builds()
                    .clipboard() != clipboard || state(screen).pasteAnchor != null)
                    throw new AssertionError("Stopping placement changed the clipboard or left a pin");
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("only the second row undone", () -> assertRepeatRows(helper, 1))
            .awaitClient(
                "first undo finished",
                c -> {
                    if (c.screen(EditorScreen.class)
                        .builds()
                        .busy()) throw new AssertionError("Undo still busy");
                })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("both rows undone", () -> platform.assertAll(Blocks.stone))
            .succeed();
    }

    private static void assertAiming(EditorScreen screen, BlockTransform turn) {
        EditorState state = state(screen);
        if (!state.keepPlacing || state.pasteAnchor != null || !turn.equals(state.pasteTransform))
            throw new AssertionError("Expected the same turn and mirror without a pin");
    }

    private static void assertRepeatRows(GameTestHelper helper, int rows) {
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
            Block expected = Blocks.stone;
            if (x % 2 == 1 && x < 2 * rows) {
                if (z == 1) expected = Blocks.dirt;
                if (z == 3) expected = Blocks.cobblestone;
            }
            helper.assertBlockPresent(expected, x, 0, z);
        }
    }

    private static void assertPastePreview(EditorScreen screen, Map<BlockPos, BlockVariant> expected) {
        Map<BlockPos, BlockVariant> actual = screen.viewport()
            .pastePreview();
        if (!actual.equals(expected)) throw new AssertionError("Paste preview " + actual + ", expected " + expected);
        BlockPos anchor = state(screen).pasteAnchor;
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
            BlockPos pos = anchor.add(new BlockPos(x, 0, z - 1));
            boolean hidden = MoveHiding.hides(Minecraft.getMinecraft().theWorld, pos.x, pos.y, pos.z);
            if (hidden != new BlockVariant("minecraft:dirt", 0).equals(expected.get(pos))) {
                throw new AssertionError("Hidden " + hidden + " at " + pos);
            }
        }
    }

    private static void assertPastePlatform(GameTestHelper helper, boolean pasted) {
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int z = 0; z < PLATFORM_SIZE; z++) {
            Block expected = z == 4 && (x == 1 || x == 3) ? Blocks.cobblestone : Blocks.stone;
            if (pasted && x == 1 && z == 0) expected = Blocks.dirt;
            if (pasted && x == 1 && z == 1) expected = Blocks.air;
            helper.assertBlockPresent(expected, x, 0, z);
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void snapToGroundDropsAPinnedPaste(GameTestHelper helper) {
        TestPos corner = helper.absolute(0, FLOAT_HEIGHT + 3, 0);
        BlockPos pinned = new BlockPos(corner.x(), corner.y(), corner.z());
        selectFloatingBlock(helper).click(FormaUi.label("Edit"))
            .click(FormaUi.label("Copy selection"))
            .click(FormaUi.label("Edit"))
            .click(FormaUi.label("Paste clipboard"))
            .client("pin the paste above the block", c -> state(c.screen(EditorScreen.class)).pasteAnchor = pinned)
            .click(FormaUi.label("Snap to ground"))
            .awaitClient("paste rests on the platform", c -> {
                BlockPos anchor = state(c.screen(EditorScreen.class)).pasteAnchor;
                int rest = helper.absolute(0, 1, 0)
                    .y();
                if (anchor == null || anchor.y != rest)
                    throw new AssertionError("Anchor " + anchor + ", wanted y " + rest);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 900)
    public static void snapToGroundWithNothingToPlaceWarnsAndKeepsTheOffset(GameTestHelper helper) {
        TestPos at = helper.absolute(2, FLOAT_HEIGHT, 2);
        selectFloatingBlock(helper)
            .server("remove the selected block", () -> helper.setBlock(2, FLOAT_HEIGHT, 2, Blocks.air))
            .awaitClient("the client sees air", c -> {
                if (Minecraft.getMinecraft().theWorld.getBlock(at.x(), at.y(), at.z()) != Blocks.air) {
                    throw new AssertionError("Block still there");
                }
            })
            .client("switch to Move", c -> workspace(c.screen(EditorScreen.class)).selectTool(Tool.MOVE))
            .click(FormaUi.label("Snap to ground"))
            .awaitClient("a toast explains and the offset is unchanged", c -> {
                if (state(c.screen(EditorScreen.class)).moveOffset != null) throw new AssertionError("Offset moved");
                boolean shown = workspace(c.screen(EditorScreen.class)).toastTexts()
                    .stream()
                    .anyMatch(text -> text.contains("No blocks to snap · Select a region with blocks"));
                if (!shown) throw new AssertionError("No toast");
            })
            .succeed();
    }

    private static ClientScenario selectFloatingBlock(GameTestHelper helper) {
        platform(helper, Blocks.stone);
        helper.setBlock(2, FLOAT_HEIGHT, 2, Blocks.gold_block);
        helper.afterTest(() -> helper.setBlock(2, FLOAT_HEIGHT, 2, Blocks.air));
        TestPos at = helper.absolute(2, FLOAT_HEIGHT, 2);
        BlockPos block = new BlockPos(at.x(), at.y(), at.z());
        return lookingDownAtPlatform(helper).rightClick(FormaUi.block("floating block", block))
            .rightClick(FormaUi.block("floating block", block))
            .awaitClient("the floating block is selected", c -> {
                List<Cuboid> boxes = state(c.screen(EditorScreen.class)).selection.disjointSnapshot();
                if (boxes.size() != 1 || !boxes.get(0).min.equals(block) || !boxes.get(0).max.equals(block)) {
                    throw new AssertionError("Selection is " + boxes);
                }
            });
    }

    private static void platformFill(GameTestHelper helper, Block block) {
        for (int x = 0; x < PLATFORM_SIZE; x++) {
            for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, 0, z, block);
        }
    }

    @GameTest(timeoutTicks = 900)
    public static void stackAxisPreviewMatchesAppliedCells(GameTestHelper helper) {
        BlockPos pivot = Platform.pos(helper.absolute(2, 0, 2));
        BlockPos source = Platform.pos(helper.absolute(4, 1, 2));
        Map<BlockPos, BlockVariant> rotated = Map
            .of(Platform.pos(helper.absolute(2, 2, 4)), stairs(2), Platform.pos(helper.absolute(2, 4, 0)), stairs(3));
        Map<BlockPos, BlockVariant> swept = Map.of(
            Platform.pos(helper.absolute(4, 1, 3)),
            stairs(0),
            Platform.pos(helper.absolute(3, 1, 4)),
            stairs(2),
            Platform.pos(helper.absolute(2, 1, 4)),
            stairs(2));
        AtomicReference<Map<BlockPos, BlockVariant>> before = new AtomicReference<>();
        helper.afterTest(() -> {
            for (int x = 0; x < PLATFORM_SIZE; x++) for (int y = 1; y <= 4; y++) {
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, y, z, Blocks.air);
            }
        });
        platform(helper, Blocks.stone);
        helper.setBlock(4, 1, 2, Blocks.stone_stairs, 0);
        helper.setBlock(0, 3, 2, Blocks.dirt);
        lookingDownAtPlatform(helper).client("select the stairs and configure a spiral and a partial sweep", c -> {
            EditorState state = state((EditorScreen) c.screen());
            state.selection.commit(List.of(new Cuboid(source, source)), false);
            state.tool(Tool.STACK);
            state.stackCopies = 3;
            state.stackRise = 1;
            state.revolveDegrees = 90;
            boolean air = state.globalMask.air;
            c.afterTest(() -> state.globalMask.air = air);
            state.globalMask.air = true;
        })
            .click(FormaUi.label("Rotated copies"))
            .awaitClient("rotated mode needs a pin", c -> {
                EditorState state = state((EditorScreen) c.screen());
                if (state.stackMode != EditorState.StackMode.ROTATE || state.stackPivot != null) {
                    throw new AssertionError("Expected rotated copies with no axis yet");
                }
            })
            .rightClick(FormaUi.block("axis block", pivot))
            .awaitClient("spiral preview turns the stairs and skips the masked destination", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (!pivot.equals(state(screen).stackPivot))
                    throw new AssertionError("Axis was not pinned at " + pivot);
                assertStackCells(
                    rotated,
                    screen.viewport()
                        .stackPreview());
            })
            .key(Keyboard.KEY_RIGHT, '\0')
            .awaitClient("nudge shifts the axis and recomputes the spiral", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                BlockPos shifted = pivot.add(new BlockPos(-1, 0, 0));
                if (!shifted.equals(state(screen).stackPivot)) throw new AssertionError("Expected axis at " + shifted);
                if (rotated.equals(
                    screen.viewport()
                        .stackPreview()))
                    throw new AssertionError("Preview did not move");
            })
            .key(Keyboard.KEY_LEFT, '\0')
            .awaitClient("restore the original spiral", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                if (!pivot.equals(state(screen).stackPivot)) throw new AssertionError("Expected axis at " + pivot);
                assertStackCells(
                    rotated,
                    screen.viewport()
                        .stackPreview());
            })
            .capture("rotated-copies")
            .server("snapshot before stacking", () -> before.set(stackCells(helper)))
            .click(FormaUi.label("Rotate 3 copies"))
            .awaitServer("spiral matches the preview", () -> assertStackChanges(helper, before.get(), rotated))
            .click(FormaUi.label("Revolve"))
            .awaitClient("partial sweep reuses the axis and previews the arc", c -> {
                EditorScreen screen = (EditorScreen) c.screen();
                EditorState state = state(screen);
                if (state.stackMode != EditorState.StackMode.REVOLVE || !pivot.equals(state.stackPivot)) {
                    throw new AssertionError("Expected Revolve mode and the original axis");
                }
                assertStackCells(
                    swept,
                    screen.viewport()
                        .stackPreview());
            })
            .resizeWindow(680, 410)
            .capture("compact-revolve")
            .click(FormaUi.help("wheel axis", "Upright wheel around Z"))
            .awaitClient(
                "wheel orientation",
                c -> {
                    if (!state(c.screen(EditorScreen.class)).stackAxis.name()
                        .equals("Z")) throw new AssertionError("Expected Z");
                })
            .capture("upright-revolve")
            .click(FormaUi.help("horizontal axis", "Horizontal ring around Y"))
            .awaitClient(
                "original sweep restored",
                c -> assertStackCells(
                    swept,
                    c.screen(EditorScreen.class)
                        .viewport()
                        .stackPreview()))
            .resizeWindow(1920, 1080)
            .server("snapshot before revolving", () -> before.set(stackCells(helper)))
            .key(Keyboard.KEY_RETURN, '\r')
            .awaitServer("sweep matches the preview", () -> assertStackChanges(helper, before.get(), swept))
            .succeed();
    }

    private static BlockVariant stairs(int metadata) {
        return new BlockVariant("minecraft:stone_stairs", metadata);
    }

    private static Map<BlockPos, BlockVariant> stackCells(GameTestHelper helper) {
        Map<BlockPos, BlockVariant> blocks = new HashMap<>();
        WorldServer world = helper.getWorld();
        for (int x = 0; x < PLATFORM_SIZE; x++) for (int y = 1; y <= 4; y++) {
            for (int z = 0; z < PLATFORM_SIZE; z++) {
                BlockPos pos = Platform.pos(helper.absolute(x, y, z));
                Block block = world.getBlock(pos.x, pos.y, pos.z);
                blocks.put(
                    pos,
                    new BlockVariant(
                        Block.blockRegistry.getNameForObject(block),
                        world.getBlockMetadata(pos.x, pos.y, pos.z)));
            }
        }
        return blocks;
    }

    private static void assertStackChanges(GameTestHelper helper, Map<BlockPos, BlockVariant> before,
        Map<BlockPos, BlockVariant> expected) {
        Map<BlockPos, BlockVariant> changes = stackCells(helper);
        changes.entrySet()
            .removeIf(
                entry -> entry.getValue()
                    .equals(before.get(entry.getKey())));
        assertStackCells(expected, changes);
    }

    private static void assertStackCells(Map<BlockPos, BlockVariant> expected, Map<BlockPos, BlockVariant> actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected Stack cells " + expected + ", got " + actual);
    }

    private static ClientScenario selectPlatform(ClientScenario scenario, Platform platform) {
        return scenario.rightClick(FormaUi.block("first corner", platform.first))
            .rightClick(FormaUi.block("second corner", platform.last))
            .awaitClient("selection spans the platform", c -> {
                List<Cuboid> boxes = state((EditorScreen) c.screen()).selection.disjointSnapshot();
                if (boxes.size() != 1 || !boxes.get(0).min.equals(platform.first)
                    || !boxes.get(0).max.equals(platform.last)) {
                    throw new AssertionError("Selection is " + boxes);
                }
            });
    }

    private static ClientScenario type(ClientScenario scenario, String lowercaseLetters) {
        for (char letter : lowercaseLetters.toCharArray()) {
            scenario.key(Keyboard.getKeyIndex(String.valueOf(Character.toUpperCase(letter))), letter);
        }
        return scenario;
    }

    private static Platform platform(GameTestHelper helper, Block block) {
        Platform platform = new Platform(helper);
        helper.afterTest(() -> platform.fill(Blocks.air));
        platform.fill(block);
        return platform;
    }

    private static ClientScenario lookingDownAtPlatform(GameTestHelper helper) {
        TestPos feet = helper.absolute(PLATFORM_SIZE / 2, HOVER_HEIGHT, PLATFORM_SIZE / 2);
        ClientScenario scenario = ClientTest.scenario(helper)
            .server(
                "hover over the platform",
                () -> FormaUi.flyTo(helper.getWorld(), feet.x() + 0.5, feet.y(), feet.z() + 0.5, 0, LOOKING_DOWN))
            .awaitClient("player arrived and sees the platform", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                TestPos corner = helper.absolute(0, 0, 0);
                // The client player's posY is at eye height in 1.7.10; its box starts at the feet.
                if (Math.abs(mc.thePlayer.boundingBox.minY - feet.y()) > 1
                    || Math.abs(mc.thePlayer.rotationPitch - LOOKING_DOWN) > 1
                    || mc.theWorld.getBlock(corner.x(), corner.y(), corner.z()) == Blocks.air) {
                    throw new AssertionError(
                        "Player feet at " + mc.thePlayer.boundingBox.minY + " pitch " + mc.thePlayer.rotationPitch);
                }
            });
        return FormaUi.openWithoutSelection(scenario)
            .awaitClient("editor camera looks down", c -> {
                float pitch = camera((EditorScreen) c.screen()).pitch();
                if (pitch < LOOKING_DOWN - 5) throw new AssertionError("Camera pitch " + pitch);
            });
    }

    private static double distance(Object screen, BlockPos block) {
        BlockPos eye = camera((EditorScreen) screen).block();
        double dx = eye.x - block.x, dy = eye.y - block.y, dz = eye.z - block.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void assertTool(Object screen, Tool expected) {
        Tool tool = state((EditorScreen) screen).tool;
        if (tool != expected) throw new AssertionError("Expected " + expected + ", active tool is " + tool);
    }

    private static void assertFilter(Object screen, String expected) {
        String value = workspace((EditorScreen) screen).toolFilter()
            .value();
        if (!expected.equals(value)) throw new AssertionError("Filter reads '" + value + "'");
    }

    private static final class Platform {

        final GameTestHelper helper;
        final BlockPos first;
        final BlockPos last;
        final BlockPos center;

        Platform(GameTestHelper helper) {
            this.helper = helper;
            first = pos(helper.absolute(0, 0, 0));
            last = pos(helper.absolute(PLATFORM_SIZE - 1, 0, PLATFORM_SIZE - 1));
            center = pos(helper.absolute(PLATFORM_SIZE / 2, 0, PLATFORM_SIZE / 2));
        }

        void fill(Block block) {
            for (int x = 0; x < PLATFORM_SIZE; x++) {
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.setBlock(x, 0, z, block);
            }
        }

        void assertAll(Block block) {
            for (int x = 0; x < PLATFORM_SIZE; x++) {
                for (int z = 0; z < PLATFORM_SIZE; z++) helper.assertBlockPresent(block, x, 0, z);
            }
        }

        BlockPos block(int x, int z) {
            return pos(helper.absolute(x, 0, z));
        }

        /** The air cell above a platform block, where a right-clicked path pin lands. */
        BlockPos at(int x, int z) {
            return pos(helper.absolute(x, 1, z));
        }

        private static BlockPos pos(TestPos pos) {
            return new BlockPos(pos.x(), pos.y(), pos.z());
        }
    }

    @GameTest(timeoutTicks = 1200)
    public static void architectureSpiral(GameTestHelper helper) {
        architectureStaircase(helper, "spiral", Shape.Type.SPIRAL, 4);
    }

    @GameTest(timeoutTicks = 1200)
    public static void architectureSwitchback(GameTestHelper helper) {
        architectureStaircase(helper, "switchback", Shape.Type.SWITCHBACK, 8);
    }

    private static void architectureStaircase(GameTestHelper helper, String query, Shape.Type type, int count) {
        Platform platform = platform(helper, Blocks.stone);
        Shape stairs = new Shape(type, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 3, 4, 3);
        List<BlockPos> steps = stairs.blocks(platform.at(2, 2));
        type(startFacade(helper, platform), query).key(Keyboard.KEY_RETURN, '\r')
            .client("fit the stairs above the platform", c -> {
                EditorState state = state(c.screen(EditorScreen.class));
                if (state.shape.type() != type) throw new AssertionError("Expected " + type);
                state.shape = stairs;
            })
            .rightClick(FormaUi.block("anchor", platform.center))
            .awaitClient("preview the staircase", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (!platform.at(2, 2)
                    .equals(state.shapePin) || state.affected != count)
                    throw new AssertionError("Expected " + count + " steps, got " + state.affected);
                camera(screen).lookAlong(-28, 20);
                camera(screen).frame(List.of(stairs.bounds(state.shapePin)), null);
            })
            .capture("stairs-" + query)
            .click(FormaUi.label("Place shape"))
            .awaitServer("each step matches the preview", () -> {
                for (int x = 0; x < 3; x++)
                    for (int y = 0; y < 4; y++) for (int z = 0; z < 3; z++) helper.assertBlockPresent(
                        steps.contains(Platform.pos(helper.absolute(x + 1, y + 1, z + 1))) ? Blocks.stonebrick
                            : Blocks.air,
                        x + 1,
                        y + 1,
                        z + 1);
            })
            .click(FormaUi.help("toolbar undo", "Undo the last edit"))
            .awaitServer("undo clears the staircase", () -> {
                for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++)
                    for (int z = 1; z <= 3; z++) helper.assertBlockPresent(Blocks.air, x, y, z);
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 1200)
    public static void architectureProfile(GameTestHelper helper) {
        architecturePath(helper, "profile", EditorState.PathStyle.PROFILE, 10);
    }

    @GameTest(timeoutTicks = 1200)
    public static void architectureArray(GameTestHelper helper) {
        architecturePath(helper, "array", EditorState.PathStyle.ARRAY, 6);
    }

    @GameTest(timeoutTicks = 1200)
    public static void architecturePiers(GameTestHelper helper) {
        architecturePath(helper, "piers", EditorState.PathStyle.ROAD, 18);
    }

    private static void architecturePath(GameTestHelper helper, String query, EditorState.PathStyle style, int count) {
        Platform platform = platform(helper, Blocks.stone);
        Map<BlockPos, BlockVariant> preview = new HashMap<>();
        boolean bridge = style == EditorState.PathStyle.ROAD;
        ClientScenario scenario = startFacade(helper, platform).client("prepare the source blocks", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            BlockClipboard clipboard = screen.builds()
                .clipboard();
            var path = state.path;
            var deck = state.deck;
            var edge = state.deckEdge;
            var copy = state.copyStyle;
            int spacing = state.arraySpacing;
            boolean follow = state.followPath;
            state.followPath = false;
            c.afterTest(() -> {
                screen.builds()
                    .loadClipboard(clipboard);
                state.path = path;
                state.deck = deck;
                state.deckEdge = edge;
                state.copyStyle = copy;
                state.arraySpacing = spacing;
                state.followPath = follow;
            });
            state.path = new BlockPath(0, false, false);
            state.deckEdge = null;
            if (bridge) return;
            BlockPos top = new BlockPos(0, 1, style == EditorState.PathStyle.PROFILE ? 2 : 0);
            screen.builds()
                .loadClipboard(
                    new BlockClipboard(
                        top,
                        List.of(
                            new BlockClipboard.Cell(new BlockPos(0, 0, 0), STONE_BRICKS.block()),
                            new BlockClipboard.Cell(top, new BlockVariant("minecraft:planks", 1)))));
        });
        type(scenario, query).key(Keyboard.KEY_RETURN, '\r')
            .client("set a four-block span", c -> {
                EditorScreen screen = c.screen(EditorScreen.class);
                EditorState state = state(screen);
                if (state.pathStyle() != style || bridge && !state.supportedDeck())
                    throw new AssertionError("Expected " + style);
                if (bridge) state.deck = new PathDeck(1, false, 2);
                else state.arraySpacing = 2;
                BlockPos lift = new BlockPos(0, bridge ? 1 : 0, 0);
                state.addPathPoint(
                    platform.at(0, 2)
                        .add(lift));
                state.addPathPoint(
                    platform.at(4, 2)
                        .add(lift));
                camera(screen).lookAlong(-28, 20);
                camera(screen).frame(
                    List.of(
                        new Cuboid(
                            platform.first,
                            platform.at(4, 4)
                                .add(lift))),
                    null);
            });
        if (style == EditorState.PathStyle.ARRAY) scenario.click(FormaUi.label("Follow path"));
        scenario.awaitClient("review the complete preview", c -> {
            EditorScreen screen = c.screen(EditorScreen.class);
            EditorState state = state(screen);
            if (!screen.builds()
                .canPlaceShape() || state.affected != count)
                throw new AssertionError("Expected " + count + " blocks, got " + state.affected);
            preview.clear();
            preview.putAll(state.maskedDeckCells());
            if (preview.size() != count) throw new AssertionError("Incomplete preview");
        })
            .awaitServer("the preview leaves the world alone", () -> assertDeck(helper, platform, Map.of()))
            .capture("path-" + query)
            .click(FormaUi.label("Place path"))
            .awaitServer("the placed blocks match the preview", () -> assertDeck(helper, platform, preview))
            .awaitClient("placement acknowledged and pins released", c -> {
                var screen = c.screen(EditorScreen.class);
                if (state(screen).shapePinned() || !screen.builds()
                    .canRecoverResult()) throw new AssertionError("Waiting for placement receipt");
            })
            .client("undo applied path", c -> transformChord(c, Keyboard.KEY_Z, 'z'))
            .awaitServer("undo clears the entire path", () -> {
                assertDeck(helper, platform, Map.of());
                platform.assertAll(Blocks.stone);
            })
            .awaitClient("undo restores the editable path and all preview cells", c -> {
                var screen = c.screen(EditorScreen.class);
                var state = state(screen);
                if (state.revisingShape || !screen.builds()
                    .canPlaceShape() || !preview.equals(state.maskedDeckCells()))
                    throw new AssertionError("Waiting for restored path");
            })
            .succeed();
    }
}
