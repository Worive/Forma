package com.worive.forma.common.api;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.GridRotation;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

/** Explicit wire schema for Forma's editing protocol. Keep existing tags and field order within a protocol version. */
public final class EditCodec {

    /** Maximum length of a single wire list, including clipboard cells or omitted positions. */
    public static final int MAX_ITEMS = 262_144;
    /** Largest selection or clipboard volume that can be sent in one edit. */
    public static final long MAX_VOLUME = 1_048_576;
    private static final int MAX_DATA = 262_144;

    private EditCodec() {}

    @FunctionalInterface
    private interface Write<T> {

        void run(T value) throws IOException;
    }

    @FunctionalInterface
    private interface Read<T> {

        T run() throws IOException;
    }

    public static final class Writer {

        private final DataOutputStream out;

        public Writer(DataOutputStream out) {
            this.out = out;
        }

        public void request(BuildRequest request) throws IOException {
            switch (request) {
                case BuildRequest.Recolor value -> {
                    boolean parts = value.rows().stream().anyMatch(BuildRequest.Recolor.Row::parts);
                    out.writeByte(parts ? 49 : 48);
                    list(value.rows(), row -> {
                        variant(row.source());
                        variant(row.target());
                        if (parts) out.writeBoolean(row.parts());
                        list(row.positions(), this::pos);
                    });
                }
                case BuildRequest.Fill value -> {
                    out.writeByte(1);
                    list(value.selection(), this::box);
                    pattern(value.pattern());
                    ordinal(value.mode());
                }
                case BuildRequest.Replace value -> {
                    out.writeByte(value.paired() ? 45 : 2);
                    list(value.selection(), this::box);
                    list(value.sources(), this::maskEntry);
                    pattern(value.pattern());
                    out.writeBoolean(value.keepOrientation());
                }
                case BuildRequest.Erase value -> {
                    out.writeByte(3);
                    list(value.selection(), this::box);
                    pos(value.target());
                    out.writeInt(value.radius());
                    ordinal(value.mode());
                    variant(value.filter());
                    out.writeInt(value.height());
                }
                case BuildRequest.Flood value -> {
                    out.writeByte(4);
                    pos(value.seed());
                    out.writeInt(value.radius());
                    out.writeInt(value.depth());
                    ordinal(value.mode());
                    material(value.material());
                }
                case BuildRequest.Liquids value -> {
                    out.writeByte(5);
                    list(value.selection(), this::box);
                    pos(value.seed());
                    out.writeInt(value.radius());
                    out.writeInt(value.depth());
                    ordinal(value.mode());
                    out.writeBoolean(value.removeFlowing());
                }
                case BuildRequest.Waterfall value -> {
                    out.writeByte(6);
                    pos(value.top());
                    out.writeInt(value.length());
                    out.writeBoolean(value.lava());
                }
                case BuildRequest.Surface value -> {
                    out.writeByte(7);
                    list(value.selection(), this::box);
                    pos(value.seed());
                    out.writeInt(value.radius());
                    out.writeInt(value.depth());
                    ordinal(value.mode());
                }
                case BuildRequest.Vegetation value -> {
                    out.writeByte(8);
                    list(value.selection(), this::box);
                    ordinal(value.plant());
                    out.writeInt(value.density());
                    out.writeLong(value.seed());
                }
                case BuildRequest.ScatterSchematics value -> {
                    out.writeByte(9);
                    list(value.selection(), this::box);
                    list(value.sources(), this::clipboard);
                    scatter(value.settings());
                    out.writeBoolean(value.foundation());
                    ordinal(value.entities());
                }
                case BuildRequest.Relight value -> {
                    out.writeByte(10);
                    list(value.selection(), this::box);
                    ordinal(value.channel());
                    out.writeInt(value.level());
                }
                case BuildRequest.Settle value -> {
                    out.writeByte(11);
                    list(value.selection(), this::box);
                }
                case BuildRequest.RemoveFloatingTrees value -> {
                    out.writeByte(12);
                    list(value.selection(), this::box);
                }
                case BuildRequest.RemoveUnsupported value -> {
                    out.writeByte(13);
                    list(value.selection(), this::box);
                }
                case BuildRequest.SmoothSelection value -> {
                    out.writeByte(14);
                    list(value.selection(), this::box);
                    out.writeInt(value.passes());
                    out.writeBoolean(value.naturalOnly());
                    ordinal(value.intent());
                }
                case BuildRequest.SettleAfter value -> {
                    out.writeByte(15);
                    request(value.edit());
                }
                case BuildRequest.Masked value -> {
                    BlockMask mask = value.mask();
                    boolean reserved = !mask.reserved().isEmpty();
                    boolean terrain = reserved || mask.slope() != BlockMask.Slope.ANY || mask.proximity() != null;
                    boolean extended = terrain || mask.skipDevices() || mask.face() != BlockMask.Face.ANY;
                    out.writeByte(reserved ? 60 : terrain ? 53 : extended ? 52 : mask.anyNeighbor() ? 46 : 16);
                    request(value.edit());
                    if (extended) {
                        out.writeBoolean(mask.anyNeighbor());
                        out.writeByte(mask.face().ordinal());
                        out.writeBoolean(mask.skipDevices());
                    }
                    if (terrain) {
                        ordinal(mask.slope());
                        BlockMask.Proximity proximity = mask.proximity();
                        out.writeByte(proximity == null ? 0 : proximity.radius());
                        if (proximity != null) {
                            out.writeBoolean(proximity.avoid());
                            list(proximity.entries(), this::maskEntry);
                        }
                    }
                    if (reserved) {
                        out.writeByte(mask.reserved().size());
                        for (BlockMask.Reserved box : mask.reserved()) {
                            pos(box.min());
                            pos(box.max());
                        }
                    }
                    mask(mask);
                }
                case BuildRequest.Copy value -> {
                    out.writeByte(17);
                    list(value.selection(), this::box);
                }
                case BuildRequest.Hollow value -> {
                    out.writeByte(18);
                    list(value.selection(), this::box);
                    out.writeInt(value.thickness());
                    material(value.material());
                }
                case BuildRequest.Paste value -> {
                    out.writeByte(value.reviewedClears() != null ? 61 : value.emptyOnly() ? 47 : 19);
                    clipboard(value.clipboard());
                    pos(value.anchor());
                    transform(value.transform());
                    out.writeBoolean(value.pasteAir());
                    ordinal(value.blockEntities());
                    ordinal(value.entities());
                    if (value.reviewedClears() != null) map(value.reviewedClears(), this::pos, this::variant);
                }
                case BuildRequest.Stack value -> {
                    out.writeByte(value.distributed() ? 34 : 20);
                    list(value.selection(), this::box);
                    pos(value.offset());
                    out.writeInt(value.copies());
                    out.writeBoolean(value.bothSides());
                    out.writeBoolean(value.skipAir());
                    ordinal(value.blockEntities());
                    ordinal(value.entities());
                }
                case BuildRequest.StackAround value -> {
                    out.writeByte(value.axis() == Revolve.Axis.Y ? 21 : 55);
                    list(value.selection(), this::box);
                    pos(value.pivot());
                    out.writeBoolean(value.sweep());
                    out.writeInt(value.copies());
                    out.writeInt(value.rise());
                    out.writeInt(value.degrees());
                    out.writeBoolean(value.skipAir());
                    ordinal(value.blockEntities());
                    if (value.axis() != Revolve.Axis.Y) ordinal(value.axis());
                }
                case BuildRequest.Move value -> {
                    out.writeByte(22);
                    list(value.selection(), this::box);
                    pos(value.offset());
                    transform(value.transform());
                    out.writeBoolean(value.skipAir());
                    ordinal(value.blockEntities());
                    ordinal(value.entities());
                }
                case BuildRequest.DetachSection value -> {
                    out.writeByte(50);
                    out.writeLong(value.revisionOf());
                    out.writeLong(value.shapeId());
                    string(value.recipe());
                    list(value.detached(), this::pos);
                }
                case BuildRequest.PlaceShape value -> {
                    boolean editable = value.revise() || value.shapeId() != 0;
                    out.writeByte(editable ? 32 : 23);
                    list(value.blocks(), this::pos);
                    material(value.material());
                    map(value.variants(), this::pos, this::variant);
                    if (editable) {
                        out.writeLong(value.revisionOf());
                        out.writeLong(value.shapeId());
                        string(value.recipe());
                    }
                }
                case BuildRequest.PaintStroke value -> {
                    out.writeByte(value.volume() ? 62 : 24);
                    set(value.blocks(), this::pos);
                    pattern(value.pattern());
                    out.writeBoolean(value.includeBuried());
                }
                case BuildRequest.Sculpt value -> {
                    // Older peers must reject unsupported curves before applying an edit with a different footprint.
                    boolean tapered = value.taper() != Terrain.FULL_TAPER;
                    boolean custom = tapered || value.falloff() != Terrain.Falloff.ROUND;
                    out.writeByte(tapered ? 54 : custom ? 35 : 25);
                    list(value.dabs(), this::pos);
                    out.writeInt(value.size());
                    ordinal(value.footprint());
                    ordinal(value.mode());
                    out.writeInt(value.strength());
                    out.writeBoolean(value.naturalOnly());
                    list(value.mask(), this::box);
                    ordinal(value.intent());
                    symmetry(value.symmetry());
                    if (custom) ordinal(value.falloff());
                    if (tapered) out.writeByte(value.taper());
                }
                case BuildRequest.Formula value -> {
                    out.writeByte(26);
                    list(value.selection(), this::box);
                    ordinal(value.mode());
                    string(value.expression());
                    ordinal(value.coordinates());
                    out.writeBoolean(value.hollow());
                    pattern(value.pattern());
                    list(value.dabs(), this::pos);
                    out.writeInt(value.size());
                    ordinal(value.footprint());
                    distort(value.distort());
                }
                case BuildRequest.SetBiome value -> {
                    out.writeByte(27);
                    list(value.selection(), this::box);
                    out.writeInt(value.biome());
                    string(value.expression());
                    ordinal(value.coordinates());
                }
                case BuildRequest.Regenerate value -> {
                    out.writeByte(28);
                    list(value.selection(), this::box);
                }
                case BuildRequest.Cleanup value -> {
                    out.writeByte(29);
                    list(value.selection(), this::box);
                    set(value.kinds(), item -> ordinal(item));
                }
                case BuildRequest.SavedBuilds value -> {
                    if(value.at()==null){
                        out.writeByte(33);
                        out.writeLong(value.id());
                    }else{
                        out.writeByte(51);
                        pos(value.at());
                    }
                }
                case BuildRequest.ClearHistory value -> {
                    out.writeByte(30);
                }
                case BuildRequest.Navigate value -> {
                    out.writeByte(31);
                    out.writeInt(value.target());
                }
            }
        }

