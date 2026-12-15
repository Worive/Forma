package com.worive.forma.client;

import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import net.minecraft.block.Block;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagList;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SchematicPayload;
import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

import cpw.mods.fml.common.registry.FMLControlledNamespacedRegistry;
import cpw.mods.fml.common.registry.GameData;

/**
 * Reads and writes MCEdit "Alpha" {@code .schematic} files in the folder Schematica uses. Files carry a
 * SchematicaMapping of registry names to numeric ids, so they load by name in another pack. Also reads Sponge
 * {@code .schem} files, listed under their full file name.
 */
final class SchematicFiles {

    static final String EXTENSION = ".schematic";
    static final String SPONGE = ".schem";
    private static final int COMPOUND = 10;
    private static final int INT_ARRAY = 11;
    private static final String OMITTED = "FormaOmitted";
    static final String NOTES = ".forma.json";
    private static final String FAVORITE = ".forma.favorite";
    static final String THUMBNAIL = ".forma.png";

    private static final int MAX_CELLS = Math.max(1, Integer.getInteger("forma.schematicMaxCells", 4_194_304));
    private static final long MAX_NBT = 64L * 1024 * 1024;
    private static final ExecutorService INDEXER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Forma schematic index");
        thread.setDaemon(true);
        return thread;
    });

    private final File folder;
    private final ToIntFunction<String> ids;
    private final IntFunction<String> names;
    private final Map<File, Scan> scans = new ConcurrentHashMap<>();

    SchematicFiles(File folder, ToIntFunction<String> ids, IntFunction<String> names) {
        this.folder = folder;
        this.ids = ids;
        this.names = names;
    }

    /** Snapshot numeric mappings on the client thread before indexing on a worker. */
    static SchematicFiles game(File gameDirectory) {
        FMLControlledNamespacedRegistry<Block> blocks = GameData.getBlockRegistry();
        Map<String, Integer> byName = new HashMap<>();
        Map<Integer, String> byId = new HashMap<>();
        for (Object key : blocks.getKeys()) {
            String name = key.toString();
            int id = blocks.getId(name);
            byName.put(name, id);
            byId.put(id, name);
        }
        return new SchematicFiles(
            new File(gameDirectory, "schematics"),
            name -> byName.getOrDefault(name, -1),
            byId::get);
    }

    Future<List<Workspace.Schematic>> index(boolean namesOnly) {
        return INDEXER.submit(() -> list(namesOnly));
    }

    void openFolder() throws IOException {
        openFolder(folder);
    }

    static void openFolder(File folder) throws IOException {
        Files.createDirectories(folder.toPath());
        if (Desktop.isDesktopSupported() && Desktop.getDesktop()
            .isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop()
                .open(folder);
            return;
        }
        if (System.getProperty("os.name")
            .startsWith("Linux") && System.getenv("DISPLAY") != null) {
            new ProcessBuilder("xdg-open", folder.getAbsolutePath()).redirectErrorStream(true)
                .redirectOutput(new File("/dev/null"))
                .start();
            return;
        }
        throw new IOException("No desktop file manager is available for " + folder.getAbsolutePath());
    }

    /** Every schematic under the folder and its subfolders, newest first. */
    List<Workspace.Schematic> list() throws IOException {
        return list(false);
    }

    private List<Workspace.Schematic> list(boolean namesOnly) throws IOException {
        if (!folder.exists()) return new ArrayList<>();
        if (!folder.isDirectory()) throw new IOException("Cannot read " + folder);
        Path root = folder.toPath();
        List<Path> files = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {

            @Override
            public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attributes) {
                if (Thread.currentThread()
                    .isInterrupted()) return FileVisitResult.TERMINATE;
                // Hidden directories include every archived version. Only read those on an explicit History request.
                return !path.equals(root) && path.getFileName()
                    .toString()
                    .startsWith(".") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                String file = path.getFileName()
                    .toString();
                if (attributes.isRegularFile() && (file.endsWith(EXTENSION) || file.endsWith(SPONGE))) files.add(path);
                return FileVisitResult.CONTINUE;
            }
        });
        List<Workspace.Schematic> schematics = new ArrayList<>();
        for (Path path : files) {
            if (Thread.currentThread()
                .isInterrupted()) throw new IOException("Schematic scan cancelled");
            String name = root.relativize(path)
                .toString()
                .replace(File.separatorChar, '/');
            if (name.endsWith(EXTENSION)) name = name.substring(0, name.length() - EXTENSION.length());
            if (!Workspace.Schematic.validPath(name)) continue;
            File file = path.toFile();
            if (namesOnly) {
                schematics.add(Workspace.Schematic.unreadable(name, file.lastModified(), ""));
                continue;
            }
            Workspace.Schematic scanned = scanned(name, file);
            File thumbnail = sidecar(name, THUMBNAIL);
            schematics.add(
                new Workspace.Schematic(
                    name,
                    scanned.width(),
                    scanned.height(),
                    scanned.length(),
                    scanned.blocks(),
                    scanned.modified(),
                    scanned.error(),
                    notes(name),
                    scanned.mods(),
                    scanned.missing(),
                    Files.isRegularFile(thumbnail.toPath(), LinkOption.NOFOLLOW_LINKS) ? thumbnail.toPath() : null,
                    Files.isRegularFile(sidecar(name, FAVORITE).toPath(), LinkOption.NOFOLLOW_LINKS),
                    !name.endsWith(SPONGE) && Files.isDirectory(history(file.toPath()), LinkOption.NOFOLLOW_LINKS)));
        }
        schematics.sort((a, b) -> Long.compare(b.modified(), a.modified()));
        return schematics;
    }

    /** The file's size, blocks, mods, and missing registry entries, decoded once per file version. */
    private Workspace.Schematic scanned(String name, File file) {
        long modified = file.lastModified();
        long size = file.length();
        Scan cached = scans.get(file);
        if (cached != null && cached.modified == modified && cached.size == size) return cached.schematic;
        Workspace.Schematic schematic;
        try {
            SchematicImport imported = load(name);
            BlockPos extent = imported.clipboard().extent;
            long count = imported.clipboard().cells.size();
            Set<String> mods = new TreeSet<>();
            for (BlockClipboard.Cell cell : imported.clipboard().cells) mods.add(namespace(cell.block.registry()));
            for (SchematicImport.Missing missing : imported.missing()) {
                count += missing.offsets()
                    .size();
                if (!missing.registry()
                    .startsWith("#")) mods.add(namespace(missing.registry()));
            }
            schematic = new Workspace.Schematic(
                name,
                extent.x + 1,
                extent.y + 1,
                extent.z + 1,
                count,
                file.lastModified(),
                "",
                Workspace.Notes.NONE,
                new ArrayList<>(mods),
                imported.missing()
                    .size(),
                null);
        } catch (VolumeLimit limit) {
            schematic = Workspace.Schematic.unreadable(name, modified, "Too large");
        } catch (IOException | RuntimeException exception) {
            schematic = Workspace.Schematic.unreadable(name, modified, "Unreadable file");
        }
        scans.put(file, new Scan(modified, size, schematic));
        return schematic;
    }

    private record Scan(long modified, long size, Workspace.Schematic schematic) {}

    private static String namespace(String registry) {
        int colon = registry.indexOf(':');
        return colon > 0 ? registry.substring(0, colon) : "minecraft";
    }

    /** The sidecar notes of a schematic, or none when it has no readable sidecar. */
    Workspace.Notes notes(String name) {
        File json = sidecar(name, NOTES);
        if (!Files.isRegularFile(json.toPath(), LinkOption.NOFOLLOW_LINKS)) return Workspace.Notes.NONE;
        try (Reader reader = Files.newBufferedReader(json.toPath(), StandardCharsets.UTF_8)) {
            JsonObject object = new JsonParser().parse(reader)
                .getAsJsonObject();
            List<String> tags = new ArrayList<>();
            if (object.has("tags")) for (JsonElement tag : object.getAsJsonArray("tags")) tags.add(tag.getAsString());
            return new Workspace.Notes(string(object, "author"), string(object, "description"), tags);
        } catch (IOException | RuntimeException exception) {
            return Workspace.Notes.NONE;
        }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) ? object.get(key)
            .getAsString() : "";
    }

    void save(String name, BlockClipboard clipboard) throws IOException {
        save(name, clipboard, Workspace.Notes.NONE, null);
    }

    /**
     * Writes the schematic, then its sidecar notes and PNG thumbnail next to it. The schematic file stays plain so
     * Schematica and WorldEdit read it; a save without notes or thumbnail removes a stale sidecar.
     */
    void save(String name, BlockClipboard clipboard, Workspace.Notes notes, byte[] thumbnail) throws IOException {
        save(name, clipboard, notes, thumbnail, true);
    }

    void save(String name, BlockClipboard clipboard, Workspace.Notes notes, byte[] thumbnail, boolean overwrite)
        throws IOException {
        if (name.endsWith(SPONGE)) throw new IOException("Sponge .schem files are read-only");
        ByteArrayOutputStream schematic = new ByteArrayOutputStream();
        writeNamed(encode(clipboard), schematic);
        byte[] metadata = null;
        if (!notes.empty()) {
            JsonObject object = new JsonObject();
            object.addProperty("author", notes.author());
            object.addProperty("description", notes.description());
            JsonArray tags = new JsonArray();
            for (String tag : notes.tags()) tags.add(new JsonPrimitive(tag));
            object.add("tags", tags);
            metadata = new GsonBuilder().setPrettyPrinting()
                .create()
                .toJson(object)
                .getBytes(StandardCharsets.UTF_8);
        }
        Path target = file(name).toPath();
        try (StagedFile main = new StagedFile(target, schematic.toByteArray());
            StagedFile json = new StagedFile(sidecar(name, NOTES).toPath(), metadata);
            StagedFile png = new StagedFile(sidecar(name, THUMBNAIL).toPath(), thumbnail)) {
            if (clipboard.blockEntities > 0 || !clipboard.entities.isEmpty()) {
                // Check the completed file under the reader's NBT limit before replacing an older version.
                try {
                    read(main.temporary.toFile());
                } catch (RuntimeException invalid) {
                    throw new IOException("Cannot read the saved schematic", invalid);
                }
            }
            publish(name, overwrite, main, json, png);
        }
    }

    private void publish(String name, boolean overwrite, StagedFile main, StagedFile json, StagedFile png)
        throws IOException {
        if (overwrite && !Files.notExists(main.target)) archive(name, main.target);
        main.publish(overwrite);
        scans.remove(main.target.toFile());
        try {
            json.publish(true);
            png.publish(true);
        } catch (IOException failure) {
            throw new SidecarFailure(failure);
        }
    }

    void favorite(String name, boolean favorite) throws IOException {
        if (!file(name).isFile()) throw new IOException("Schematic no longer exists");
        try (StagedFile star = new StagedFile(sidecar(name, FAVORITE).toPath(), favorite ? new byte[0] : null)) {
            star.publish(true);
        }
    }

    private static Path history(Path file) {
        return file.getParent()
            .resolve(".forma-versions")
            .resolve(file.getFileName());
    }

    private Path history(String name) throws IOException {
        if (name.endsWith(SPONGE)) throw new IOException("Sponge .schem files are read-only");
        Path directory = history(file(name).toPath());
        rejectLinks(directory);
        return directory;
    }

    /** Publish the raw files as one snapshot so even unknown tags and unreadable content survive replacement. */
    private void archive(String name, Path target) throws IOException {
        Path directory = history(name);
        Files.createDirectories(directory);
        Path pending = Files.createTempDirectory(directory, ".pending-");
        try {
            Files.copy(target, pending.resolve("build"));
            for (String suffix : List.of(NOTES, THUMBNAIL)) {
                Path source = sidecar(name, suffix).toPath();
                if (Files.isSymbolicLink(source)) throw new IOException("Linked sidecar");
                if (!Files.notExists(source)) Files.copy(source, pending.resolve(suffix));
            }
            long id = System.currentTimeMillis();
            while (Files.exists(directory.resolve(Long.toString(id)), LinkOption.NOFOLLOW_LINKS)) id++;
            Files.move(pending, directory.resolve(Long.toString(id)));
        } finally {
            if (Files.exists(pending)) {
                for (String part : List.of("build", NOTES, THUMBNAIL)) Files.deleteIfExists(pending.resolve(part));
                Files.deleteIfExists(pending);
            }
        }
    }

    List<Long> versions(String name) throws IOException {
        Path directory = history(name);
        if (!Files.isDirectory(directory)) return List.of();
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS))
                .map(
                    entry -> entry.getFileName()
                        .toString())
                .filter(id -> id.matches("[0-9]{1,18}"))
                .map(Long::valueOf)
                .sorted(Comparator.reverseOrder())
                .collect(Collectors.toList());
        }
    }

    private Path snapshot(String name, long version) throws IOException {
        Path path = history(name).resolve(Long.toString(version));
        rejectLinks(path);
        for (String part : List.of("build", NOTES, THUMBNAIL)) {
            if (Files.isSymbolicLink(path.resolve(part))) throw new IOException("Linked snapshot file");
        }
        return path;
    }

    SchematicImport loadVersion(String name, long version) throws IOException {
        return load(
            snapshot(name, version).resolve("build")
                .toFile(),
            false);
    }

    void restore(String name, long version) throws IOException {
        Path source = snapshot(name, version);
        Path target = file(name).toPath();
        try (StagedFile main = new StagedFile(target, source.resolve("build"));
            StagedFile json = new StagedFile(sidecar(name, NOTES).toPath(), source.resolve(NOTES));
            StagedFile png = new StagedFile(sidecar(name, THUMBNAIL).toPath(), source.resolve(THUMBNAIL))) {
            if (main.temporary == null) throw new IOException("Missing snapshot");
            publish(name, true, main, json, png);
        }
    }

    static final class SidecarFailure extends IOException {

        SidecarFailure(IOException cause) {
            super("Schematic saved, but notes or thumbnail could not be updated: " + cause.getMessage(), cause);
        }
    }

    /** Prepare every replacement before publishing the schematic. A null payload removes a stale sidecar. */
    private static final class StagedFile implements AutoCloseable {

        private final Path target;
        private final Path temporary;

        StagedFile(Path target, Path source) throws IOException {
            this(target, null, source);
        }

        StagedFile(Path target, byte[] bytes) throws IOException {
            this(target, bytes, null);
        }

        private StagedFile(Path target, byte[] bytes, Path source) throws IOException {
            this.target = target;
            if (Files.isDirectory(target)) throw new IOException("Expected a file at " + target.getFileName());
            Files.createDirectories(target.getParent());
            temporary = bytes == null && (source == null || Files.notExists(source)) ? null
                : Files.createTempFile(target.getParent(), ".forma-", ".tmp");
            if (temporary != null) {
                try {
                    if (source == null) Files.write(temporary, bytes);
                    else Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    close();
                    throw failure;
                }
            }
        }

        void publish(boolean overwrite) throws IOException {
            if (temporary == null) Files.deleteIfExists(target);
            else if (overwrite)
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temporary, target);
        }

        @Override
        public void close() throws IOException {
            if (temporary != null) Files.deleteIfExists(temporary);
        }
    }

    SchematicImport load(String name) throws IOException {
        return load(file(name), name.endsWith(SPONGE));
    }

    private SchematicImport load(File file, boolean sponge) throws IOException {
        try {
            NBTTagCompound root = read(file);
            return sponge ? decodeSponge(root) : decode(root);
        } catch (RuntimeException failure) {
            throw new IOException("Invalid or oversized schematic", failure);
        }
    }

    SchematicFiles trash() throws IOException {
        File trash = new File(folder, ".forma-trash");
        rejectLinks(trash.toPath());
        return new SchematicFiles(trash, ids, names);
    }

    /** Keep each deletion separate, including multiple versions of the same relative path. */
    void delete(String name, long modified) throws IOException {
        SchematicFiles trash = trash();
        long stamp = System.currentTimeMillis();
        while (Files.exists(new File(trash.folder, Long.toString(stamp)).toPath(), LinkOption.NOFOLLOW_LINKS)) stamp++;
        moveBundle(name, modified, trash, stamp + "/" + name);
    }

    void recover(String entry, long modified) throws IOException {
        int slash = entry.indexOf('/');
        if (slash < 1 || !entry.substring(0, slash)
            .matches("[0-9]+")) throw new IOException("Invalid trash entry");
        SchematicFiles trash = trash();
        Path directory = trash.file(entry)
            .toPath()
            .getParent();
        trash.moveBundle(entry, modified, this, entry.substring(slash + 1));
        // Empty directories are harmless if another process started using them during recovery.
        while (!directory.equals(trash.folder.toPath())) {
            try {
                Files.delete(directory);
            } catch (IOException occupied) {
                break;
            }
            directory = directory.getParent();
        }
    }

    /** Preflight the whole bundle, move the schematic last and never overwrite a new file on restore. */
    private void moveBundle(String name, long modified, SchematicFiles destination, String next) throws IOException {
        File source = file(name);
        File target = destination.file(next);
        if (!source.isFile() || source.lastModified() != modified)
            throw new IOException("Schematic changed. Try again.");
        List<Path> from = new ArrayList<>();
        List<Path> to = new ArrayList<>();
        for (String part : List.of(FAVORITE, NOTES, THUMBNAIL, "")) {
            Path original = (part.isEmpty() ? source : sidecar(name, part)).toPath();
            Path output = (part.isEmpty() ? target : destination.sidecar(next, part)).toPath();
            if (!Files.notExists(output, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("A schematic or companion file already exists at the destination");
            if (!part.isEmpty() && Files.notExists(original, LinkOption.NOFOLLOW_LINKS)) continue;
            if (!Files.isRegularFile(original, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Invalid schematic file");
            from.add(original);
            to.add(output);
        }
        Files.createDirectories(
            target.toPath()
                .getParent());
        int moved = 0;
        try {
            for (; moved < from.size(); moved++) Files.move(from.get(moved), to.get(moved));
        } catch (IOException failure) {
            while (moved > 0) {
                moved--;
                try {
                    Files.move(to.get(moved), from.get(moved));
                } catch (IOException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        scans.remove(source);
        destination.scans.remove(target);
    }

    private File file(String name) throws IOException {
        if (!Workspace.Schematic.validPath(name)) throw new IOException("Invalid schematic name");
        File file = new File(folder, name.endsWith(SPONGE) ? name : name + EXTENSION);
        rejectLinks(file.toPath());
        return file;
    }

    private void rejectLinks(Path target) throws IOException {
        for (Path path = target; !path.equals(folder.toPath()); path = path.getParent()) {
            if (Files.isSymbolicLink(path)) throw new IOException("Linked schematic path");
        }
    }

    /**
     * {@code keep.forma.json} beside {@code keep.schematic}, and {@code keep.schem.forma.json} beside a Sponge file.
     */
    File sidecar(String name, String suffix) {
        return new File(folder, name + suffix);
    }

    private static NBTTagCompound read(File file) throws IOException {
        try (InputStream in = new FileInputStream(file);
            DataInputStream data = new DataInputStream(new GZIPInputStream(in))) {
            return CompressedStreamTools.func_152456_a(data, new NBTSizeTracker(MAX_NBT));
        }
    }

    /** Writes gzip NBT with the root named "Schematic", as WorldEdit and MCEdit do. */
    static void writeNamed(NBTTagCompound root, OutputStream out) throws IOException {
        ByteArrayOutputStream unnamed = new ByteArrayOutputStream();
        CompressedStreamTools.write(root, new DataOutputStream(unnamed));
        byte[] bytes = unnamed.toByteArray();
        GZIPOutputStream gzip = new GZIPOutputStream(out);
        DataOutputStream data = new DataOutputStream(gzip);
        data.writeByte(COMPOUND);
        data.writeUTF("Schematic");
        // Skip the tag type and the empty name the game wrote.
        data.write(bytes, 3, bytes.length - 3);
        data.flush();
        gzip.finish();
    }

    private static final class VolumeLimit extends IOException {

        VolumeLimit() {
            super("Schematic exceeds " + MAX_CELLS + " cells");
        }
    }

    private static void checkVolume(long volume) throws VolumeLimit {
        if (volume > MAX_CELLS) throw new VolumeLimit();
    }

    NBTTagCompound encode(BlockClipboard clipboard) throws IOException {
        int width = clipboard.extent.x + 1;
        int height = clipboard.extent.y + 1;
        int length = clipboard.extent.z + 1;
        long volume = (long) width * height * length;
        if (width > Short.MAX_VALUE || height > Short.MAX_VALUE
            || length > Short.MAX_VALUE
            || volume > Integer.MAX_VALUE - 8) throw new IOException("Too large for a schematic file");
        checkVolume(volume);
        if (SchematicPayload.bytes(clipboard) > MAX_NBT - 3 * volume)
            throw new IOException("Too much block entity or entity data");
        byte[] blocks = new byte[(int) volume];
        byte[] data = new byte[blocks.length];
        byte[] add = new byte[(blocks.length + 1) / 2];
        boolean extended = false;
        NBTTagCompound mapping = new NBTTagCompound();
        NBTTagList tiles = new NBTTagList();
        Set<BlockPos> omitted = new HashSet<>(clipboard.omitted);
        for (BlockClipboard.Cell cell : clipboard.cells) {
            int id = ids.applyAsInt(cell.block.registry());
            BlockPos at = cell.offset;
            if (id <= 0) {
                omitted.add(at);
                continue;
            }
            int index = (at.y * length + at.z) * width + at.x;
            blocks[index] = (byte) id;
            data[index] = (byte) cell.block.metadata();
            // Schematica's nibble order: the even index takes the high four bits.
            if (id > 255) {
                extended = true;
                add[index >> 1] |= (byte) ((index & 1) == 0 ? (id >> 8 & 0xF) << 4 : id >> 8 & 0xF);
            }
            mapping.setShort(cell.block.registry(), (short) id);
            if (cell.data != null) {
                NBTTagCompound tile = CompressedStreamTools.func_152457_a(cell.data, NBTSizeTracker.field_152451_a);
                tile.setInteger("x", at.x);
                tile.setInteger("y", at.y);
                tile.setInteger("z", at.z);
                tiles.appendTag(tile);
            }
        }
        NBTTagCompound root = new NBTTagCompound();
        root.setShort("Width", (short) width);
        root.setShort("Height", (short) height);
        root.setShort("Length", (short) length);
        root.setString("Materials", "Alpha");
        root.setByteArray("Blocks", blocks);
        if (extended) root.setByteArray("AddBlocks", add);
        root.setByteArray("Data", data);
        root.setTag("TileEntities", tiles);
        NBTTagList entities = new NBTTagList();
        // Positions are already relative to the minimum corner; Forma writes no WEOrigin.
        for (BlockClipboard.Entity entity : clipboard.entities) {
            entities.appendTag(CompressedStreamTools.func_152457_a(entity.data(), NBTSizeTracker.field_152451_a));
        }
        root.setTag("Entities", entities);
        root.setInteger("WEOffsetX", 0);
        root.setInteger("WEOffsetY", 0);
        root.setInteger("WEOffsetZ", 0);
        root.setTag("SchematicaMapping", mapping);
        if (!omitted.isEmpty()) {
            // Legacy editors see air. Forma preserves holes when this file returns to its clipboard.
            int[] indices = omitted.stream()
                .mapToInt(at -> (at.y * length + at.z) * width + at.x)
                .sorted()
                .toArray();
            root.setIntArray(OMITTED, indices);
        }
        return root;
    }

    SchematicImport decode(NBTTagCompound root) throws IOException {
        if (!root.getString("Materials")
            .equals("Alpha")) throw new IOException("Unsupported schematic materials");
        int width = root.getShort("Width");
        int height = root.getShort("Height");
        int length = root.getShort("Length");
        byte[] blocks = root.getByteArray("Blocks");
        byte[] data = root.getByteArray("Data");
        if (width <= 0 || height <= 0
            || length <= 0
            || blocks.length != (long) width * height * length
            || data.length != blocks.length) throw new IOException("Corrupt schematic");
        checkVolume(blocks.length);
        boolean worldEdit = worldEdit(root);
        NBTTagCompound mapping = root.getCompoundTag(worldEdit ? "BlockMapping" : "SchematicaMapping");
        Map<Integer, String> named = new HashMap<>();
        for (String name : mapping.func_150296_c()) named.put(mapping.getShort(name) & 0xFFFF, name);
        // GTNH WorldEdit names ids past 65535 in BlockMappingE.
        NBTTagCompound extended = worldEdit ? root.getCompoundTag("BlockMappingE") : new NBTTagCompound();
        for (String name : extended.func_150296_c()) named.put(extended.getInteger(name), name);
        byte[][] add = add(root);
        Set<BlockPos> omitted = new HashSet<>();
        if (root.hasKey(OMITTED) && !root.hasKey(OMITTED, INT_ARRAY)) throw new IOException("Corrupt omitted cells");
        for (int index : root.getIntArray(OMITTED)) {
            if (index < 0 || index >= blocks.length || id(blocks, add, index, !worldEdit) != 0) {
                throw new IOException("Corrupt omitted cells");
            }
            omitted.add(offset(index, width, length));
        }
        int savedOmissions = omitted.size();
        Map<Integer, String> resolved = new HashMap<>();
        Map<String, List<BlockPos>> missing = new TreeMap<>();
        Map<Integer, BlockClipboard.Cell> cells = new HashMap<>();
        for (int index = 0; index < blocks.length; index++) {
            int id = id(blocks, add, index, !worldEdit);
            if (id == 0) continue;
            BlockPos offset = offset(index, width, length);
            String registry = resolved.computeIfAbsent(id, key -> resolve(key, named));
            if (registry.isEmpty()) {
                missing.computeIfAbsent(named.getOrDefault(id, "#" + id), key -> new ArrayList<>())
                    .add(offset);
                omitted.add(offset);
            } else {
                cells.put(index, new BlockClipboard.Cell(offset, new BlockVariant(registry, data[index] & 0xF)));
            }
        }
        Map<BlockPos, Integer> machineIds = new HashMap<>();
        NBTTagList tiles = root.getTagList("TileEntities", COMPOUND);
        for (int i = 0; i < tiles.tagCount(); i++) {
            NBTTagCompound tile = tiles.getCompoundTagAt(i);
            int x = tile.getInteger("x");
            int y = tile.getInteger("y");
            int z = tile.getInteger("z");
            if (x < 0 || y < 0 || z < 0 || x >= width || y >= height || z >= length) continue;
            int index = (y * length + z) * width + x;
            BlockClipboard.Cell cell = cells.get(index);
            if (cell != null) {
                if (SchematicImport.GT_MACHINES.equals(cell.block.registry())) {
                    // The last tile at a duplicate offset owns both the payload and its identity.
                    int id = tile.getInteger("mID");
                    if (id > 0 && id <= Short.MAX_VALUE) machineIds.put(cell.offset, id);
                    else machineIds.remove(cell.offset);
                }
                cells
                    .put(index, new BlockClipboard.Cell(cell.offset, cell.block, CompressedStreamTools.compress(tile)));
            }
        }
        List<BlockClipboard.Cell> ordered = new ArrayList<>(cells.size());
        for (int index = 0; index < blocks.length; index++) {
            BlockClipboard.Cell cell = cells.get(index);
            if (cell != null) ordered.add(cell);
        }
        // GTNH WorldEdit saves entities at world positions, with the minimum corner in WEOrigin.
        int[] origin = { root.getInteger("WEOriginX"), root.getInteger("WEOriginY"), root.getInteger("WEOriginZ") };
        List<BlockClipboard.Entity> entities = new ArrayList<>();
        NBTTagList saved = root.getTagList("Entities", COMPOUND);
        for (int i = 0; i < saved.tagCount(); i++) {
            BlockClipboard.Entity entity = entity(saved.getCompoundTagAt(i), origin, width, height, length);
            if (entity != null) entities.add(entity);
        }
        BlockClipboard clipboard = BlockClipboard
            .imported(new BlockPos(width - 1, height - 1, length - 1), ordered, omitted, entities);
        List<SchematicImport.Missing> missingTypes = new ArrayList<>(missing.size());
        missing.forEach((registry, offsets) -> missingTypes.add(new SchematicImport.Missing(registry, offsets)));
        return new SchematicImport(
            clipboard,
            missingTypes,
            report(missing, saved.tagCount() - entities.size(), named.isEmpty() && !resolved.isEmpty(), savedOmissions),
            machineIds);
    }

    /**
     * Reads a Sponge schematic, versions 1 to 3, by its block palette. Block entity and entity data come from a newer
     * Minecraft whose layout this game cannot read, so they are reported instead of carried.
     */
    SchematicImport decodeSponge(NBTTagCompound root) throws IOException {
        NBTTagCompound schematic = root.hasKey("Schematic", COMPOUND) ? root.getCompoundTag("Schematic") : root;
        int version = schematic.getInteger("Version");
        if (version < 1 || version > 3) throw new IOException("Unsupported Sponge schematic version");
        int width = schematic.getShort("Width") & 0xFFFF;
        int height = schematic.getShort("Height") & 0xFFFF;
        int length = schematic.getShort("Length") & 0xFFFF;
        long volume = (long) width * height * length;
        if (volume == 0 || volume > Integer.MAX_VALUE - 8) throw new IOException("Corrupt schematic");
        checkVolume(volume);
        NBTTagCompound blocks = version == 3 ? schematic.getCompoundTag("Blocks") : schematic;
        NBTTagCompound palette = blocks.getCompoundTag("Palette");
        Map<Integer, String> states = new HashMap<>();
        for (String state : palette.func_150296_c()) states.put(palette.getInteger(state), state);
        int[] indices = varints(blocks.getByteArray(version == 3 ? "Data" : "BlockData"), (int) volume);

        Map<String, BlockVariant> mapped = new HashMap<>();
        Map<String, List<BlockPos>> missing = new TreeMap<>();
        Set<BlockPos> omitted = new HashSet<>();
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        for (int index = 0; index < indices.length; index++) {
            String state = states.get(indices[index]);
            if (state == null) throw new IOException("Corrupt schematic palette");
            if (state.equals("minecraft:air") || state.equals("minecraft:cave_air")
                || state.equals("minecraft:void_air")) continue;
            BlockPos offset = offset(index, width, length);
            BlockVariant block = mapped.computeIfAbsent(state, key -> {
                BlockVariant variant = SpongeBlocks.map(key, name -> ids.applyAsInt(name) > 0);
                return variant != null && ids.applyAsInt(variant.registry()) > 0 ? variant : NO_BLOCK;
            });
            if (block == NO_BLOCK) {
                missing.computeIfAbsent(state, key -> new ArrayList<>())
                    .add(offset);
                omitted.add(offset);
            } else cells.add(new BlockClipboard.Cell(offset, block));
        }
        int blockEntities = (version == 1 && !blocks.hasKey("BlockEntities")
            ? blocks.getTagList("TileEntities", COMPOUND)
            : blocks.getTagList("BlockEntities", COMPOUND)).tagCount();
        BlockClipboard clipboard = BlockClipboard
            .imported(new BlockPos(width - 1, height - 1, length - 1), cells, omitted, List.of());
        List<SchematicImport.Missing> missingTypes = new ArrayList<>(missing.size());
        missing.forEach((state, offsets) -> missingTypes.add(new SchematicImport.Missing(state, offsets)));
        String report = report(
            missing,
            schematic.getTagList("Entities", COMPOUND)
                .tagCount(),
            false,
            0);
        if (blockEntities > 0) {
            report += (report.isEmpty() ? "" : " · ") + blockEntities
                + (blockEntities == 1 ? " block entity" : " block entities")
                + " placed without data";
        }
        return new SchematicImport(clipboard, missingTypes, report);
    }

    private static final BlockVariant NO_BLOCK = new BlockVariant("", 0);

    /** Decodes {@code count} unsigned LEB128 varints, the block indices of a Sponge schematic. */
    static int[] varints(byte[] data, int count) throws IOException {
        int[] values = new int[count];
        int at = 0;
        for (int i = 0; i < count; i++) {
            int value = 0;
            for (int shift = 0;; shift += 7) {
                if (at >= data.length || shift > 28) throw new IOException("Corrupt schematic block data");
                byte next = data[at++];
                value |= (next & 0x7F) << shift;
                if (next >= 0) break;
            }
            values[i] = value;
        }
        return values;
    }

    /**
     * An entity of a schematic, positioned relative to its minimum corner, or null when it has no type or lies
     * outside the schematic.
     */
    private static BlockClipboard.Entity entity(NBTTagCompound saved, int[] origin, int width, int height, int length)
        throws IOException {
        NBTTagList pos = saved.getTagList("Pos", 6);
        if (saved.getString("id")
            .isEmpty() || pos.tagCount() != 3) return null;
        double x = pos.func_150309_d(0) - origin[0];
        double y = pos.func_150309_d(1) - origin[1];
        double z = pos.func_150309_d(2) - origin[2];
        if (!(x >= 0 && y >= 0 && z >= 0 && x <= width && y <= height && z <= length)) return null;
        NBTTagCompound tag = (NBTTagCompound) saved.copy();
        NBTTagList relative = new NBTTagList();
        relative.appendTag(new NBTTagDouble(x));
        relative.appendTag(new NBTTagDouble(y));
        relative.appendTag(new NBTTagDouble(z));
        tag.setTag("Pos", relative);
        if (tag.hasKey("TileX", 99)) {
            tag.setInteger("TileX", tag.getInteger("TileX") - origin[0]);
            tag.setInteger("TileY", tag.getInteger("TileY") - origin[1]);
            tag.setInteger("TileZ", tag.getInteger("TileZ") - origin[2]);
        }
        return new BlockClipboard.Entity(x, y, z, CompressedStreamTools.compress(tag));
    }

    /** Schematica names ids in SchematicaMapping; GTNH WorldEdit in BlockMapping with the opposite nibble order. */
    private static boolean worldEdit(NBTTagCompound root) {
        return !root.hasKey("SchematicaMapping") && root.hasKey("BlockMapping");
    }

    /**
     * The stored id of a block. AddBlocks holds bits 8–11; GTNH WorldEdit adds bits 12–15 in AddBlocks2, with its
     * nibble order, and bits 16–23 in AddBlocks3, a byte per block.
     */
    private static int id(byte[] blocks, byte[][] add, int index, boolean highFirst) {
        return blocks[index] & 0xFF | add(add[0], index, highFirst) << 8
            | add(add[1], index, false) << 12
            | (index < add[2].length ? (add[2][index] & 0xFF) << 16 : 0);
    }

    private static byte[][] add(NBTTagCompound root) {
        return new byte[][] { root.getByteArray("AddBlocks"), root.getByteArray("AddBlocks2"),
            root.getByteArray("AddBlocks3") };
    }

    private static BlockPos offset(int index, int width, int length) {
        return new BlockPos(index % width, index / width / length, index / width % length);
    }

    /** The high id bits of a block; Schematica keeps the even index in the high nibble, WorldEdit in the low one. */
    private static int add(byte[] add, int index, boolean highFirst) {
        if (index >> 1 >= add.length) return 0;
        boolean high = (index & 1) == 0 == highFirst;
        return (high ? add[index >> 1] >> 4 : add[index >> 1]) & 0xF;
    }

    /** The current registry name for a stored id, or empty when this game lacks it. */
    private String resolve(int id, Map<Integer, String> named) {
        String name = named.get(id);
        if (name != null) {
            if (ids.applyAsInt(name) > 0) return name;
        } else {
            name = names.apply(id);
            if (name != null) return name;
        }
        return "";
    }

    private static String report(Map<String, List<BlockPos>> missing, int entities, boolean numeric, int omitted) {
        List<String> parts = new ArrayList<>();
        int types = missing.size();
        if (types > 0) {
            Map<String, Integer> mods = new TreeMap<>();
            for (String registry : missing.keySet()) {
                int colon = registry.indexOf(':');
                String mod = colon > 0 ? registry.substring(0, colon)
                    : registry.startsWith("#") ? "unknown IDs" : "minecraft";
                mods.merge(mod, 1, Integer::sum);
            }
            StringBuilder groups = new StringBuilder();
            mods.forEach(
                (mod, count) -> groups.append(groups.length() == 0 ? "" : ", ")
                    .append(mod)
                    .append(": ")
                    .append(count));
            parts.add(types + (types == 1 ? " block type" : " block types") + " missing (" + groups + ")");
        }
        if (entities > 0) parts.add(entities + (entities == 1 ? " entity" : " entities") + " ignored");
        if (numeric) parts.add("numeric IDs only — may differ between packs");
        if (omitted > 0) parts.add(omitted + (omitted == 1 ? " omitted cell preserved" : " omitted cells preserved"));
        return String.join(" · ", parts);
    }
}
