package com.worive.forma.client.editor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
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
record SectionRecipe(BlockClipboard source, BlockPos pin, ShapeRepeat repeat) {

    static final String PREFIX = "S1:";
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
        if (!inside(extent, new BlockPos(59999999, 4095, 59999999))) return false;
        for (Cuboid box : source.region) {
            if (box == null || !inside(box.min, extent) || !inside(box.max, extent)) return false;
        }
        Set<BlockPos> offsets = new HashSet<>();
        for (BlockClipboard.Cell cell : source.cells) {
            BlockVariant block = cell.block;
            if (!inside(cell.offset, extent) || !offsets.add(cell.offset)
                || block == null
                || block.metadata() < 0
                || block.metadata() > 15) return false;
            String name = block.registry();
            if (name.length() > 256 || name.isBlank() || name.equals("minecraft:air")) return false;
        }
        return true;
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
            out.writeShort(source.region.size());
            for (Cuboid box : source.region) {
                write(out, box.cornerA);
                write(out, box.cornerB);
            }
            out.writeShort(source.cells.size());
            Map<BlockVariant, Integer> palette = new HashMap<>();
            BlockPos previous = ZERO;
            for (BlockClipboard.Cell cell : source.cells) {
                // Consecutive cells often share a stride. Define each palette entry on first use.
                write(out, cell.offset.add(previous.times(-1)));
                previous = cell.offset;
                Integer index = palette.get(cell.block);
                if (index == null) {
                    out.writeShort(palette.size());
                    palette.put(cell.block, palette.size());
                    out.writeUTF(cell.block.registry());
                    out.writeByte(cell.block.metadata());
                } else out.writeShort(index);
                if (out.size() > MAX_BYTES || bytes.size() > BuildRequest.PlaceShape.MAX_RECIPE) return "";
            }
        } catch (IOException invalid) {
            return "";
        }
        String text = PREFIX + Base64.getEncoder()
            .encodeToString(bytes.toByteArray());
        return text.length() <= BuildRequest.PlaceShape.MAX_RECIPE ? text : "";
    }

    static SectionRecipe decode(String text) {
        if (text == null || text.length() > BuildRequest.PlaceShape.MAX_RECIPE || !text.startsWith(PREFIX)) return null;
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
                if (index == palette.size()) palette.add(new BlockVariant(in.readUTF(), in.readUnsignedByte()));
                cells.add(new BlockClipboard.Cell(offset, palette.get(index)));
            }
            SectionRecipe recipe = new SectionRecipe(new BlockClipboard(extent, cells, region), pin, repeat);
            return in.available() == 0 && recipe.valid() ? recipe : null;
        } catch (IOException | IllegalArgumentException | DataFormatException invalid) {
            return null;
        } finally {
            inflater.end();
        }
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