        private void material(BuildRequest.Material value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            variant(value.block());
            string(value.name());
        }

        private void variant(BlockVariant value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            string(value.registry());
            out.writeInt(value.metadata());
        }

        private void maskEntry(BlockMask.Entry value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            variant(value.block());
            out.writeBoolean(value.anyMetadata());
        }

        private void mask(BlockMask value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            out.writeBoolean(value.except());
            list(value.blocks(), this::maskEntry);
            out.writeBoolean(value.air());
            out.writeBoolean(value.solid());
            out.writeBoolean(value.surface());
            integer(value.minY());
            integer(value.maxY());
            list(value.above(), this::maskEntry);
            list(value.below(), this::maskEntry);
            list(value.touching(), this::maskEntry);
            out.writeBoolean(value.sky());
        }

        private void scatter(Scatter.Settings value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            out.writeInt(value.density());
            out.writeInt(value.spacing());
            out.writeBoolean(value.turn());
            out.writeBoolean(value.mirror());
            out.writeLong(value.seed());
        }

        private void transform(BlockTransform value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            if (value.angled()) out.writeInt(0);
            out.writeInt(value.x());
            out.writeInt(value.y());
            out.writeInt(value.z());
            if (value.angled()) {
                GridRotation angles = value.rotation();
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
        }

        private void symmetry(Symmetry value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            pos(value.sums());
            out.writeInt(value.axes());
        }

        private void distort(Distort value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            out.writeInt(value.scale());
            out.writeInt(value.strength());
            out.writeInt(value.seed());
        }

        private void pattern(OutputPattern value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            list(value.entries(), this::outputEntry);
            out.writeLong(value.seed());
            layout(value.layout());
        }

        private void outputEntry(OutputPattern.Entry value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            material(value.material());
            out.writeInt(value.weight());
        }

        public void properties(WorldProperties value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            out.writeInt(value.time());
            out.writeBoolean(value.frozen());
            ordinal(value.weather());
            out.writeBoolean(value.weatherStopped());
            out.writeBoolean(value.environmentDisabled());
            out.writeBoolean(value.gravityStopped());
            out.writeBoolean(value.flowStopped());
            out.writeBoolean(value.fireStopped());
            out.writeInt(value.randomTickSpeed());
        }

        public void result(BuildResult result) throws IOException {
            string(result.message());
            BuildTimeline timeline = result.timeline();
            list(timeline.entries, entry -> {
                string(entry.label);
                out.writeInt(entry.blocks);
                out.writeInt(entry.entities);
                box(entry.bounds);
            });
            out.writeInt(timeline.position);
            out.writeInt(
                timeline.interrupted() ? timeline.interruptedRedo() ? timeline.position : timeline.position - 1 : -1);
            list(timeline.designs, design -> {
                out.writeLong(design.id());
                string(design.recipe());
                list(design.air(), this::pos);
            });
            clipboard(result.clipboard());
            out.writeBoolean(result.placementChanged());
            ordinal(result.outcome());
            // Optional suffix. Older clients stop at the outcome and still show the coordinates in the message.
            if (result.conflict() != null) pos(result.conflict());
        }

        private void pos(BlockPos value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            out.writeInt(value.x);
            out.writeInt(value.y);
            out.writeInt(value.z);
        }

        private void box(Cuboid value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            pos(value.cornerA);
            pos(value.cornerB);
        }

        private void layout(OutputPattern.Layout value) throws IOException {
            switch (value) {
                case OutputPattern.Uniform uniform -> out.writeByte(0);
                case OutputPattern.Clustered clustered -> {
                    out.writeByte(1);
                    out.writeInt(clustered.scale());
                }
                case OutputPattern.Depth depth -> {
                    out.writeByte(3);
                    out.writeInt(depth.scale());
                }
                case OutputPattern.Wear wear -> {
                    out.writeByte(4);
                    out.writeInt(wear.scale());
                }
                case OutputPattern.Shade shade -> {
                    out.writeByte(6);
                    out.writeInt(shade.strength());
                }
                case OutputPattern.Occlusion occlusion -> {
                    out.writeByte(7);
                    out.writeInt(occlusion.strength());
                }
                case OutputPattern.Damp damp -> {
                    out.writeByte(5);
                    out.writeInt(damp.height());
                    out.writeInt(damp.strength());
                }
                case OutputPattern.Gradient gradient -> {
                    out.writeByte(2);
                    pos(gradient.from());
                    pos(gradient.to());
                    out.writeBoolean(gradient.spherical());
                    out.writeInt(gradient.dither());
                }
            }
        }

        private void clipboard(BlockClipboard value) throws IOException {
            out.writeBoolean(value != null);
            if (value == null) return;
            pos(value.extent);
            list(value.cells, cell -> {
                pos(cell.offset);
                variant(cell.block);
                bytes(cell.data);
            });
            list(value.region, this::box);
            set(value.omitted, this::pos);
            list(value.entities, entity -> {
                out.writeDouble(entity.x());
                out.writeDouble(entity.y());
                out.writeDouble(entity.z());
                bytes(entity.data());
            });
        }

        private void bytes(byte[] value) throws IOException {
            out.writeInt(value == null ? -1 : value.length);
            if (value == null) return;
            if (value.length > MAX_DATA) throw new IOException("Block entity data exceeds Forma's network limit");
            out.write(value);
        }

        private void string(String value) throws IOException {
            out.writeUTF(value);
        }

        private void integer(Integer value) throws IOException {
            out.writeBoolean(value != null);
            if (value != null) out.writeInt(value);
        }

        private void ordinal(Enum<?> value) throws IOException {
            out.writeByte(value.ordinal());
        }

        private <T> void list(List<T> values, Write<T> write) throws IOException {
            count(values.size());
            for (T value : values) write.run(value);
        }

        private <T> void set(Set<T> values, Write<T> write) throws IOException {
            count(values.size());
            for (T value : values) write.run(value);
        }

        private <K, V> void map(Map<K, V> values, Write<K> key, Write<V> value) throws IOException {
            count(values.size());
            for (Map.Entry<K, V> entry : values.entrySet()) {
                key.run(entry.getKey());
                value.run(entry.getValue());
            }
        }

        private void count(int count) throws IOException {
            if (count > MAX_ITEMS) throw new IOException("Edit exceeds Forma's network limit");
            out.writeInt(count);
        }
    }

