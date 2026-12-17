package com.worive.forma.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.MaterialSets.Entry;
import com.worive.forma.client.editor.MaterialSets.Pattern;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.editor.ToolPreferences.ViewportPart;
import com.worive.forma.common.core.BlockVariant;

import cpw.mods.fml.relauncher.FMLInjectionData;

public class MaterialSetsFileTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void configHome() throws Exception {
        // Forge's Configuration reads the game folder that FML records at launch.
        Field home = FMLInjectionData.class.getDeclaredField("minecraftHome");
        home.setAccessible(true);
        home.set(null, folder.getRoot());
    }

    private static final BlockVariant HULL = new BlockVariant("gregtech:gt.blockmachines", 11);
    private static final BlockVariant ANDESITE = new BlockVariant("chisel:andesite", 3);
    private static final BlockVariant COBBLE = new BlockVariant("minecraft:cobblestone", 0);

    @Test
    public void favoriteToolsKeepTheirOrderAndCanBeClearedAcrossReloads() throws Exception {
        File file = folder.newFile("forma.cfg");
        ToolPreferences preferences = EditorPreferences.load(file);
        assertTrue(
            preferences.favorites()
                .isEmpty());
        preferences.toggleFavorite(Tool.INSPECT);
        preferences.toggleFavorite(Tool.FILL);
        preferences.hints.dismiss(Tool.PAINT);
        ToolPreferences restored = EditorPreferences.load(file);
        assertEquals(List.of(Tool.INSPECT, Tool.FILL), restored.favorites());
        assertFalse(restored.hints.pending(Tool.PAINT));
        restored.toggleFavorite(Tool.FILL);
        restored.toggleFavorite(Tool.INSPECT);
        assertTrue(
            EditorPreferences.load(file)
                .favorites()
                .isEmpty());
    }

    @Test
    public void interfaceSettingsSurviveConfigReload() throws Exception {
        File file = folder.newFile("forma.cfg");
        ToolPreferences preferences = EditorPreferences.load(file);
        assertEquals(ToolPreferences.Interface.DEFAULT, preferences.appearance);
        ToolPreferences.Interface changed = new ToolPreferences.Interface(
            2,
            410,
            5,
            true,
            true,
            55,
            23,
            false,
            Set.of(ViewportPart.TABS, ViewportPart.CAMERA_VIEWS));
        preferences.saveInterface.accept(changed);
        assertEquals(changed, EditorPreferences.load(file).appearance);
    }

    @Test
    public void setsAndRecentBlocksSurviveTheConfigFile() throws Exception {
        File file = folder.newFile("forma-materials.cfg");
        MaterialSets sets = EditorPreferences.materialSets(file);
        sets.save("LV machine hull", List.of(new Entry(HULL, 1)));
        sets.save("Andesite rubble 3:1 # {x} \"q\" é", List.of(new Entry(ANDESITE, 3), new Entry(COBBLE, 1)));
        sets.used(COBBLE);
        sets.used(HULL);

        MaterialSets read = EditorPreferences.materialSets(file);

        assertEquals(sets.sets(), read.sets());
        assertEquals(List.of(HULL, COBBLE), read.recent());
        assertEquals(
            "3:1",
            read.find("andesite rubble 3:1 # {x} \"q\" é")
                .ratio());
    }

    @Test
    public void patternsSurviveRenameReloadAndPlainOverwriteAlongsideOldSets() throws Exception {
        File file = folder.newFile("forma-materials.cfg");
        MaterialSets sets = EditorPreferences.materialSets(file);
        List<Entry> mix = List.of(new Entry(ANDESITE, 3), new Entry(COBBLE, 1));
        sets.save("Old", mix);
        Pattern gradient = new Pattern(PatternMode.GRADIENT, Long.MIN_VALUE, 64, true, 32);
        Pattern damp = new Pattern(PatternMode.DAMP, -7, 5, false, 0, 49);
        sets.save("Footing", mix, damp);
        for (PatternMode mode : List.of(PatternMode.SHADE, PatternMode.OCCLUSION)) {
            Pattern pattern = new Pattern(mode, -8, 6, false, 0, 37);
            sets.save(mode.name(), mix, pattern);
            assertEquals(
                pattern,
                EditorPreferences.materialSets(file)
                    .find(mode.name())
                    .pattern());
        }
        var saved = sets.save("Shading", mix, gradient);
        sets.rename(saved, "Wall:fade");
        MaterialSets read = EditorPreferences.materialSets(file);
        assertEquals(
            damp,
            read.find("Footing")
                .pattern());
        assertEquals(
            gradient,
            read.find("Wall:fade")
                .pattern());
        assertEquals(
            mix,
            read.find("Wall:fade")
                .entries());
        assertNull(
            read.find("Old")
                .pattern());
        read.save("Wall:fade", mix);
        assertNull(
            EditorPreferences.materialSets(file)
                .find("Wall:fade")
                .pattern());
    }

    @Test
    public void unknownOrInvalidPatternFieldsSurviveUpdatesWithoutLoading() {
        String[] unknown = { "1\tminecraft:stone\t0\tp2:RANDOM:7:2:0:2\tFuture",
            "1\tminecraft:stone\t0\tp1:GRADIENT:7:2:0:33\tDither", "1\tminecraft:stone\t0\tp1:CLUSTERED:7:0:0:0\tScale",
            "1\tminecraft:stone\t0\tp1:GRADIENT:7:2:2:0\tInvalid shape" };
        var persisted = new java.util.ArrayList<String>();
        MaterialSets sets = new MaterialSets(
            new String[0],
            unknown,
            (recent, lines) -> persisted.addAll(List.of(lines)));
        assertTrue(
            sets.sets()
                .isEmpty());
        sets.used(COBBLE);
        assertEquals(List.of(unknown), persisted);
    }

    @Test
    public void renameAndDeletePersistAndUnreadableLinesStay() throws Exception {
        File file = folder.newFile("forma-materials.cfg");
        Files.write(
            file.toPath(),
            ("materials {\n    S:sets <\n        not a set\n        1\tminecraft:stone\t0\tStone\n     >\n}\n")
                .getBytes(StandardCharsets.UTF_8));
        MaterialSets sets = EditorPreferences.materialSets(file);
        assertEquals(
            1,
            sets.sets()
                .size());

        MaterialSets.Set renamed = sets.rename(sets.find("Stone"), "Smooth stone");
        sets.save("Hull", List.of(new Entry(HULL, 2)));
        sets.delete(sets.find("Hull"));

        MaterialSets read = EditorPreferences.materialSets(file);
        assertEquals(List.of(renamed), read.sets());
        assertNull(read.find("Stone"));
        assertTrue(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("not a set"));
    }

    @Test
    public void namesThatBreakForgeListsAreRefused() {
        assertFalse(MaterialSets.validName("ends <"));
        assertFalse(MaterialSets.validName("> starts"));
        assertFalse(MaterialSets.validName(" padded"));
        assertFalse(MaterialSets.validName("tab\there"));
        assertTrue(MaterialSets.validName("LV machine hull"));
    }

    @Test
    public void recentKeepsTheNewestTwelveWithoutDuplicates() {
        MaterialSets sets = MaterialSets.inMemory();
        for (int i = 0; i < 20; i++) sets.used(new BlockVariant("minecraft:wool", i % 15));
        sets.used(new BlockVariant("minecraft:wool", 10));

        assertEquals(
            MaterialSets.RECENT,
            sets.recent()
                .size());
        assertEquals(
            new BlockVariant("minecraft:wool", 10),
            sets.recent()
                .get(0));
        assertEquals(
            sets.recent()
                .size(),
            sets.recent()
                .stream()
                .distinct()
                .count());
    }
}
