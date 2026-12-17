package com.worive.forma.client.editor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.ShapeRepeat;

/** A self-contained section template. Resolve the saved variants against the current world before use. */
record SectionRecipe(BlockClipboard source, BlockPos pin, ShapeRepeat repeat,
    Map<BlockVariant, BlockVariant> substitutions, Map<BlockVariant, String> roles) {

    SectionRecipe(BlockClipboard source, BlockPos pin, ShapeRepeat repeat,
        Map<BlockVariant, BlockVariant> substitutions) {
        this(source, pin, repeat, substitutions, Map.of());
    }

    SectionRecipe(BlockClipboard source, BlockPos pin, ShapeRepeat repeat) {
        this(source, pin, repeat, Map.of());
    }

    SectionRecipe {
        substitutions = Map.copyOf(substitutions);
        roles = Map.copyOf(roles);
    }

    static final String PREFIX = "S1:";
    private static final String SUBSTITUTED = "S2:";
    private static final String ENDS = "S4:";
    private static final String NAMED = "S3:";
    private static final int MAX_CELLS = BuildSection.MAX_BLOCKS;
    private static final int MAX_BYTES = 256 * 1024;
    private static final BlockPos ZERO = new BlockPos(0, 0, 0);

    private boolean valid() {
        if (pin == null || repeat == null
            || source == null
            || source.extent == null
            || pin.x < -30000000
            || pin.x >= 30000000
            || pin.z < -30000000
            || pin.z >= 30000000
            || pin.y < 0
            || pin.y >= 4096
            || source.cells.isEmpty()
            || source.cells.size() > MAX_CELLS
            || source.blockEntities != 0
            || !source.omitted.isEmpty()
            || !source.entities.isEmpty()
            || source.region.isEmpty()
            || source.region.size() > MAX_CELLS) return false;
        BlockPos extent = source.extent;
        if ((long) repeat.low() + repeat.high() > repeat.coordinate(extent)) return false;
        if (!inside(extent, new BlockPos(59999999, 4095, 59999999))) return false;
        for (Cuboid box : source.region) {
            if (box == null || !inside(box.min, extent) || !inside(box.max, extent)) return false;
        }
        Set<BlockPos> offsets = new HashSet<>();
        for (BlockClipboard.Cell cell : source.cells) {
            if (!inside(cell.offset, extent) || !offsets.add(cell.offset) || !valid(cell.block)) return false;
        }
        for (var entry : substitutions.entrySet()) {
            if (!valid(entry.getValue()) || entry.getKey()
                .equals(entry.getValue())) return false;
        }
        for (String name : roles.values()) {
            if (name.isBlank() || !name.equals(name.strip()) || !BuildSection.validRole(name)) return false;
        }
        return true;
    }

    private static boolean valid(BlockVariant block) {
        if (block == null || block.metadata() < 0 || block.metadata() > 15) return false;
        String name = block.registry();
        return name.length() <= 256 && !name.isBlank() && !name.equals("minecraft:air");
    }

    static boolean matches(String text) {
        return text != null && (text.startsWith(PREFIX) || text.startsWith(SUBSTITUTED)
            || text.startsWith(NAMED)
            || text.startsWith(ENDS));
    }

    private static boolean inside(BlockPos pos, BlockPos extent) {
        return pos != null && pos.x >= 0
            && pos.x <= extent.x
            && pos.y >= 0
            && pos.y <= extent.y
            && pos.z >= 0
            && pos.z <= extent.z;
    }

    String encode() {
        if (!valid()) return "";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            write(out, source.extent);
            write(out, pin);
            out.writeInt(repeat.count());
            out.writeUTF(
                repeat.direction()
                    .name());
            out.writeInt(repeat.gap());
            out.writeInt(repeat.opening());
            if (repeat.fixedEnds()) {
                out.writeInt(repeat.low());
                out.writeInt(repeat.high());
            }
            out.writeShort(source.region.size());
            for (Cuboid box : source.region) {
                write(out, box.cornerA);
                write(out, box.cornerB);
            }
            out.writeShort(source.cells.size());
            Map<BlockVariant, Integer> palette = new LinkedHashMap<>();
            BlockPos previous = ZERO;
            for (BlockClipboard.Cell cell : source.cells) {
                // Consecutive cells often share a stride. Define each palette entry on first use.
                write(out, cell.offset.add(previous.times(-1)));
                previous = cell.offset;
                Integer index = palette.get(cell.block);
                if (index == null) {
                    out.writeShort(palette.size());
                    palette.put(cell.block, palette.size());
                    write(out, cell.block);
                } else out.writeShort(index);
                if (out.size() > MAX_BYTES || bytes.size() > BuildRequest.PlaceShape.MAX_RECIPE) return "";
            }
            if (repeat.fixedEnds() || !substitutions.isEmpty() || !roles.isEmpty()) {
                // S2 appends replacements in original palette order, keeping merges and swaps reversible.
                if (!palette.keySet()
                    .containsAll(substitutions.keySet())) return "";
                out.writeShort(substitutions.size());
                for (var entry : palette.entrySet()) {
                    BlockVariant replacement = substitutions.get(entry.getKey());
                    if (replacement == null) continue;
                    out.writeShort(entry.getValue());
                    write(out, replacement);
                    if (out.size() > MAX_BYTES) return "";
                }
            }
            if (repeat.fixedEnds() || !roles.isEmpty()) {
                // S3 retains the S2 table (possibly empty), then names original palette entries.
                if (!palette.keySet()
                    .containsAll(roles.keySet())) return "";
                out.writeShort(roles.size());
                for (var entry : palette.entrySet()) {
                    String name = roles.get(entry.getKey());
                    if (name == null) continue;
                    out.writeShort(entry.getValue());
                    out.writeUTF(name);
                    if (out.size() > MAX_BYTES) return "";
                }
            }
        } catch (IOException invalid) {
            return "";
        }
        String prefix = repeat.fixedEnds() ? ENDS
            : !roles.isEmpty() ? NAMED : substitutions.isEmpty() ? PREFIX : SUBSTITUTED;
        String text = prefix + Base64.getEncoder()
            .encodeToString(bytes.toByteArray());
        return text.length() <= BuildRequest.PlaceShape.MAX_RECIPE ? text : "";
    }

    static SectionRecipe decode(String text) {
        if (!matches(text) || text.length() > BuildRequest.PlaceShape.MAX_RECIPE) return null;
        Inflater inflater = new Inflater();
        try {
            String payload = text.substring(PREFIX.length());
            byte[] compressed = Base64.getDecoder()
                .decode(payload);
            if (!Base64.getEncoder()
                .encodeToString(compressed)
                .equals(payload)) return null;
            inflater.setInput(compressed);
            byte[] bytes = new byte[MAX_BYTES + 1];
            int length = inflater.inflate(bytes);
            if (length > MAX_BYTES || !inflater.finished() || inflater.getRemaining() != 0) return null;
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes, 0, length));
            BlockPos extent = read(in), pin = read(in);
            ShapeRepeat repeat = new ShapeRepeat(
                in.readInt(),
                ShapeRepeat.Direction.valueOf(in.readUTF()),
                in.readInt(),
                in.readInt());
            boolean ends = text.startsWith(ENDS);
            if (ends) {
                repeat = repeat.ends(in.readInt(), in.readInt());
                if (!repeat.fixedEnds()) return null;
            }
            int boxes = in.readUnsignedShort();
            if (boxes == 0 || boxes > MAX_CELLS) return null;
            List<Cuboid> region = new ArrayList<>(boxes);
            for (int i = 0; i < boxes; i++) region.add(new Cuboid(read(in), read(in)));
            int count = in.readUnsignedShort();
            if (count == 0 || count > MAX_CELLS) return null;
            List<BlockClipboard.Cell> cells = new ArrayList<>(count);
            List<BlockVariant> palette = new ArrayList<>();
            BlockPos offset = ZERO;
            for (int i = 0; i < count; i++) {
                offset = offset.add(read(in));
                int index = in.readUnsignedShort();
                if (index > palette.size()) return null;
                if (index == palette.size()) palette.add(readVariant(in));
                cells.add(new BlockClipboard.Cell(offset, palette.get(index)));
            }
            Map<BlockVariant, BlockVariant> substitutions = new LinkedHashMap<>();
            boolean named = ends || text.startsWith(NAMED);
            if (named || text.startsWith(SUBSTITUTED)) {
                int size = in.readUnsignedShort();
                if (!named && size == 0 || size > palette.size() || new HashSet<>(palette).size() != palette.size())
                    return null;
                int previous = -1;
                for (int i = 0; i < size; i++) {
                    int index = in.readUnsignedShort();
                    if (index <= previous || index >= palette.size()) return null;
                    substitutions.put(palette.get(index), readVariant(in));
                    previous = index;
                }
            }
            Map<BlockVariant, String> roles = new LinkedHashMap<>();
            if (named) {
                int size = in.readUnsignedShort();
                if (!ends && size == 0 || size > palette.size()) return null;
                int previous = -1;
                for (int i = 0; i < size; i++) {
                    int index = in.readUnsignedShort();
                    if (index <= previous || index >= palette.size()) return null;
                    roles.put(palette.get(index), in.readUTF());
                    previous = index;
                }
            }
            SectionRecipe recipe = new SectionRecipe(
                new BlockClipboard(extent, cells, region),
                pin,
                repeat,
                substitutions,
                roles);
            return in.available() == 0 && recipe.valid() ? recipe : null;
        } catch (IOException | IllegalArgumentException | DataFormatException invalid) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static void write(DataOutputStream out, BlockVariant block) throws IOException {
        out.writeUTF(block.registry());
        out.writeByte(block.metadata());
    }

    private static BlockVariant readVariant(DataInputStream in) throws IOException {
        return new BlockVariant(in.readUTF(), in.readUnsignedByte());
    }

    private static void write(DataOutputStream out, BlockPos pos) throws IOException {
        out.writeInt(pos.x);
        out.writeInt(pos.y);
        out.writeInt(pos.z);
    }

    private static BlockPos read(DataInputStream in) throws IOException {
        return new BlockPos(in.readInt(), in.readInt(), in.readInt());
    }
}