    public static final class Reader {

        private final DataInputStream in;
        private int depth;
        private long volume;

        public Reader(DataInputStream in) {
            this.in = in;
        }

        private int taper() throws IOException {
            int value = in.readUnsignedByte();
            if (value < 1 || value > Terrain.FULL_TAPER) throw new IOException("Invalid brush taper");
            return value;
        }

        public BuildRequest request() throws IOException {
            if (++depth > 3) throw new IOException("Too many edit wrappers");
            try {
                int tag = in.readUnsignedByte();
                return switch (tag) {
                    case 48, 49 -> {
                        int remaining = MAX_ITEMS;
                        int rows = count();
                        List<BuildRequest.Recolor.Row> changes = new ArrayList<>();
                        for (int i = 0; i < rows; i++) {
                            BlockVariant source = variant(), target = variant();
                            boolean parts = tag == 49 && in.readBoolean();
                            int size = count();
                            if ((remaining -= size) < 0) throw new IOException("Too many recolor positions");
                            List<BlockPos> positions = new ArrayList<>(size);
                            for (int j = 0; j < size; j++) {
                                BlockPos point = pos();
                                if (point == null) throw new IOException("Missing recolor position");
                                positions.add(point);
                            }
                            changes.add(new BuildRequest.Recolor.Row(source, target, positions, parts));
                        }
                        yield new BuildRequest.Recolor(changes);
                    }
                    case 1 -> new BuildRequest.Fill(
                        list(this::box),
                        pattern(),
                        ordinal(BuildRequest.Fill.Mode.values()));
                    case 2, 45 -> new BuildRequest.Replace(
                        list(this::box),
                        list(this::maskEntry),
                        pattern(),
                        in.readBoolean(),
                        tag == 45);
                    case 3 -> new BuildRequest.Erase(
                        list(this::box),
                        pos(),
                        in.readInt(),
                        ordinal(BuildRequest.Erase.Mode.values()),
                        variant(),
                        in.readInt());
                    case 4 -> new BuildRequest.Flood(
                        pos(),
                        in.readInt(),
                        in.readInt(),
                        ordinal(BuildRequest.Flood.Mode.values()),
                        material());
                    case 5 -> new BuildRequest.Liquids(
                        list(this::box),
                        pos(),
                        in.readInt(),
                        in.readInt(),
                        ordinal(BuildRequest.Liquids.Mode.values()),
                        in.readBoolean());
                    case 6 -> new BuildRequest.Waterfall(pos(), in.readInt(), in.readBoolean());
                    case 7 -> new BuildRequest.Surface(
                        list(this::box),
                        pos(),
                        in.readInt(),
                        in.readInt(),
                        ordinal(BuildRequest.Surface.Mode.values()));
                    case 8 -> new BuildRequest.Vegetation(
                        list(this::box),
                        ordinal(BuildRequest.Vegetation.Plant.values()),
                        in.readInt(),
                        in.readLong());
                    case 9 -> new BuildRequest.ScatterSchematics(
                        list(this::box),
                        list(this::clipboard),
                        scatter(),
                        in.readBoolean(),
                        ordinal(BuildRequest.Entities.values()));
                    case 10 -> new BuildRequest.Relight(
                        list(this::box),
                        ordinal(BuildRequest.Relight.Channel.values()),
                        in.readInt());
                    case 11 -> new BuildRequest.Settle(list(this::box));
                    case 12 -> new BuildRequest.RemoveFloatingTrees(list(this::box));
                    case 13 -> new BuildRequest.RemoveUnsupported(list(this::box));
                    case 14 -> new BuildRequest.SmoothSelection(
                        list(this::box),
                        in.readInt(),
                        in.readBoolean(),
                        ordinal(Terrain.Intent.values()));
                    case 15 -> new BuildRequest.SettleAfter(request());
                    case 16, 46, 52, 53, 60 -> new BuildRequest.Masked(request(), mask(tag));
                    case 17 -> new BuildRequest.Copy(list(this::box));
                    case 18 -> new BuildRequest.Hollow(list(this::box), in.readInt(), material());
                    case 19, 47, 61 -> new BuildRequest.Paste(
                        clipboard(),
                        pos(),
                        transform(),
                        in.readBoolean(),
                        ordinal(BuildRequest.BlockEntities.values()),
                        ordinal(BuildRequest.Entities.values()),
                        tag == 47,
                        tag == 61 ? map(this::pos, this::variant) : null);
                    case 20, 34 -> new BuildRequest.Stack(
                        list(this::box),
                        pos(),
                        in.readInt(),
                        in.readBoolean(),
                        in.readBoolean(),
                        ordinal(BuildRequest.BlockEntities.values()),
                        ordinal(BuildRequest.Entities.values()),
                        tag == 34);
                    case 21, 55 -> new BuildRequest.StackAround(
                        list(this::box),
                        pos(),
                        in.readBoolean(),
                        in.readInt(),
                        in.readInt(),
                        in.readInt(),
                        in.readBoolean(),
                        ordinal(BuildRequest.BlockEntities.values()),
                        tag == 21 ? Revolve.Axis.Y : ordinal(Revolve.Axis.values()));
                    case 22 -> new BuildRequest.Move(
                        list(this::box),
                        pos(),
                        transform(),
                        in.readBoolean(),
                        ordinal(BuildRequest.BlockEntities.values()),
                        ordinal(BuildRequest.Entities.values()));
                    case 23 -> new BuildRequest.PlaceShape(list(this::pos), material(), map(this::pos, this::variant));
                    case 62 -> new BuildRequest.PaintStroke(set(this::pos), pattern(), in.readBoolean(), true);
                    case 24 -> new BuildRequest.PaintStroke(set(this::pos), pattern(), in.readBoolean());
                    case 25, 35, 54 -> new BuildRequest.Sculpt(
                        list(this::pos),
                        in.readInt(),
                        ordinal(Brush.Footprint.values()),
                        ordinal(Terrain.Mode.values()),
                        in.readInt(),
                        in.readBoolean(),
                        list(this::box),
                        ordinal(Terrain.Intent.values()),
                        symmetry(),
                        tag == 25 ? Terrain.Falloff.ROUND : ordinal(Terrain.Falloff.values()),
                        tag == 54 ? taper() : Terrain.FULL_TAPER);
                    case 26 -> new BuildRequest.Formula(
                        list(this::box),
                        ordinal(BuildRequest.Formula.Mode.values()),
                        string(),
                        ordinal(Expression.Coordinates.values()),
                        in.readBoolean(),
                        pattern(),
                        list(this::pos),
                        in.readInt(),
                        ordinal(Brush.Footprint.values()),
                        distort());
                    case 27 -> new BuildRequest.SetBiome(
                        list(this::box),
                        in.readInt(),
                        string(),
                        ordinal(Expression.Coordinates.values()));
                    case 28 -> new BuildRequest.Regenerate(list(this::box));
                    case 29 -> new BuildRequest.Cleanup(
                        list(this::box),
                        set(() -> ordinal(BuildRequest.Cleanup.Kind.values())));
                    case 30 -> new BuildRequest.ClearHistory();
                    case 31 -> new BuildRequest.Navigate(in.readInt());
                    case 32 -> new BuildRequest.PlaceShape(
                        list(this::pos),
                        material(),
                        map(this::pos, this::variant),
                        in.readLong(),
                        in.readLong(),
                        string());
                    case 50 -> new BuildRequest.DetachSection(in.readLong(), in.readLong(), string(), list(this::pos));
                    case 33 -> new BuildRequest.SavedBuilds(in.readLong());
                    case 51 -> {
                        BlockPos at = pos();
                        if (at == null) throw new IOException("Missing saved build position");
                        yield new BuildRequest.SavedBuilds(0, at);
                    }
                    default -> throw new IOException("Unknown edit type");
                };
            } finally {
                depth--;
            }
        }

