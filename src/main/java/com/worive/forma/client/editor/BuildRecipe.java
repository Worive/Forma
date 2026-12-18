package com.worive.forma.client.editor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.worive.forma.client.editor.EditorState.PathPin;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildTimeline.Design;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.GridRotation;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.Symmetry;

/** Reusable tool settings plus the actual control points. Server terrain snapshots never enter the recipe. */
final class BuildRecipe {

    // Version 2 extends the shape preset with optional repetition. Pins and paths retain their original format.
    private static final int VERSION = 2;
    // Closed paths use the same pin payload. Older readers must not reopen them as open paths.
    private static final int CLOSED_PATH = 3;

    private BuildRecipe() {}

    // Keep the protected world coordinates even when a group shrinks past its opening.
    private static final String DETACHED = "D1:";

    static String encode(EditorState state, int worldHeight) {
        String body = encodeBody(state, worldHeight);
        Cuboid box = state.detached;
        if (box == null || body.isEmpty()) return body;
        String text = DETACHED + box.min.x
            + ","
            + box.min.y
            + ","
            + box.min.z
            + ","
            + box.max.x
            + ","
            + box.max.y
            + ","
            + box.max.z
            + ":"
            + body;
        return text.length() <= BuildRequest.PlaceShape.MAX_RECIPE ? text : "";
    }

