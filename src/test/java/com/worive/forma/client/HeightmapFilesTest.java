package com.worive.forma.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class HeightmapFilesTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final BlockVariant STONE = new BlockVariant("minecraft:stone", 0);

    private Path root() {
        return folder.getRoot()
            .toPath();
    }

    @Test
    public void boxToPngAndBackPreservesOrientationAndSkipsTransparentColumnsEvenWithPasteAir() throws IOException {
        HeightmapFiles files = new HeightmapFiles(root());
        Cuboid box = new Cuboid(new BlockPos(-1, 50, 17), new BlockPos(0, 52, 18));
        files.save("hill", box, (x, z) -> x < 0 ? z == 17 ? 50 : -1 : z == 17 ? 51 : 52);
        BlockClipboard result = files.load("hill", 3, STONE);
        assertEquals(new BlockPos(1, 2, 1), result.extent);
        assertEquals(6, result.cells.size());
        assertEquals(new BlockPos(1, 1, 0), result.cells.get(2).offset);
        assertEquals(new BlockPos(1, 2, 1), result.cells.get(5).offset);
        assertEquals(Set.of(new BlockPos(0, 0, 1), new BlockPos(0, 1, 1), new BlockPos(0, 2, 1)), result.omitted);
        assertTrue(
            result.cells.stream()
                .allMatch(cell -> cell.block.equals(STONE)));
    }

    @Test
    public void usesRawGrayscaleInsteadOfGammaCorrectingElevations() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_USHORT_GRAY);
        image.getRaster()
            .setSample(0, 0, 0, 32768);
        ImageIO.write(
            image,
            "png",
            root().resolve("middle.png")
                .toFile());
        assertEquals(51, new HeightmapFiles(root()).load("middle", 101, STONE).cells.size());
    }

    @Test
    public void fullBuildHeightRoundTripsWithoutRoundingOrOverflow() throws IOException {
        HeightmapFiles files = new HeightmapFiles(root());
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(255, 255, 0));
        files.save("ramp", box, (x, z) -> x);
        int[] heights = new int[256];
        for (BlockClipboard.Cell cell : files.load("ramp", 256, STONE).cells) heights[cell.offset.x]++;
        for (int x = 0; x < heights.length; x++) assertEquals(x + 1, heights[x]);
        assertEquals(256, files.load("ramp", 1, STONE).cells.size());
        assertThrows(IOException.class, () -> files.load("ramp", 0, STONE));
    }

    @Test
    public void refusesFullyTransparentImagesAndOverlongSides() throws IOException {
        HeightmapFiles files = new HeightmapFiles(root());
        BufferedImage empty = new BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB);
        ImageIO.write(
            empty,
            "png",
            root().resolve("empty.png")
                .toFile());
        assertThrows(IOException.class, () -> files.load("empty", 1, STONE));
        BufferedImage wide = new BufferedImage(4097, 1, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(
            wide,
            "png",
            root().resolve("wide.png")
                .toFile());
        assertThrows(IOException.class, () -> files.load("wide", 1, STONE));
    }

    @Test
    public void refusesInvalidFilesEmptyBoxesAndOverwrites() throws IOException {
        HeightmapFiles files = new HeightmapFiles(root());
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(0, 1, 0));
        assertThrows(IOException.class, () -> files.save("../hill", box, (x, z) -> 0));
        assertThrows(IOException.class, () -> files.save("empty", box, (x, z) -> -1));
        files.save("hill", box, (x, z) -> 1);
        assertThrows(IOException.class, () -> files.save("hill", box, (x, z) -> 0));
        assertEquals(2, files.load("hill", 2, STONE).cells.size());
        Files.writeString(root().resolve("bad.png"), "invalid");
        assertThrows(IOException.class, () -> files.load("bad", 10, STONE));
        assertThrows(IOException.class, () -> files.load("hill", 257, STONE));
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(
            image,
            "png",
            root().resolve("large.png")
                .toFile());
        assertThrows(IOException.class, () -> files.load("large", 65, STONE));
    }
}