        private BuildRequest.Material material() throws IOException {
            if (!in.readBoolean()) return null;
            return new BuildRequest.Material(variant(), string());
        }

        private BlockVariant variant() throws IOException {
            if (!in.readBoolean()) return null;
            return new BlockVariant(string(), in.readInt());
        }

        private BlockMask.Entry maskEntry() throws IOException {
            if (!in.readBoolean()) return null;
            return new BlockMask.Entry(variant(), in.readBoolean());
        }

        private BlockMask mask(int tag) throws IOException {
            boolean terrain = tag == 53 || tag == 60;
            boolean extended = tag == 52 || terrain;
            boolean anyNeighbor = extended ? in.readBoolean() : tag == 46;
            BlockMask.Face face = extended ? ordinal(BlockMask.Face.values()) : BlockMask.Face.ANY;
            boolean skipDevices = extended && in.readBoolean();
            BlockMask.Slope slope = terrain ? ordinal(BlockMask.Slope.values()) : BlockMask.Slope.ANY;
            BlockMask.Proximity proximity = null;
            if (terrain) {
                int radius = in.readUnsignedByte();
                if (radius > BlockMask.Proximity.MAX_RADIUS) throw new IOException("Invalid proximity radius");
                if (radius > 0) {
                    boolean avoid = in.readBoolean();
                    List<BlockMask.Entry> entries = list(this::maskEntry);
                    if (entries.isEmpty() || entries.stream()
                        .anyMatch(e -> e == null || e.block() == null))
                        throw new IOException("Invalid proximity blocks");
                    proximity = new BlockMask.Proximity(entries, radius, avoid);
                }
            }
            List<BlockMask.Reserved> reserved = List.of();
            if (tag == 60) {
                int count = in.readUnsignedByte();
                if (count < 1 || count > BlockMask.MAX_RESERVED) throw new IOException("Invalid reserved box count");
                reserved = new ArrayList<>(count);
                try {
                    for (int i = 0; i < count; i++) reserved.add(new BlockMask.Reserved(pos(), pos()));
                } catch (IllegalArgumentException invalid) {
                    throw new IOException("Invalid reserved box", invalid);
                }
            }
            if (!in.readBoolean()) {
                if (tag == 60) throw new IOException("Missing mask");
                return null;
            }
            return new BlockMask(
                in.readBoolean(),
                list(this::maskEntry),
                in.readBoolean(),
                in.readBoolean(),
                in.readBoolean(),
                integer(),
                integer(),
                list(this::maskEntry),
                list(this::maskEntry),
                list(this::maskEntry),
                in.readBoolean(),
                anyNeighbor,
                face,
                skipDevices,
                slope,
                proximity,
                reserved);
        }

