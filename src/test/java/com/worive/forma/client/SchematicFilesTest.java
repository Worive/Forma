package com.worive.forma.client;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagList;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.worive.forma.client.editor.ArchitectureCopy;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SchematicRepeat;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class SchematicFilesTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Map<String, Integer> IDS = new HashMap<>();

    static {
        IDS.put("minecraft:stone", 1);
        IDS.put("minecraft:chest", 54);
        IDS.put("gregtech:gt.blockmachines", 3000);
    }

    private SchematicFiles files(Map<String, Integer> ids) {
        return new SchematicFiles(folder.getRoot(), name -> ids.getOrDefault(name, -1), id -> {
            for (Map.Entry<String, Integer> entry : ids.entrySet()) if (entry.getValue() == id) return entry.getKey();
            return null;
        });
    }

    private static BlockClipboard sample() throws IOException {
        NBTTagCompound chest = new NBTTagCompound();
        chest.setString("id", "Chest");
        chest.setInteger("x", 99);
        return new BlockClipboard(
            new BlockPos(2, 1, 3),
            Arrays.asList(
                new BlockClipboard.Cell(new BlockPos(0, 0, 0), new BlockVariant("minecraft:stone", 3)),
                new BlockClipboard.Cell(new BlockPos(1, 0, 0), new BlockVariant("gregtech:gt.blockmachines", 7)),
                new BlockClipboard.Cell(
                    new BlockPos(2, 1, 3),
                    new BlockVariant("minecraft:chest", 2),
                    CompressedStreamTools.compress(chest))));
    }

    private static NBTTagCompound alpha(int... metadata) {
        NBTTagCompound root = new NBTTagCompound();
        root.setString("Materials", "Alpha");
        root.setShort("Width", (short) metadata.length);
        root.setShort("Height", (short) 1);
        root.setShort("Length", (short) 1);
        byte[] blocks = new byte[metadata.length];
        Arrays.fill(blocks, (byte) 1);
        byte[] low = new byte[blocks.length];
        byte[] high = new byte[blocks.length];
        for (int i = 0; i < metadata.length; i++) {
            low[i] = (byte) metadata[i];
            high[i] = (byte) (metadata[i] >>> 8);
        }
        root.setByteArray("Blocks", blocks);
        root.setByteArray("Data", low);
        root.setByteArray("SchematicaDataHigh", high);
        NBTTagCompound mapping = new NBTTagCompound();
        mapping.setShort("example:ore", (short) 1);
        root.setTag("SchematicaMapping", mapping);
        return root;
    }

    @Test
    public void alphaReadsBothUnsignedMetadataBytesBeforeCheckingPlacementSupport() throws IOException {
        SchematicFiles files = files(Map.of("minecraft:stone", 1, "example:ore", 5000));
        assertThrows(IOException.class, () -> files.decode(alpha(3, 19, 259)));
        NBTTagCompound root = alpha(0, 3, 15);
        BlockClipboard clipboard = files.decode(root)
            .clipboard();
        assertEquals(new BlockVariant("example:ore", 0), clipboard.cells.get(0).block);
        assertEquals(new BlockVariant("example:ore", 3), clipboard.cells.get(1).block);
        assertEquals(new BlockVariant("example:ore", 15), clipboard.cells.get(2).block);
        for (int value : new int[] { 19, 259, 16, 127, 128, 255, 256, 65535 }) {
            NBTTagCompound invalid = alpha(3, value);
            if (value <= 255) invalid.removeTag("SchematicaDataHigh");
            IOException error = assertThrows(IOException.class, () -> files.decode(invalid));
            assertTrue(
                error.getMessage(),
                error.getMessage()
                    .contains("example:ore"));
            assertTrue(
                error.getMessage(),
                error.getMessage()
                    .contains("metadata " + value));
        }
    }

    @Test
    public void malformedByteArraysCannotAliasLowerIdsOrMetadata() {
        SchematicFiles files = files(IDS);
        for (String key : List.of("Blocks", "Data", "SchematicaDataHigh", "AddBlocks", "AddBlocks2", "AddBlocks3")) {
            NBTTagCompound root = alpha(0, 0, 0);
            int size = key.equals("AddBlocks") || key.equals("AddBlocks2") ? 2 : 3;
            for (int length : new int[] { 0, size - 1, size + 1 }) {
                root.setByteArray(key, new byte[length]);
                IOException invalid = assertThrows(IOException.class, () -> files.decode(root));
                assertTrue(
                    invalid.getMessage(),
                    invalid.getMessage()
                        .contains(key));
            }
            root.setIntArray(key, new int[size]);
            assertThrows(IOException.class, () -> files.decode(root));
        }
    }

    @Test
    public void packedIdsKeepBothNibblesAndAnOddFinalCellSeparateFromMetadata() throws IOException {
        Map<String, Integer> ids = Map.of("mod:a", 0xA01, "mod:b", 0xFFF, "mod:c", 0x100);
        List<BlockClipboard.Cell> cells = List.of(
            new BlockClipboard.Cell(new BlockPos(0, 0, 0), new BlockVariant("mod:a", 15)),
            new BlockClipboard.Cell(new BlockPos(1, 0, 0), new BlockVariant("mod:b", 3)),
            new BlockClipboard.Cell(new BlockPos(2, 0, 0), new BlockVariant("mod:c", 0)));
        NBTTagCompound root = files(ids).encode(new BlockClipboard(new BlockPos(2, 0, 0), cells));
        assertArrayEquals(new byte[] { 1, -1, 0 }, root.getByteArray("Blocks"));
        assertArrayEquals(new byte[] { (byte) 0xAF, 0x10 }, root.getByteArray("AddBlocks"));
        assertArrayEquals(new byte[] { 15, 3, 0 }, root.getByteArray("Data"));
        SchematicFiles remapped = files(Map.of("mod:a", 2, "mod:b", 0x100, "mod:c", 70000, "other:ore", 0xA01));
        for (boolean worldEdit : new boolean[] { false, true }) {
            if (worldEdit) {
                root.setTag("BlockMapping", root.getCompoundTag("SchematicaMapping"));
                root.removeTag("SchematicaMapping");
                root.setByteArray("AddBlocks", new byte[] { (byte) 0xFA, 0x01 });
            }
            BlockClipboard loaded = remapped.decode(root)
                .clipboard();
            for (int i = 0; i < cells.size(); i++) assertEquals(cells.get(i).block, loaded.cells.get(i).block);
            root.setByteArray("SchematicaDataHigh", new byte[] { 0, 1, 0 });
            IOException invalid = assertThrows(IOException.class, () -> remapped.decode(root));
            assertTrue(
                invalid.getMessage(),
                invalid.getMessage()
                    .contains("259 for mod:b"));
            root.removeTag("SchematicaDataHigh");
        }
    }

    @Test
    public void invalidMappingsAndDimensionsCannotFallBackToStone() {
        SchematicFiles files = files(IDS);
        NBTTagCompound root = alpha(3);
        NBTTagCompound mapping = root.getCompoundTag("SchematicaMapping");
        mapping.setInteger("example:other", 1);
        assertThrows(IOException.class, () -> files.decode(root));
        mapping.removeTag("example:other");
        for (int id : new int[] { -1, 0, 4097, 65537 }) {
            mapping.setInteger("example:ore", id);
            assertThrows(IOException.class, () -> files.decode(root));
        }
        mapping.setString("example:ore", "1");
        assertThrows(IOException.class, () -> files.decode(root));
        root.setString("SchematicaMapping", "invalid");
        assertThrows(IOException.class, () -> files.decode(root));
        root.removeTag("SchematicaMapping");
        root.setInteger("Width", 65537);
        assertThrows(IOException.class, () -> files.decode(root));
    }

    @Test
    public void missingMappingCannotSilentlyUseAnotherPacksBlockAtTheSameId() throws IOException {
        NBTTagCompound root = alpha(3, 0);
        root.getByteArray("Blocks")[1] = 2;
        SchematicFiles files = files(Map.of("example:ore", 300, "other:ore", 2));
        BlockPos at = new BlockPos(1, 0, 0);
        SchematicImport loaded = files.decode(root);
        assertEquals(List.of(new SchematicImport.Missing("#2", List.of(at))), loaded.missing());
        assertEquals(Set.of(at), loaded.clipboard().omitted);
        assertEquals(1, loaded.clipboard().cells.size());
    }

    @Test
    public void worldEditUnsignedShortAndExtendedIdBoundariesStayDistinct() throws IOException {
        NBTTagCompound root = alpha(15, 3);
        root.removeTag("SchematicaMapping");
        root.setByteArray("Blocks", new byte[] { -1, -1 });
        root.setByteArray("AddBlocks", new byte[] { -1 });
        root.setByteArray("AddBlocks2", new byte[] { -1 });
        root.setByteArray("AddBlocks3", new byte[] { 0, -1 });
        NBTTagCompound base = new NBTTagCompound();
        base.setShort("mod:a", (short) -1);
        root.setTag("BlockMapping", base);
        NBTTagCompound extended = new NBTTagCompound();
        extended.setInteger("mod:b", 0xFFFFFF);
        root.setTag("BlockMappingE", extended);
        SchematicFiles files = files(Map.of("mod:a", 200, "mod:b", 300));
        BlockClipboard result = files.decode(root)
            .clipboard();
        assertEquals(new BlockVariant("mod:a", 15), result.cells.get(0).block);
        assertEquals(new BlockVariant("mod:b", 3), result.cells.get(1).block);
        extended.setInteger("mod:b", 0x1FFFFFF);
        assertThrows(IOException.class, () -> files.decode(root));
    }

    @Test
    public void libraryAndLoadReportUnsupportedMetadataEvenForAMissingBlock() throws IOException {
        SchematicFiles files = files(IDS);
        Path path = folder.getRoot()
            .toPath()
            .resolve("ore.schematic");
        try (java.io.OutputStream out = Files.newOutputStream(path)) {
            SchematicFiles.writeNamed(alpha(3, 259), out);
        }
        byte[] before = Files.readAllBytes(path);
        IOException error = assertThrows(IOException.class, () -> files.load("ore"));
        assertTrue(
            error.getMessage()
                .contains("metadata 259 for example:ore"));
        assertEquals(
            error.getMessage(),
            files.list()
                .get(0)
                .error());
        assertArrayEquals(before, Files.readAllBytes(path));
    }

    @Test
    public void lossySavesCannotReplaceOrArchiveTheBuildOrItsSidecars() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("bay", sample(), new Workspace.Notes("author", "original", List.of()), new byte[] { 4, 5 });
        files.favorite("bay", true);
        Path directory = folder.getRoot()
            .toPath();
        Map<Path, byte[]> original = new HashMap<>();
        for (File file : folder.getRoot()
            .listFiles()) original.put(file.toPath(), Files.readAllBytes(file.toPath()));

        BlockPos at = new BlockPos(0, 0, 0);
        for (int value : new int[] { -1, 16, 19, 255, 259, 65535 }) {
            BlockVariant block = new BlockVariant("minecraft:stone", value);
            BlockClipboard source = new BlockClipboard(at, List.of(new BlockClipboard.Cell(at, block)));
            IOException error = assertThrows(IOException.class, () -> files.save("bay", source));
            assertTrue(
                error.getMessage()
                    .contains("metadata " + value + " for minecraft:stone"));
        }
        for (int id : new int[] { -1, 0, 4096, 4097, 65537 }) {
            SchematicFiles invalid = files(Map.of("minecraft:stone", id));
            IOException error = assertThrows(IOException.class, () -> invalid.save("bay", sample()));
            assertTrue(
                error.getMessage()
                    .contains("minecraft:stone"));
            assertTrue(
                error.getMessage()
                    .contains("ID " + id));
        }
        assertTrue(
            files.versions("bay")
                .isEmpty());
        assertEquals(
            original.size(),
            directory.toFile()
                .list().length);
        for (Map.Entry<Path, byte[]> file : original.entrySet()) {
            assertArrayEquals(file.getValue(), Files.readAllBytes(file.getKey()));
        }
    }

    @Test
    public void roundTripKeepsBlocksMetadataAndBlockEntities() throws IOException {
        SchematicFiles files = files(IDS);
        NBTTagCompound root = files.encode(sample());
        assertEquals(3, root.getShort("Width"));
        assertEquals(2, root.getShort("Height"));
        assertEquals(4, root.getShort("Length"));
        // Index (y * Length + z) * Width + x: id 3000 = 0xBB8 sits at index 1, the low nibble of byte 0.
        assertEquals(0x0B, root.getByteArray("AddBlocks")[0]);
        assertEquals(
            3000,
            root.getCompoundTag("SchematicaMapping")
                .getShort("gregtech:gt.blockmachines"));
        NBTTagCompound tile = root.getTagList("TileEntities", 10)
            .getCompoundTagAt(0);
        assertEquals(2, tile.getInteger("x"));
        assertEquals(3, tile.getInteger("z"));

        SchematicImport loaded = files.decode(root);
        assertEquals("", loaded.report());
        BlockClipboard clipboard = loaded.clipboard();
        assertEquals(new BlockPos(2, 1, 3), clipboard.extent);
        assertEquals(3, clipboard.cells.size());
        assertEquals(new BlockVariant("minecraft:stone", 3), clipboard.cells.get(0).block);
        assertEquals(new BlockVariant("gregtech:gt.blockmachines", 7), clipboard.cells.get(1).block);
        assertNull(clipboard.cells.get(1).data);
        assertEquals(1, clipboard.blockEntities);
        assertEquals(
            "Chest",
            CompressedStreamTools.func_152457_a(clipboard.cells.get(2).data, NBTSizeTracker.field_152451_a)
                .getString("id"));
        assertEquals(1, clipboard.region.size());
    }

    @Test
    public void loadsByNameAndReportsMissingBlockTypesByMod() throws IOException {
        NBTTagCompound root = files(IDS).encode(sample());
        Map<String, Integer> other = new HashMap<>();
        other.put("minecraft:stone", 1);
        other.put("minecraft:chest", 54);
        // The other pack gives a different block the same numeric id; the name wins.
        other.put("othermod:thing", 3000);
        SchematicImport loaded = files(other).decode(root);
        assertEquals("1 block type missing (gregtech: 1)", loaded.report());
        assertEquals(2, loaded.clipboard().cells.size());
        assertEquals(Set.of(new BlockPos(1, 0, 0)), loaded.clipboard().omitted);
        assertEquals(
            List.of(new SchematicImport.Missing("gregtech:gt.blockmachines", List.of(new BlockPos(1, 0, 0)))),
            loaded.missing());
        assertFalse(loaded.clipboard().omitted.contains(new BlockPos(2, 0, 0)));

        files(other).save("partial", loaded.clipboard());
        SchematicImport resaved = files(other).load("partial");
        assertEquals(loaded.clipboard().omitted, resaved.clipboard().omitted);
        assertEquals(loaded.report(), resaved.report());
        assertEquals(loaded.missing(), resaved.missing());
        files(other).save("again", resaved.clipboard());
        SchematicImport returned = files(IDS).load("again");
        assertEquals(loaded.missing(), returned.missing());
        assertEquals(loaded.clipboard().omitted, returned.clipboard().omitted);
        assertEquals(2, returned.clipboard().cells.size());
    }

    @Test
    public void disjointFilesAndDirectRepeatsKeepOnlySelectedAirClearable() throws IOException {
        BlockPos start = new BlockPos(0, 0, 0);
        BlockPos air = new BlockPos(1, 0, 0);
        BlockPos gap = new BlockPos(2, 0, 0);
        BlockPos machine = new BlockPos(3, 0, 0);
        BlockPos missing = new BlockPos(4, 0, 0);
        BlockVariant stone = new BlockVariant("minecraft:stone", 0);
        BlockClipboard source = BlockClipboard
            .restored(
                missing,
                List.of(
                    new BlockClipboard.Cell(start, stone),
                    new BlockClipboard.Cell(machine, new BlockVariant(SchematicImport.GT_MACHINES, 4))),
                List.of(new Cuboid(start, air), new Cuboid(machine, missing)),
                Set.of(missing),
                List.of())
            .withMissing(Map.of("gone:block", List.of(missing)));
        SchematicFiles files = files(IDS);
        SchematicRepeat.Grid grid = new SchematicRepeat.Grid(2, 1, 1, 1);
        for (boolean filtered : List.of(false, true)) {
            BlockClipboard copy = filtered ? ArchitectureCopy.filter(source, block -> true) : source;
            String name = filtered ? "shell" : "full";
            files.save(name, copy);
            SchematicImport loaded = files.load(name);
            BlockClipboard saved = loaded.clipboard();
            assertEquals(filtered, saved.architectureOnly);
            assertEquals(filtered ? Set.of(gap, machine, missing) : Set.of(gap, missing), saved.omitted);
            assertEquals(filtered ? 1 : 2, saved.cells.size());
            assertEquals(source.missing, saved.missing);
            BlockClipboard remapped = loaded.replace(Map.of("gone:block", stone));
            assertEquals(filtered, remapped.architectureOnly);
            assertEquals(filtered ? Set.of(gap, machine) : Set.of(gap), remapped.omitted);

            BlockClipboard row = SchematicRepeat.repeat(saved, grid);
            assertEquals(filtered, row.architectureOnly);
            assertEquals(SchematicRepeat.repeat(copy, grid).omitted, row.omitted);
            assertEquals(Map.of("gone:block", List.of(missing, new BlockPos(10, 0, 0))), row.missing);
            assertEquals(saved.omitted.size() * 2 + 1, row.omitted.size());
            assertTrue(row.omitted.contains(new BlockPos(5, 0, 0)));
            assertTrue(row.omitted.contains(new BlockPos(8, 0, 0)));
            assertFalse(row.omitted.contains(new BlockPos(7, 0, 0)));
        }
    }

    @Test
    public void overlappingBoxesPreserveTheUnionAcrossLayers() throws IOException {
        BlockPos start = new BlockPos(0, 0, 0);
        BlockPos end = new BlockPos(2, 1, 1);
        BlockClipboard copy = new BlockClipboard(
            end,
            List.of(new BlockClipboard.Cell(start, new BlockVariant("minecraft:stone", 0))),
            List.of(new Cuboid(start, new BlockPos(1, 1, 1)), new Cuboid(end, new BlockPos(1, 0, 1))));
        SchematicFiles files = files(IDS);
        files.save("corner", copy);
        BlockClipboard loaded = files.load("corner")
            .clipboard();
        assertEquals(Set.of(new BlockPos(2, 0, 0), new BlockPos(2, 1, 0)), loaded.omitted);
        SchematicRepeat.Grid grid = new SchematicRepeat.Grid(1, 1, 2, 0);
        assertEquals(SchematicRepeat.repeat(loaded, grid).omitted, SchematicRepeat.repeat(copy, grid).omitted);
    }

    @Test
    public void repeatedMissingNamesStaySeparateFromGapsAndArchitectureHoles() throws IOException {
        SchematicFiles partial = files(Map.of("minecraft:stone", 1));
        SchematicImport loaded = partial.decode(files(IDS).encode(sample()));
        BlockClipboard mapped = loaded.replace(Map.of("minecraft:chest", new BlockVariant("minecraft:stone", 0)));
        BlockClipboard shell = ArchitectureCopy.filter(mapped, block -> block.metadata() == 0);
        BlockClipboard repeated = SchematicRepeat.repeat(shell, new SchematicRepeat.Grid(2, 1, 1, 1));
        partial.save("row", repeated);
        SchematicImport row = files(IDS).load("row");
        assertEquals(repeated.omitted, row.clipboard().omitted);
        assertEquals(
            List.of(
                new SchematicImport.Missing(
                    SchematicImport.GT_MACHINES,
                    List.of(new BlockPos(1, 0, 0), new BlockPos(5, 0, 0)))),
            row.missing());
        assertEquals("1 block type missing (gregtech: 1) · 2 omitted cells preserved", row.report());
        assertEquals(8, row.clipboard().spacingCells);
        BlockClipboard filled = row
            .replace(Map.of(SchematicImport.GT_MACHINES, new BlockVariant("minecraft:stone", 1)));
        partial.save("filled", filled);
        SchematicImport result = partial.load("filled");
        assertTrue(
            result.missing()
                .isEmpty());
        assertEquals(10, result.clipboard().omitted.size());
        assertEquals(4, result.clipboard().cells.size());
    }

    @Test
    public void savedNamesCannotClaimOrdinaryAirBlocksOrAnotherNamesHole() throws IOException {
        SchematicFiles files = files(IDS);
        NBTTagCompound root = files.encode(sample());
        root.setIntArray("FormaOmitted", new int[] { 2 });
        NBTTagCompound names = new NBTTagCompound();
        root.setTag("FormaMissing", names);
        names.setIntArray("absent:a", new int[] { 2 });
        for (int index : new int[] { -1, 0, 2, 3, 24 }) {
            names.setIntArray("absent:b", new int[] { index });
            assertThrows(IOException.class, () -> files.decode(root));
        }
    }

    @Test
    public void remapsEveryCellOfAMissingRegistryWithoutCarryingItsBlockEntity() throws IOException {
        NBTTagCompound root = files(IDS).encode(sample());
        byte[] blocks = root.getByteArray("Blocks");
        blocks[2] = blocks[1];
        byte[] add = root.getByteArray("AddBlocks");
        add[1] = (byte) 0xB0;
        // Put a tile payload on a block whose registry entry is missing in the receiving pack.
        root.getTagList("TileEntities", 10)
            .getCompoundTagAt(0)
            .setInteger("x", 1);
        root.getTagList("TileEntities", 10)
            .getCompoundTagAt(0)
            .setInteger("y", 0);
        root.getTagList("TileEntities", 10)
            .getCompoundTagAt(0)
            .setInteger("z", 0);
        SchematicImport imported = files(Map.of("minecraft:stone", 1, "minecraft:chest", 54)).decode(root);
        BlockVariant replacement = new BlockVariant("minecraft:stone", 4);
        BlockClipboard clipboard = imported.replace(Map.of("gregtech:gt.blockmachines", replacement));

        assertEquals(4, clipboard.cells.size());
        assertTrue(clipboard.omitted.isEmpty());
        for (BlockClipboard.Cell cell : clipboard.cells.subList(2, 4)) {
            assertEquals(replacement, cell.block);
            assertNull(cell.data);
        }
        assertEquals(Set.of(new BlockPos(1, 0, 0), new BlockPos(2, 0, 0)), imported.clipboard().omitted);
    }

    @Test
    public void architectureIntentSurvivesWithoutOmissionsAndAfterReplacingAndRepeating() throws IOException {
        SchematicFiles files = files(IDS);
        BlockClipboard ordinary = new BlockClipboard(new BlockPos(1, 0, 0), List.of(sample().cells.get(0)));
        assertFalse(
            files.encode(ordinary)
                .hasKey("FormaArchitectureOnly"));
        files.save("wall", ArchitectureCopy.filter(ordinary, block -> true));
        SchematicImport wall = files.load("wall");
        assertTrue(wall.clipboard().omitted.isEmpty());
        assertTrue(wall.clipboard().architectureOnly);
        BlockClipboard replaced = wall.replace(
            Map.of(),
            Map.of(
                wall.sources()
                    .get(0)
                    .key(),
                new BlockVariant("minecraft:stone", 1)));
        assertTrue(replaced.architectureOnly);
        BlockClipboard row = SchematicRepeat.repeat(replaced, new SchematicRepeat.Grid(2, 1, 1, 3));
        files.save("row", row);
        BlockClipboard restored = files.load("row")
            .clipboard();
        assertEquals(3, restored.spacingCells);
        assertEquals(0, restored.omittedCells());
        NBTTagCompound badSpacing = files.encode(row);
        badSpacing.setInteger("FormaSpacingCells", 4);
        assertThrows(IOException.class, () -> files.decode(badSpacing));
        assertTrue(
            files.load("row")
                .clipboard().architectureOnly);
        NBTTagCompound invalid = files.encode(ordinary);
        invalid.setString("FormaArchitectureOnly", "yes");
        assertThrows(IOException.class, () -> files.decode(invalid));
        invalid.setByte("FormaArchitectureOnly", (byte) 2);
        assertThrows(IOException.class, () -> files.decode(invalid));
    }

    @Test
    public void architectureExportPreservesHolesForMachineWithoutDataAndChestWithData() throws IOException {
        SchematicFiles files = files(IDS);
        BlockClipboard original = sample();
        BlockClipboard shell = ArchitectureCopy.filter(original, block -> true);
        files.save("architecture", shell);
        SchematicImport loaded = files.load("architecture");
        assertEquals(original.extent, loaded.clipboard().extent);
        assertEquals(1, loaded.clipboard().cells.size());
        assertEquals(new BlockVariant("minecraft:stone", 3), loaded.clipboard().cells.get(0).block);
        assertEquals(Set.of(new BlockPos(1, 0, 0), new BlockPos(2, 1, 3)), loaded.clipboard().omitted);
        assertEquals("2 omitted cells preserved", loaded.report());
        assertEquals(0, loaded.clipboard().blockEntities);
        assertEquals(3, original.cells.size());
        assertEquals(1, original.blockEntities);
        assertTrue(original.omitted.isEmpty());
    }

    @Test
    public void rejectsOmissionsOverBlocksOrOutsideTheFile() throws IOException {
        SchematicFiles files = files(IDS);
        NBTTagCompound root = files.encode(sample());
        root.setIntArray("FormaOmitted", new int[] { 0 });
        assertThrows(IOException.class, () -> files.decode(root));
        root.setIntArray("FormaOmitted", new int[] { 24 });
        assertThrows(IOException.class, () -> files.decode(root));
    }

    @Test
    public void atomicallyReplacesASaveAndPreservesItOnFailure() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("house", sample());
        BlockClipboard firstCell = new BlockClipboard(new BlockPos(0, 0, 0), List.of(sample().cells.get(0)));
        assertThrows(IOException.class, () -> files.save("house", firstCell, Workspace.Notes.NONE, null, false));
        assertEquals(
            sample().cells.size(),
            files.load("house")
                .clipboard().cells.size());
        files.save("house", firstCell);
        assertEquals(
            1,
            files.load("house")
                .clipboard().cells.size());

        File directoryTarget = folder.newFolder("directory.schematic");
        Files.writeString(
            directoryTarget.toPath()
                .resolve("keep.txt"),
            "preserve");
        assertThrows(IOException.class, () -> files.save("directory", firstCell));
        assertEquals(
            "preserve",
            Files.readString(
                directoryTarget.toPath()
                    .resolve("keep.txt")));
        assertEquals(
            0,
            folder.getRoot()
                .list((dir, name) -> name.endsWith(".tmp")).length);
    }

    @Test
    public void sidecarStagingFailureLeavesTheOriginalBuildAndNotesIntact() throws IOException {
        SchematicFiles files = files(IDS);
        Workspace.Notes notes = new Workspace.Notes("builder", "original", List.of());
        files.save("house", sample(), notes, null);
        folder.newFolder("house.forma.png");
        BlockClipboard replacement = new BlockClipboard(new BlockPos(0, 0, 0), List.of(sample().cells.get(0)));
        assertThrows(IOException.class, () -> files.save("house", replacement, Workspace.Notes.NONE, new byte[] { 1 }));
        assertEquals(notes, files.notes("house"));
        assertEquals(
            sample().cells.size(),
            files.load("house")
                .clipboard().cells.size());
        assertEquals(
            0,
            folder.getRoot()
                .list((dir, name) -> name.endsWith(".tmp")).length);
    }

    @Test
    public void saveIndexSkipsDecodingAndFullIndexRunsOffTheCallerThread() throws Exception {
        files(IDS).save("house", sample());
        Thread caller = Thread.currentThread();
        SchematicFiles scanner = new SchematicFiles(folder.getRoot(), name -> {
            assertFalse(Thread.currentThread() == caller);
            return IDS.getOrDefault(name, -1);
        }, id -> null);
        assertEquals(
            0,
            scanner.index(true)
                .get()
                .get(0)
                .blocks());
        assertEquals(
            sample().cells.size(),
            scanner.index(false)
                .get()
                .get(0)
                .blocks());
    }

    @Test
    public void versionsRestoreOriginalBytesAndKeepTheNewerBuildAndFavorite() throws IOException {
        // Older folders and tags remain ordinary user metadata.
        String name = "Factory/Cracking/Bay";
        Workspace.Notes notes = new Workspace.Notes("author", "hot", List.of("module"));
        SchematicFiles files = files(IDS);
        byte[] preview = { 1, 2, 3 };
        files.save(name, sample(), notes, preview);
        Path path = folder.getRoot()
            .toPath()
            .resolve(name + SchematicFiles.EXTENSION);
        byte[] original = Files.readAllBytes(path);
        files.favorite(name, true);
        BlockClipboard single = new BlockClipboard(new BlockPos(0, 0, 0), List.of(sample().cells.get(0)));
        assertThrows(IOException.class, () -> files(IDS).save(name, single, Workspace.Notes.NONE, null, false));
        assertTrue(
            files.versions(name)
                .isEmpty());
        files.save(name, single);
        files = files(IDS);
        List<Workspace.Schematic> listed = files.list();
        assertEquals(1, listed.size());
        Workspace.Schematic bay = listed.get(0);
        assertEquals("Factory/Cracking", bay.folder());
        assertEquals("Bay", bay.title());
        assertTrue(bay.favorite());
        assertTrue(bay.versioned());
        assertEquals(1, bay.blocks());
        List<Long> versions = files.versions(name);
        assertEquals(1, versions.size());
        assertEquals(
            3,
            files.loadVersion(name, versions.get(0))
                .clipboard().cells.size());
        files.restore(name, versions.get(0));
        assertArrayEquals(original, Files.readAllBytes(path));
        assertEquals(notes, files.notes(name));
        assertArrayEquals(
            preview,
            Files.readAllBytes(
                files.sidecar(name, SchematicFiles.THUMBNAIL)
                    .toPath()));
        assertEquals(
            2,
            files.versions(name)
                .size());
        files.restore(
            name,
            files.versions(name)
                .get(0));
        assertEquals(
            1,
            files.load(name)
                .clipboard().cells.size());
        assertEquals(Workspace.Notes.NONE, files.notes(name));
        assertNull(
            files.list()
                .get(0)
                .thumbnail());
        assertTrue(
            files.list()
                .get(0)
                .favorite());
        files.favorite(name, false);
        assertFalse(
            files.list()
                .get(0)
                .favorite());
    }

    @Test
    public void failedArchiveLeavesTheCurrentSchematicInPlace() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("bay", sample());
        folder.newFile(".forma-versions");
        BlockClipboard single = new BlockClipboard(new BlockPos(0, 0, 0), List.of(sample().cells.get(0)));
        assertThrows(IOException.class, () -> files.save("bay", single));
        assertEquals(
            3,
            files.load("bay")
                .clipboard().cells.size());
    }

    @Test
    public void changedSnapshotCannotReplaceTheCurrentBuildWithUnsupportedData() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("bay", sample());
        Workspace.Notes notes = new Workspace.Notes("author", "current", List.of());
        byte[] preview = { 7, 8, 9 };
        files.save("bay", sample(), notes, preview);
        long version = files.versions("bay")
            .get(0);
        files.loadVersion("bay", version);
        Path original = folder.getRoot()
            .toPath()
            .resolve("bay.schematic");
        byte[] before = Files.readAllBytes(original);
        Path archived = original.resolveSibling(".forma-versions/bay.schematic/" + version + "/build");
        try (java.io.OutputStream out = Files.newOutputStream(archived)) {
            SchematicFiles.writeNamed(alpha(259), out);
        }
        assertThrows(IOException.class, () -> files.restore("bay", version));
        assertArrayEquals(before, Files.readAllBytes(original));
        assertEquals(notes, files.notes("bay"));
        assertArrayEquals(
            preview,
            Files.readAllBytes(
                files.sidecar("bay", SchematicFiles.THUMBNAIL)
                    .toPath()));
        assertEquals(List.of(version), files.versions("bay"));
    }

    @Test
    public void substitutionsUseOriginalVariantsAndOnlyDropDataForChangedBlocks() throws IOException {
        BlockClipboard source = sample();
        BlockVariant stone = source.cells.get(0).block;
        BlockVariant machine = source.cells.get(1).block;
        BlockVariant chest = source.cells.get(2).block;
        BlockPos at = new BlockPos(1, 0, 1);
        BlockPos hole = new BlockPos(2, 0, 2);
        SchematicImport imported = new SchematicImport(
            BlockClipboard.imported(source.extent, source.cells, Set.of(at, hole), List.of()),
            List.of(new SchematicImport.Missing("absent:pipe", List.of(at))),
            "");
        assertNull(
            imported.sources()
                .get(0)
                .variant());
        assertEquals(
            4,
            imported.sources()
                .size());
        List<SchematicImport.Source> sources = imported.sources();
        BlockClipboard replaced = imported.replace(
            Map.of("absent:pipe", chest),
            Map.of(
                sources.get(1)
                    .key(),
                machine,
                sources.get(2)
                    .key(),
                stone,
                sources.get(3)
                    .key(),
                chest));
        assertEquals(machine, replaced.cells.get(0).block);
        assertEquals(stone, replaced.cells.get(1).block);
        assertEquals(chest, replaced.cells.get(3).block);
        assertEquals(Set.of(hole), replaced.omitted);
        assertArrayEquals(source.cells.get(2).data, replaced.cells.get(2).data);
        assertNull(
            imported.replace(
                Map.of(),
                Map.of(
                    sources.get(3)
                        .key(),
                    new BlockVariant(chest.registry(), 3))).cells.get(2).data);
        assertEquals(1, source.blockEntities);
        assertEquals(2, imported.clipboard().omitted.size());
    }

    @Test
    public void substitutionsKeepOtherMachinesSharingTheSameCasing() throws IOException {
        SchematicFiles files = files(IDS);
        BlockVariant gt = new BlockVariant(SchematicImport.GT_MACHINES, 1);
        BlockVariant stone = new BlockVariant("minecraft:stone", 0);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setShort("mID", (short) 301);
        byte[] first = CompressedStreamTools.compress(tag);
        tag.setInteger("mID", 302);
        byte[] second = CompressedStreamTools.compress(tag);
        BlockClipboard source = new BlockClipboard(
            new BlockPos(3, 0, 0),
            List.of(
                new BlockClipboard.Cell(new BlockPos(0, 0, 0), gt, first),
                new BlockClipboard.Cell(new BlockPos(1, 0, 0), gt, second),
                new BlockClipboard.Cell(new BlockPos(2, 0, 0), gt),
                new BlockClipboard.Cell(new BlockPos(3, 0, 0), gt, first)));
        assertEquals(301, SchematicFiles.clipboardMachineId(source.cells.get(0)));
        assertEquals(302, SchematicFiles.clipboardMachineId(source.cells.get(1)));
        assertEquals(0, SchematicFiles.clipboardMachineId(source.cells.get(2)));
        assertEquals(
            0,
            SchematicFiles.clipboardMachineId(new BlockClipboard.Cell(new BlockPos(0, 0, 0), gt, new byte[0])));
        SchematicImport imported = files.decode(files.encode(source));
        List<SchematicImport.Source> sources = imported.sources();
        assertEquals(3, sources.size());
        assertEquals(
            301,
            sources.get(0)
                .key()
                .machineId());
        assertEquals(
            302,
            sources.get(1)
                .key()
                .machineId());
        assertEquals(
            0,
            sources.get(2)
                .key()
                .machineId());
        assertEquals(
            2,
            sources.get(0)
                .count());
        assertTrue(
            sources.get(0)
                .tileData());
        BlockClipboard result = imported.replace(
            Map.of(),
            Map.of(
                sources.get(0)
                    .key(),
                stone));
        assertEquals(stone, result.cells.get(0).block);
        assertNull(result.cells.get(0).data);
        assertEquals(gt, result.cells.get(1).block);
        assertArrayEquals(imported.clipboard().cells.get(1).data, result.cells.get(1).data);
        assertEquals(gt, result.cells.get(2).block);
        assertEquals(stone, result.cells.get(3).block);
    }

    @Test
    public void machineIdentityAndTileDataSurviveRemappingAndRejectInvalidIds() throws IOException {
        SchematicFiles files = files(IDS);
        BlockPos at = new BlockPos(0, 0, 0);
        BlockVariant block = new BlockVariant(SchematicImport.GT_MACHINES, 15);
        NBTTagCompound tile = new NBTTagCompound();
        tile.setShort("mID", Short.MAX_VALUE);
        tile.setByteArray("covers", new byte[] { 0, 3, 19, -1 });
        BlockClipboard source = new BlockClipboard(
            at,
            List.of(new BlockClipboard.Cell(at, block, CompressedStreamTools.compress(tile))));
        files.save("machine", source);
        SchematicImport loaded = files(Map.of(SchematicImport.GT_MACHINES, 99, "other:ore", 3000)).load("machine");
        assertEquals(Map.of(at, (int) Short.MAX_VALUE), loaded.machineIds());
        BlockClipboard.Cell cell = loaded.clipboard().cells.get(0);
        assertEquals(block, cell.block);
        files(Map.of(SchematicImport.GT_MACHINES, 99)).save("exchange", loaded.clipboard());
        SchematicImport returned = files.load("exchange");
        assertEquals(loaded.machineIds(), returned.machineIds());
        assertEquals(Short.MAX_VALUE, SchematicFiles.clipboardMachineId(returned.clipboard().cells.get(0)));
        NBTTagCompound saved = CompressedStreamTools.func_152457_a(cell.data, NBTSizeTracker.field_152451_a);
        assertTrue(saved.hasKey("mID", 2));
        assertArrayEquals(tile.getByteArray("covers"), saved.getByteArray("covers"));

        NBTTagCompound root = files.encode(source);
        NBTTagCompound machine = root.getTagList("TileEntities", 10)
            .getCompoundTagAt(0);
        for (int id : new int[] { -1, 0, 32768, 65537 }) {
            machine.setInteger("mID", id);
            IOException error = assertThrows(IOException.class, () -> files.decode(root));
            assertTrue(
                error.getMessage()
                    .contains("machine ID " + id));
            BlockClipboard invalid = new BlockClipboard(
                at,
                List.of(new BlockClipboard.Cell(at, block, CompressedStreamTools.compress(machine))));
            assertThrows(IOException.class, () -> files.save("machine", invalid));
        }
        machine.setLong("mID", (1L << 32) + 1);
        assertThrows(IOException.class, () -> files.decode(root));
        assertEquals(
            loaded.machineIds(),
            files.load("machine")
                .machineIds());
        assertTrue(
            files.versions("machine")
                .isEmpty());
    }

    @Test
    public void invalidTilePositionsCannotOverwriteAnotherBlocksData() throws IOException {
        SchematicFiles files = files(IDS);
        NBTTagCompound root = files.encode(sample());
        NBTTagList tiles = root.getTagList("TileEntities", 10);
        NBTTagCompound tile = tiles.getCompoundTagAt(0);
        tile.removeTag("x");
        assertThrows(IOException.class, () -> files.decode(root));
        tile.setLong("x", 1L << 32);
        assertThrows(IOException.class, () -> files.decode(root));
        tile.setInteger("x", 3);
        assertThrows(IOException.class, () -> files.decode(root));
        tile.setInteger("x", 1);
        assertThrows(IOException.class, () -> files.decode(root));
        tile.setInteger("x", 2);
        tiles.appendTag(tile.copy());
        assertThrows(IOException.class, () -> files.decode(root));
        root.setString("TileEntities", "invalid");
        assertThrows(IOException.class, () -> files.decode(root));
    }

    @Test
    public void invalidOrDuplicateCellOffsetsCannotAliasAnotherCell() {
        SchematicFiles files = files(Map.of("mod:ore", 256));
        BlockPos origin = new BlockPos(0, 0, 0);
        BlockPos extent = new BlockPos(1, 0, 1);
        BlockPos outside = new BlockPos(2, 0, 0);
        BlockVariant ore = new BlockVariant("mod:ore", 1);
        BlockClipboard.Cell first = new BlockClipboard.Cell(origin, ore);
        assertThrows(IOException.class, () -> files.encode(new BlockClipboard(extent, List.of(first, first))));
        assertThrows(
            IOException.class,
            () -> files.encode(new BlockClipboard(extent, List.of(new BlockClipboard.Cell(outside, ore)))));
        for (BlockPos hole : List.of(origin, outside)) {
            BlockClipboard invalid = BlockClipboard.imported(extent, List.of(first), Set.of(hole), List.of());
            assertThrows(IOException.class, () -> files.encode(invalid));
        }
    }

    @Test
    public void repeatedSchematicsKeepThePitchHolesAndBlockEntities() throws IOException {
        BlockClipboard original = sample();
        BlockPos hole = new BlockPos(1, 0, 1);
        BlockClipboard source = BlockClipboard.imported(original.extent, original.cells, Set.of(hole), List.of());
        BlockClipboard row = SchematicRepeat.repeat(source, new SchematicRepeat.Grid(1, 1, 3, 0));
        assertEquals(new BlockPos(2, 1, 11), row.extent);
        assertEquals(3, row.blockEntities);
        assertEquals(9, row.cells.size());
        assertEquals(new BlockPos(2, 1, 11), row.cells.get(8).offset);
        assertEquals(Set.of(hole, new BlockPos(1, 0, 5), new BlockPos(1, 0, 9)), row.omitted);
        assertEquals(
            new BlockPos(5, 1, 3),
            SchematicRepeat.repeat(source, new SchematicRepeat.Grid(2, 1, 1, 0)).extent);
        assertEquals(
            new BlockPos(2, 3, 3),
            SchematicRepeat.repeat(source, new SchematicRepeat.Grid(1, 2, 1, 0)).extent);
        BlockClipboard entity = BlockClipboard
            .imported(source.extent, source.cells, Set.of(), List.of(new BlockClipboard.Entity(0, 0, 0, new byte[0])));
        assertThrows(
            IllegalArgumentException.class,
            () -> SchematicRepeat.repeat(entity, new SchematicRepeat.Grid(2, 1, 1, 0)));
        assertThrows(
            IllegalArgumentException.class,
            () -> SchematicRepeat.repeat(source, new SchematicRepeat.Grid(17, 1, 1, 0)));
    }

    @Test
    public void oversizedSpongeVolumeIsRejectedBeforeAllocatingCells() {
        NBTTagCompound file = new NBTTagCompound();
        file.setInteger("Version", 2);
        file.setShort("Width", (short) 512);
        file.setShort("Height", (short) 256);
        file.setShort("Length", (short) 512);
        IOException error = assertThrows(IOException.class, () -> files(IDS).decodeSponge(file));
        assertTrue(
            error.getMessage()
                .contains("exceeds"));
    }

    @Test
    public void numericOnlyFilesWarnAndWorldEditNibblesDecode() throws IOException {
        NBTTagCompound root = files(IDS).encode(sample());
        root.removeTag("SchematicaMapping");
        SchematicImport numeric = files(IDS).decode(root);
        assertEquals("numeric IDs only — may differ between packs", numeric.report());
        assertEquals(3, numeric.clipboard().cells.size());

        // GTNH WorldEdit keeps the even index in the low nibble and names ids in BlockMapping.
        NBTTagCompound mapping = new NBTTagCompound();
        mapping.setShort("gregtech:gt.blockmachines", (short) 3000);
        root.setTag("BlockMapping", mapping);
        root.setByteArray("AddBlocks", new byte[] { (byte) 0xB0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 });
        root.setTag("Entities", root.getTagList("TileEntities", 10));
        SchematicImport worldEdit = files(IDS).decode(root);
        assertEquals(new BlockVariant("gregtech:gt.blockmachines", 7), worldEdit.clipboard().cells.get(1).block);
        assertEquals("1 entity ignored", worldEdit.report());
    }

    @Test
    public void savesListsLoadsAndDeletesFiles() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("house", sample());
        File file = new File(folder.getRoot(), "house.schematic");
        try (DataInputStream in = new DataInputStream(
            new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(file.toPath()))))) {
            assertEquals(10, in.readByte());
            assertEquals("Schematic", in.readUTF());
        }
        List<Workspace.Schematic> listed = files.list();
        assertEquals(1, listed.size());
        assertEquals(
            "house",
            listed.get(0)
                .name());
        assertEquals(
            3,
            listed.get(0)
                .blocks());
        assertEquals(
            4,
            listed.get(0)
                .length());
        assertEquals(
            3,
            files.load("house")
                .clipboard().cells.size());
        assertThrows(IOException.class, () -> files.delete("house", -1));
        files.delete("house", file.lastModified());
        assertTrue(
            files.list()
                .isEmpty());
    }

    @Test
    public void sidecarRoundTripsWithoutChangingTheSchematic() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("plain", sample());
        byte[] png = { (byte) 0x89, 'P', 'N', 'G' };
        Workspace.Notes notes = new Workspace.Notes(
            "Worive",
            "A small tower",
            Workspace.Notes.tags(" tower, GT ,tower,, "));
        assertEquals(List.of("tower", "GT"), notes.tags());
        files.save("castles/keep", sample(), notes, png);

        File schematic = new File(folder.getRoot(), "castles/keep.schematic");
        assertArrayEquals(
            Files.readAllBytes(new File(folder.getRoot(), "plain.schematic").toPath()),
            Files.readAllBytes(schematic.toPath()));
        assertArrayEquals(
            png,
            Files.readAllBytes(
                files.sidecar("castles/keep", SchematicFiles.THUMBNAIL)
                    .toPath()));

        Map<String, Workspace.Schematic> listed = new HashMap<>();
        for (Workspace.Schematic entry : files.list()) listed.put(entry.name(), entry);
        assertEquals(Set.of("plain", "castles/keep"), listed.keySet());
        Workspace.Schematic keep = listed.get("castles/keep");
        assertEquals(notes, keep.notes());
        assertEquals(
            files.sidecar("castles/keep", SchematicFiles.THUMBNAIL)
                .toPath(),
            keep.thumbnail());
        assertEquals(List.of("gregtech", "minecraft"), keep.mods());
        assertEquals(
            Workspace.Notes.NONE,
            listed.get("plain")
                .notes());
        assertNull(
            listed.get("plain")
                .thumbnail());

        files.save("castles/keep", sample());
        assertFalse(
            files.sidecar("castles/keep", SchematicFiles.NOTES)
                .exists());
        assertFalse(
            files.sidecar("castles/keep", SchematicFiles.THUMBNAIL)
                .exists());
        files.save("castles/keep", sample(), notes, png);
        files.favorite("castles/keep", true);
        files.delete("castles/keep", schematic.lastModified());
        Workspace.Schematic removed = files.trash()
            .list()
            .get(0);
        assertEquals(notes, removed.notes());
        assertTrue(removed.favorite());
        assertArrayEquals(png, Files.readAllBytes((Path) removed.thumbnail()));
        assertEquals(
            1,
            files.list()
                .size());
        assertFalse(
            files.sidecar("castles/keep", SchematicFiles.NOTES)
                .exists());
        assertFalse(
            files.sidecar("castles/keep", SchematicFiles.THUMBNAIL)
                .exists());
        files.save("castles/keep", sample());
        assertThrows(IOException.class, () -> files.recover(removed.name(), removed.modified()));
        assertFalse(
            files.trash()
                .list()
                .isEmpty());
        files.delete("castles/keep", schematic.lastModified());
        assertEquals(
            2,
            files.trash()
                .list()
                .size());
        files.recover(removed.name(), removed.modified());
        assertTrue(schematic.isFile());
        assertEquals(
            1,
            files.trash()
                .list()
                .size());
        Workspace.Schematic restored = files.list()
            .stream()
            .filter(
                entry -> entry.name()
                    .equals("castles/keep"))
            .findFirst()
            .orElseThrow();
        assertTrue(restored.favorite());
        assertEquals(notes, restored.notes());
        assertArrayEquals(png, Files.readAllBytes((Path) restored.thumbnail()));
    }

    @Test
    public void listingCountsMissingEntriesForThisPack() throws IOException {
        files(IDS).save("machines", sample());
        Map<String, Integer> other = new HashMap<>(IDS);
        other.remove("gregtech:gt.blockmachines");
        other.remove("minecraft:chest");
        Workspace.Schematic listed = files(other).list()
            .get(0);
        assertEquals(2, listed.missing());
        assertEquals(3, listed.blocks());
        assertEquals(List.of("gregtech", "minecraft"), listed.mods());
        assertEquals("", listed.error());
        assertEquals(
            0,
            files(IDS).list()
                .get(0)
                .missing());
    }

    @Test
    public void unreadableSidecarListsWithoutNotes() throws IOException {
        SchematicFiles files = files(IDS);
        files.save("house", sample());
        Files.write(
            files.sidecar("house", SchematicFiles.NOTES)
                .toPath(),
            "{not json".getBytes());
        assertEquals(
            Workspace.Notes.NONE,
            files.list()
                .get(0)
                .notes());
    }

    @Test
    public void namesStayInTheFolder() {
        assertTrue(Workspace.Schematic.validName("My house (v2)"));
        for (String bad : new String[] { "", "../up", "a/b", "a\\b", ".hidden", "c:", "trailing." }) {
            assertFalse(bad, Workspace.Schematic.validName(bad));
        }
        assertTrue(Workspace.Schematic.validPath("castles/My keep"));
        for (String bad : new String[] { "../up", "a//b", "/abs", "a/", "a\\b" }) {
            assertFalse(bad, Workspace.Schematic.validPath(bad));
        }
    }

    private static NBTTagCompound entity(String id, double x, double y, double z) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", id);
        NBTTagList pos = new NBTTagList();
        for (double value : new double[] { x, y, z }) pos.appendTag(new NBTTagDouble(value));
        tag.setTag("Pos", pos);
        return tag;
    }

    @Test
    public void entitiesRoundTripRelativeToTheMinimumCorner() throws IOException {
        BlockClipboard base = sample();
        NBTTagCompound frame = entity("ItemFrame", 1.5, 1.25, 2.0625);
        frame.setInteger("TileX", 1);
        frame.setInteger("TileY", 1);
        frame.setInteger("TileZ", 3);
        BlockClipboard withEntities = BlockClipboard.imported(
            base.extent,
            base.cells,
            Set.of(),
            List.of(new BlockClipboard.Entity(1.5, 1.25, 2.0625, CompressedStreamTools.compress(frame))));
        SchematicFiles files = files(IDS);
        files.save("framed", withEntities);
        BlockClipboard loaded = files.load("framed")
            .clipboard();
        assertEquals(1, loaded.entities.size());
        BlockClipboard.Entity entity = loaded.entities.get(0);
        assertEquals(2.0625, entity.z(), 1e-9);
        NBTTagCompound data = CompressedStreamTools.func_152457_a(entity.data(), NBTSizeTracker.field_152451_a);
        assertEquals("ItemFrame", data.getString("id"));
        assertEquals(3, data.getInteger("TileZ"));

        // GTNH WorldEdit stores world positions with the minimum corner in WEOrigin; outside entities are reported.
        NBTTagCompound root = files.encode(base);
        root.setInteger("WEOriginX", 100);
        root.setInteger("WEOriginY", 60);
        root.setInteger("WEOriginZ", -20);
        NBTTagList entities = new NBTTagList();
        NBTTagCompound placed = entity("ItemFrame", 101.5, 61.25, -17.9375);
        placed.setInteger("TileX", 101);
        placed.setInteger("TileY", 61);
        placed.setInteger("TileZ", -17);
        entities.appendTag(placed);
        entities.appendTag(entity("Pig", 50, 61, -18));
        root.setTag("Entities", entities);
        SchematicImport worldEdit = files.decode(root);
        assertEquals("1 entity ignored", worldEdit.report());
        BlockClipboard.Entity moved = worldEdit.clipboard().entities.get(0);
        assertEquals(1.5, moved.x(), 1e-9);
        assertEquals(1.25, moved.y(), 1e-9);
        assertEquals(2.0625, moved.z(), 1e-9);
        assertEquals(
            3,
            CompressedStreamTools.func_152457_a(moved.data(), NBTSizeTracker.field_152451_a)
                .getInteger("TileZ"));
    }

    @Test
    public void worldEditAddBlocks2And3ExtendIds() throws IOException {
        NBTTagCompound root = alpha(0, 7);
        root.setByteArray("Blocks", new byte[] { 1, (byte) 0xB8 });
        root.removeTag("SchematicaMapping");
        // Id 0x12BB8 at index 1: bits 8–11 and 12–15 in the high (odd) nibbles, bits 16–23 a byte per block.
        root.setByteArray("AddBlocks", new byte[] { (byte) 0xB0 });
        root.setByteArray("AddBlocks2", new byte[] { 0x20 });
        root.setByteArray("AddBlocks3", new byte[] { 0, 1 });
        NBTTagCompound extended = new NBTTagCompound();
        extended.setInteger("gregtech:gt.blockmachines", 0x12BB8);
        root.setTag("BlockMapping", new NBTTagCompound());
        root.setTag("BlockMappingE", extended);
        SchematicImport loaded = files(IDS).decode(root);
        assertEquals(new BlockVariant("gregtech:gt.blockmachines", 7), loaded.clipboard().cells.get(1).block);
    }

    private static NBTTagCompound sponge(int version) {
        NBTTagCompound palette = new NBTTagCompound();
        palette.setInteger("minecraft:air", 0);
        palette.setInteger("minecraft:oak_log[axis=x]", 1);
        palette.setInteger("minecraft:granite", 2);
        palette.setInteger("minecraft:oak_stairs[facing=north,half=top,shape=straight,waterlogged=false]", 300);
        NBTTagCompound schematic = new NBTTagCompound();
        schematic.setInteger("Version", version);
        schematic.setShort("Width", (short) 2);
        schematic.setShort("Height", (short) 1);
        schematic.setShort("Length", (short) 2);
        schematic.setIntArray("Offset", new int[] { 5, 6, 7 });
        NBTTagCompound blocks = version == 3 ? new NBTTagCompound() : schematic;
        blocks.setTag("Palette", palette);
        // Indices 1, 0, 300, 2 as varints: 300 takes two bytes.
        blocks.setByteArray(version == 3 ? "Data" : "BlockData", new byte[] { 1, 0, (byte) 0xAC, 0x02, 2 });
        NBTTagList chests = new NBTTagList();
        chests.appendTag(new NBTTagCompound());
        blocks.setTag("BlockEntities", chests);
        NBTTagList entities = new NBTTagList();
        entities.appendTag(entity("minecraft:pig", 1, 0, 1));
        schematic.setTag("Entities", entities);
        if (version != 3) return schematic;
        schematic.setTag("Blocks", blocks);
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("Schematic", schematic);
        return root;
    }

    @Test
    public void spongeSchematicsDecodeTheirPaletteAndReportUnmappedStates() throws IOException {
        Map<String, Integer> ids = Map.of("minecraft:log", 17, "minecraft:oak_stairs", 53);
        for (int version = 1; version <= 3; version++) {
            SchematicImport loaded = files(ids).decodeSponge(sponge(version));
            BlockClipboard clipboard = loaded.clipboard();
            assertEquals(new BlockPos(1, 0, 1), clipboard.extent);
            assertEquals(2, clipboard.cells.size());
            assertEquals(new BlockVariant("minecraft:log", 4), clipboard.cells.get(0).block);
            assertEquals(new BlockPos(0, 0, 1), clipboard.cells.get(1).offset);
            assertEquals(new BlockVariant("minecraft:oak_stairs", 7), clipboard.cells.get(1).block);
            assertEquals(
                List.of(new SchematicImport.Missing("minecraft:granite", List.of(new BlockPos(1, 0, 1)))),
                loaded.missing());
            assertEquals(Set.of(new BlockPos(1, 0, 1)), clipboard.omitted);
            assertEquals(
                "1 block type missing (minecraft: 1) · 1 entity ignored · 1 block entity placed without data",
                loaded.report());
        }

        File file = new File(folder.getRoot(), "tower.schem");
        try (java.io.OutputStream out = Files.newOutputStream(file.toPath())) {
            CompressedStreamTools.writeCompressed(sponge(2), out);
        }
        SchematicFiles files = files(ids);
        Workspace.Schematic listed = files.list()
            .get(0);
        assertEquals("tower.schem", listed.name());
        assertEquals(3, listed.blocks());
        assertEquals(
            2,
            files.load("tower.schem")
                .clipboard().cells.size());
        assertThrows(IOException.class, () -> files.save("tower.schem", sample()));
        SchematicImport tower = files.load("tower.schem");
        files.save("converted", tower.clipboard());
        assertEquals(
            tower.missing(),
            files.load("converted")
                .missing());
    }

    @Test
    public void spongeVarintsDecodeAndRejectTruncation() throws IOException {
        assertArrayEquals(
            new int[] { 300, 5, 0x7FFFFFFF },
            SchematicFiles.varints(new byte[] { (byte) 0xAC, 0x02, 5, -1, -1, -1, -1, 7 }, 3));
        assertThrows(IOException.class, () -> SchematicFiles.varints(new byte[] { (byte) 0xAC }, 1));
        assertThrows(IOException.class, () -> SchematicFiles.varints(new byte[] { -1, -1, -1, -1, 16 }, 1));
        assertThrows(IOException.class, () -> SchematicFiles.varints(new byte[] { 1, 2 }, 1));
    }

    @Test
    public void invalidSpongePaletteIdsCannotOverwriteValidStates() {
        NBTTagCompound root = sponge(2);
        NBTTagCompound palette = root.getCompoundTag("Palette");
        palette.setInteger("other:ore", 1);
        assertThrows(IOException.class, () -> files(IDS).decodeSponge(root));
        palette.setLong("other:ore", 1L << 32);
        assertThrows(IOException.class, () -> files(IDS).decodeSponge(root));
    }

    @Test
    public void spongeStatesMapOnlyExactEquivalents() {
        java.util.function.Predicate<String> any = name -> true;
        assertEquals(
            new BlockVariant("minecraft:grass", 0),
            SpongeBlocks.map("minecraft:grass_block[snowy=true]", any));
        assertEquals(new BlockVariant("minecraft:wool", 8), SpongeBlocks.map("minecraft:light_gray_wool", any));
        assertEquals(
            new BlockVariant("minecraft:double_wooden_slab", 5),
            SpongeBlocks.map("minecraft:dark_oak_slab[type=double,waterlogged=false]", any));
        assertEquals(new BlockVariant("minecraft:flowing_water", 3), SpongeBlocks.map("minecraft:water[level=3]", any));
        assertEquals(
            new BlockVariant("gregtech:gt.blockcasings", 0),
            SpongeBlocks.map("gregtech:gt.blockcasings", any));
        // Same name, different block: modern grass is the plant.
        assertNull(SpongeBlocks.map("minecraft:grass", any));
        assertNull(SpongeBlocks.map("minecraft:oak_slab[type=bottom,waterlogged=true]", any));
        assertNull(SpongeBlocks.map("minecraft:redstone_ore[lit=false]", any));
        assertNull(SpongeBlocks.map("othermod:thing[facing=up]", any));
        assertNull(SpongeBlocks.map("othermod:thing", name -> false));
    }
}