    private static String encodeBody(EditorState state, int worldHeight) {
        if (state.clipsShape() && state.selection.count() > 0) return "";
        if (!state.repeatProblem(state.shapePin, worldHeight)
            .isEmpty()) return "";
        if (state.editingSection()) return new SectionRecipe(
            state.section()
                .source(),
            state.shapePin,
            state.shapeRepeat,
            state.section()
                .substitutions(),
            state.section()
                .roles()).encode();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(state.pathMode && state.path.closed() ? CLOSED_PATH : VERSION);
            out.writeUTF(ToolPreset.capture(state));
            BlockTransform turn = state.shapeTurn;
            if (turn.angled()) out.writeByte(0);
            out.writeByte(turn.x());
            out.writeByte(turn.y());
            out.writeByte(turn.z());
            if (turn.angled()) {
                GridRotation angles = turn.rotation();
                out.writeInt(
                    angles.x()
                        .micros());
                out.writeInt(
                    angles.y()
                        .micros());
                out.writeInt(
                    angles.z()
                        .micros());
            }
            out.writeByte(state.symmetry.axes());
            if (state.symmetry.active()) write(out, state.symmetry.sums());
            if (state.pathMode) {
                out.writeByte(state.pathPoints.size());
                out.writeByte(state.focusedPin);
                for (PathPin pin : state.pathPoints) {
                    write(out, pin.pos());
                    out.writeInt(pin.radius());
                    out.writeInt(pin.incoming());
                    out.writeInt(pin.outgoing());
                    out.writeBoolean(pin.material() != null);
                    if (pin.material() != null) {
                        out.writeUTF(pin.material().registry);
                        out.writeByte(pin.material().metadata);
                    }
                }
            } else write(out, state.shapePin);
        } catch (IOException invalid) {
            return "";
        }
        String text = Base64.getEncoder()
            .encodeToString(bytes.toByteArray());
        return text.length() <= BuildRequest.PlaceShape.MAX_RECIPE ? text : "";
    }

    private static void write(DataOutputStream out, BlockPos pos) throws IOException {
        out.writeInt(pos.x);
        out.writeInt(pos.y);
        out.writeInt(pos.z);
    }

    private static BlockPos read(DataInputStream in) throws IOException {
        int x = in.readInt(), y = in.readInt(), z = in.readInt();
        if (Math.abs((long) x) > 60000000 || Math.abs((long) z) > 60000000 || y < -1024 || y > 4096)
            throw new IOException("Invalid control point");
        return new BlockPos(x, y, z);
    }

    static ShapeDraft sectionDraft(BlockClipboard source, BlockPos pin, ShapeRepeat repeat, List<Material> materials,
        int height, Set<BlockPos> air) {
        return sectionDraft(new BuildSection(source), pin, repeat, materials, height, air);
    }

    static ShapeDraft sectionDraft(BuildSection section, BlockPos pin, ShapeRepeat repeat, List<Material> materials,
        int height, Set<BlockPos> air) {
        Set<BlockVariant> needed = new HashSet<>(
            section.counts()
                .keySet());
        needed.addAll(
            section.substitutions()
                .values());
        for (Material material : materials) if (!material.blockEntity) needed.remove(material.block());
        if (!needed.isEmpty()) throw new IllegalArgumentException(
            "Unavailable section block · " + needed.iterator()
                .next()
                .registry());
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setSection(section);
        state.shapePin = pin;
        state.shapeRepeat = repeat;
        String problem = state.repeatProblem(pin, height);
        if (!problem.isEmpty()) throw new IllegalArgumentException(problem);
        return new ShapeDraft(state, air);
    }

    static ShapeDraft decode(Design model, List<Material> materials, int worldHeight) {
        if (model.recipe()
            .length() > BuildRequest.PlaceShape.MAX_RECIPE) return null;
        if (!model.recipe()
            .startsWith(DETACHED)) return decodeBody(model, materials, worldHeight);
        int end = model.recipe()
            .indexOf(':', DETACHED.length());
        if (end < 0 || end > 80) return null;
        String[] parts = model.recipe()
            .substring(DETACHED.length(), end)
            .split(",", -1);
        if (parts.length != 6) return null;
        int[] p = new int[6];
        try {
            for (int i = 0; i < 6; i++) {
                p[i] = Integer.parseInt(parts[i]);
                if (i % 3 == 1 ? p[i] < 0 || p[i] >= worldHeight : p[i] < -30000000 || p[i] >= 30000000) return null;
            }
        } catch (NumberFormatException invalid) {
            return null;
        }
        ShapeDraft draft = decodeBody(
            new Design(
                model.id(),
                model.recipe()
                    .substring(end + 1),
                model.air()),
            materials,
            worldHeight);
        if (draft == null || draft.pathMode()) return null;
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        draft.restore(state);
        state.openedGroup = true;
        state.detached = new Cuboid(new BlockPos(p[0], p[1], p[2]), new BlockPos(p[3], p[4], p[5]));
        if (!state.repeatProblem(state.shapePin, worldHeight)
            .isEmpty()) return null;
        return new ShapeDraft(state, draft.air());
    }

    private static ShapeDraft decodeBody(Design model, List<Material> materials, int worldHeight) {
        if (SectionRecipe.matches(model.recipe())) {
            SectionRecipe recipe = SectionRecipe.decode(model.recipe());
            if (recipe == null) return null;
            try {
                return sectionDraft(
                    new BuildSection(recipe.source()).withMaterials(recipe.substitutions())
                        .withRoles(recipe.roles()),
                    recipe.pin(),
                    recipe.repeat(),
                    materials,
                    worldHeight,
                    Set.copyOf(model.air()));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        try (DataInputStream in = new DataInputStream(
            new ByteArrayInputStream(
                Base64.getDecoder()
                    .decode(model.recipe())))) {
            int version = in.readUnsignedByte();
            if (version != 1 && version != VERSION && version != CLOSED_PATH) return null;
            EditorState state = new EditorState();
            state.tool(Tool.SHAPE);
            if (ToolPreset.apply(in.readUTF(), state, materials) != Tool.SHAPE || state.material == null) return null;
            if (version == CLOSED_PATH) {
                if (!state.pathMode || state.path.surface() != null) return null;
                state.path = state.path.withClosed(true);
            }
            if (version == 1 && !ShapeRepeat.SINGLE.equals(state.shapeRepeat)) return null;
            int x = in.readByte();
            boolean angled = x == 0;
            if (angled) x = in.readByte();
            int y = in.readByte(), z = in.readByte();
            if (Math.abs(x) > 3 || Math.abs(y) > 3 || Math.abs(z) > 3) return null;
            state.shapeTurn = angled
                ? new BlockTransform(x, y, z, new GridRotation(in.readInt(), in.readInt(), in.readInt()))
                : new BlockTransform(x, y, z);
            int planes = in.readUnsignedByte();
            if (planes > 7) return null;
            if (planes != 0) state.symmetry = new Symmetry(read(in), planes);
            if (!state.pathMode) state.shapePin = read(in);
            else {
                int count = in.readUnsignedByte();
                state.focusedPin = in.readByte();
                if (count < 2 || count > BlockPath.MAX_POINTS || state.focusedPin < -1 || state.focusedPin >= count)
                    return null;
                List<PathPin> points = new ArrayList<>();
                List<BlockPos> coords = new ArrayList<>();
                var surface = state.path.surface();
                for (int i = 0; i < count; i++) {
                    BlockPos point = read(in);
                    // Profiles may share an endpoint. accepts below still checks the full length across the join.
                    int start = surface != null && i >= surface.split() ? surface.split() : 0;
                    if (!BlockPath.canAppend(coords.subList(start, i), point)) return null;
                    coords.add(point);
                    BlockPath.Pin geometry = new BlockPath.Pin(point, in.readInt(), in.readInt(), in.readInt());
                    Material local = in.readBoolean()
                        ? ToolPreset.resolve(materials, in.readUTF(), in.readUnsignedByte())
                        : null;
                    points.add(new PathPin(point, geometry.radius(), local, geometry.incoming(), geometry.outgoing()));
                }
                if (!state.path.accepts(coords)) return null;
                state.pathPoints = List.copyOf(points);
                if (!state.shapeReady()) return null;
            }
            if (in.available() != 0 || !state.repeatProblem(state.shapePin, worldHeight)
                .isEmpty()) return null;
            if (state.clipsShape()) state.toggleShapeClipping();
            return new ShapeDraft(state, Set.copyOf(model.air()));
        } catch (IOException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