        private Scatter.Settings scatter() throws IOException {
            if (!in.readBoolean()) return null;
            return new Scatter.Settings(in.readInt(), in.readInt(), in.readBoolean(), in.readBoolean(), in.readLong());
        }

        private BlockTransform transform() throws IOException {
            if (!in.readBoolean()) return null;
            int x = in.readInt();
            if (x != 0) return new BlockTransform(x, in.readInt(), in.readInt());
            return new BlockTransform(
                in.readInt(),
                in.readInt(),
                in.readInt(),
                new GridRotation(in.readInt(), in.readInt(), in.readInt()));
        }

        private Symmetry symmetry() throws IOException {
            if (!in.readBoolean()) return null;
            return new Symmetry(pos(), in.readInt());
        }

        private Distort distort() throws IOException {
            if (!in.readBoolean()) return null;
            return new Distort(in.readInt(), in.readInt(), in.readInt());
        }

        private OutputPattern pattern() throws IOException {
            if (!in.readBoolean()) return null;
            return new OutputPattern(list(this::outputEntry), in.readLong(), layout());
        }

        private OutputPattern.Entry outputEntry() throws IOException {
            if (!in.readBoolean()) return null;
            return new OutputPattern.Entry(material(), in.readInt());
        }

        public WorldProperties properties() throws IOException {
            if (!in.readBoolean()) return null;
            return new WorldProperties(
                in.readInt(),
                in.readBoolean(),
                ordinal(WorldProperties.Weather.values()),
                in.readBoolean(),
                in.readBoolean(),
                in.readBoolean(),
                in.readBoolean(),
                in.readBoolean(),
                in.readInt());
        }

