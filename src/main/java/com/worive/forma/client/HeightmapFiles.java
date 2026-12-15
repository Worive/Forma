package com.worive.forma.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import com.worive.forma.client.ui.workspace.Workspace;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

/** Local PNG interchange. East is right and south is down. No file names cross the network. */
final class HeightmapFiles {

    interface Surface {

        int top(int x, int z) throws IOException;
    }

    private final Path folder;

    HeightmapFiles(Path folder) {
        this.folder = folder;
    }

    private Path file(String name) throws IOException {
        if (!Workspace.Schematic.validName(name)) throw new IOException("Enter a file name without folders");
        return folder.resolve(name + ".png");
    }

    private static void checkSize(int width, int height, int depth) throws IOException {
        if (height < 1 || height > 256
            || width < 1
            || depth < 1
            || width > 4096
            || depth > 4096
            || (long) width * depth * height > 1_048_576)
            throw new IOException("Limit the heightmap to 4096 pixels per side and 1,048,576 blocks");
    }

    void save(String name, Cuboid box, Surface surface) throws IOException {
        Path path = file(name);
        if (box.min.y < 0 || box.max.y > 255) throw new IOException("Keep the box within world height");
        int width = box.max.x - box.min.x + 1;
        int depth = box.max.z - box.min.z + 1;
        int height = box.max.y - box.min.y + 1;
        checkSize(width, height, depth);
        BufferedImage image = new BufferedImage(width, depth, BufferedImage.TYPE_INT_ARGB);
        boolean found = false;
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            int top = surface.top(box.min.x + x, box.min.z + z);
            if (top < box.min.y || top > box.max.y) continue;
            int value = Math.round(255f * (top - box.min.y) / Math.max(1, height - 1));
            image.setRGB(x, z, 0xFF000000 | value * 0x010101);
            found = true;
        }
        if (!found) throw new IOException("No solid surface in the active box");
        Files.createDirectories(folder);
        try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("PNG writer unavailable");
        } catch (FileAlreadyExistsException occupied) {
            throw new IOException("That PNG already exists. Choose another name.");
        }
    }

    private BufferedImage read(String name, int height) throws IOException {
        Path path = file(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing heightmaps/" + name + ".png");
        if (Files.size(path) > 8 * 1024 * 1024) throw new IOException("Choose a PNG under 8 MiB");
        ImageReader reader = ImageIO.getImageReadersByFormatName("png")
            .next();
        try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS);
            var input = new MemoryCacheImageInputStream(stream)) {
            reader.setInput(input, true, true);
            checkSize(reader.getWidth(0), height, reader.getHeight(0));
            return reader.read(0);
        } catch (RuntimeException invalid) {
            // Some ImageIO providers report malformed chunk data as an unchecked decoder error.
            throw new IOException("Could not decode the heightmap PNG", invalid);
        } finally {
            reader.dispose();
        }
    }

    BlockClipboard load(String name, int height, BlockVariant block) throws IOException {
        BufferedImage image = read(name, height);
        int width = image.getWidth();
        int depth = image.getHeight();
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        Set<BlockPos> omitted = new HashSet<>();
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            int pixel = image.getRGB(x, z);
            if ((pixel >>> 24) == 0) {
                for (int y = 0; y < height; y++) omitted.add(new BlockPos(x, y, z));
                continue;
            }
            int top = (int) Math.round(brightness(image, pixel, x, z) * (height - 1));
            for (int y = 0; y <= top; y++) cells.add(new BlockClipboard.Cell(new BlockPos(x, y, z), block));
        }
        if (cells.isEmpty()) throw new IOException("The heightmap is entirely transparent");
        return BlockClipboard.imported(new BlockPos(width - 1, height - 1, depth - 1), cells, omitted, List.of());
    }

    private static double brightness(BufferedImage image, int pixel, int x, int z) {
        // Keep 8- and 16-bit grayscale samples linear, without getRGB's conversion to sRGB.
        if (image.getColorModel()
            .getNumColorComponents() == 1) {
            int bits = image.getSampleModel()
                .getSampleSize(0);
            return image.getRaster()
                .getSample(x, z, 0) / (double) ((1 << bits) - 1);
        }
        int red = pixel >> 16 & 255, green = pixel >> 8 & 255, blue = pixel & 255;
        return (299 * red + 587 * green + 114 * blue) / 255000.0;
    }
}
