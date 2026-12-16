package com.worive.forma.client;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;

import cpw.mods.fml.relauncher.FMLInjectionData;

public class ToolFavoriteFileTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void actionIdsShareTheLegacyFavoriteListAndSurviveIndependentRemoval() throws Exception {
        Field home = FMLInjectionData.class.getDeclaredField("minecraftHome");
        home.setAccessible(true);
        Object previous = home.get(null);
        try {
            home.set(null, folder.getRoot());
            File file = folder.newFile("forma.cfg");
            ToolPreferences preferences = EditorPreferences.load(file);
            preferences.toggleFavorite(Tool.SHAPE);
            preferences.toggleFavorite("SHAPE.ROAD");
            preferences.toggleFavorite("SHAPE.STAIRS");
            preferences.toggleFavorite(Tool.FILL);
            ToolPreferences restored = EditorPreferences.load(file);
            assertEquals(List.of("SHAPE", "SHAPE.ROAD", "SHAPE.STAIRS", "FILL"), restored.favoriteIds());
            restored.toggleFavorite("SHAPE.ROAD");
            assertEquals(
                List.of("SHAPE", "SHAPE.STAIRS", "FILL"),
                EditorPreferences.load(file)
                    .favoriteIds());
        } finally {
            home.set(null, previous);
        }
    }
}