        public BuildResult result() throws IOException {
            String message = string();
            List<BuildTimeline.Entry> entries = list(
                () -> new BuildTimeline.Entry(string(), in.readInt(), in.readInt(), box()));
            BuildTimeline timeline = new BuildTimeline(
                entries,
                in.readInt(),
                in.readInt(),
                list(() -> new BuildTimeline.Design(in.readLong(), string(), list(this::pos))));
            return new BuildResult(
                message,
                timeline,
                clipboard(),
                in.readBoolean(),
                ordinal(BuildResult.Outcome.values()),
                in.available() == 0 ? null : pos());
        }

        private BlockPos pos() throws IOException {
            if (!in.readBoolean()) return null;
            int x = in.readInt();
            int y = in.readInt();
            int z = in.readInt();
            // The input also contains offsets and doubled symmetry pivots.
            if (Math.abs((long) x) > 60_000_000L || Math.abs((long) y) > 4096 || Math.abs((long) z) > 60_000_000L)
                throw new IOException("Position outside the supported range");
            return new BlockPos(x, y, z);
        }

        private Cuboid box() throws IOException {
            if (!in.readBoolean()) return null;
            Cuboid value = new Cuboid(pos(), pos());
            if (depth != 0) {
                volume += boundedVolume(
                    (long) value.max.x - value.min.x + 1,
                    (long) value.max.y - value.min.y + 1,
                    (long) value.max.z - value.min.z + 1);
                if (volume > MAX_VOLUME) throw new IOException("Selection exceeds Forma's network limit");
            }
            return value;
        }

        private static long boundedVolume(long x, long y, long z) throws IOException {
            if (x <= 0 || y <= 0 || z <= 0 || x > MAX_VOLUME / y / z) {
                throw new IOException("Region exceeds Forma's network limit");
            }
            return x * y * z;
        }

        private OutputPattern.Layout layout() throws IOException {
            return switch (in.readUnsignedByte()) {
                case 0 -> new OutputPattern.Uniform();
                case 1 -> new OutputPattern.Clustered(in.readInt());
                case 3 -> new OutputPattern.Depth(in.readInt());
                case 4 -> new OutputPattern.Wear(in.readInt());
                case 6 -> new OutputPattern.Shade(in.readInt());
                case 7 -> new OutputPattern.Occlusion(in.readInt());
                case 5 -> new OutputPattern.Damp(in.readInt(), in.readInt());
                case 2 -> new OutputPattern.Gradient(pos(), pos(), in.readBoolean(), in.readInt());
                default -> throw new IOException("Unknown output pattern");
            };
        }

        private BlockClipboard clipboard() throws IOException {
            if (!in.readBoolean()) return null;
            BlockPos extent = pos();
            boundedVolume(extent.x + 1L, extent.y + 1L, extent.z + 1L);
            List<BlockClipboard.Cell> cells = list(() -> new BlockClipboard.Cell(pos(), variant(), bytes()));
            List<Cuboid> region = list(this::box);
            Set<BlockPos> omitted = set(this::pos);
            List<BlockClipboard.Entity> entities = list(
                () -> new BlockClipboard.Entity(in.readDouble(), in.readDouble(), in.readDouble(), bytes()));
            return BlockClipboard.restored(extent, cells, region, omitted, entities);
        }

        private byte[] bytes() throws IOException {
            int length = in.readInt();
            if (length == -1) return null;
            if (length < 0 || length > MAX_DATA || length > in.available()) throw new IOException("Invalid edit data");
            byte[] data = new byte[length];
            in.readFully(data);
            return data;
        }

        private String string() throws IOException {
            return in.readUTF();
        }

        private Integer integer() throws IOException {
            return in.readBoolean() ? in.readInt() : null;
        }

        private <E extends Enum<E>> E ordinal(E[] values) throws IOException {
            int index = in.readUnsignedByte();
            if (index >= values.length) throw new IOException("Unknown edit option");
            return values[index];
        }

        private <T> List<T> list(Read<T> read) throws IOException {
            int count = count();
            List<T> values = new ArrayList<>();
            for (int i = 0; i < count; i++) values.add(read.run());
            return values;
        }

        private <T> Set<T> set(Read<T> read) throws IOException {
            int count = count();
            Set<T> values = new LinkedHashSet<>();
            for (int i = 0; i < count; i++) values.add(read.run());
            return values;
        }

        private <K, V> Map<K, V> map(Read<K> key, Read<V> value) throws IOException {
            int count = count();
            Map<K, V> values = new LinkedHashMap<>();
            for (int i = 0; i < count; i++) values.put(key.run(), value.run());
            return values;
        }

        private int count() throws IOException {
            int count = in.readInt();
            if (count < 0 || count > MAX_ITEMS || count > in.available()) throw new IOException("Invalid edit size");
            return count;
        }
    }
}
