package com.worive.forma.client;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolHints;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.editor.ToolPreferences.ViewportPart;

final class EditorPreferences {

    static ToolPreferences load(File file) {
        Configuration config = new Configuration(file);
        config.load();
        Property presets = config.get("tools", "presets", new String[0], "Saved Shape and brush settings.");
        Property hinted = config
            .get("tools", "hintsSeen", new String[0], "Tools whose first-use hint was dismissed or used.");
        Property favorites = config
            .get("tools", "favorites", new String[0], "Favorite tools and actions in pin order.");
        ToolPreferences preferences = new ToolPreferences(presets.getStringList(), slots -> {
            presets.set(slots);
            config.save();
        }, new ToolHints(tools(hinted), dismissed -> {
            hinted.set(names(dismissed));
            config.save();
        }), favorites.getStringList(), pinned -> {
            favorites.set(pinned);
            config.save();
        });
        Property layouts = config.get(
            "interface",
            "workspaceLayouts",
            new String[0],
            "Current workspace followed by three saved arrangements.");
        preferences.layouts(layouts.getStringList(), values -> {
            layouts.set(values);
            config.save();
        });
        Property scale = config.get("interface", "scaleIndex", 1);
        Property width = config.get("interface", "inspectorWidth", 356);
        Property panels = config.get("interface", "expandedPanels", 7);
        Property contrast = config.get("interface", "highContrast", false);
        Property motion = config.get("interface", "reducedMotion", false);
        Property opacity = config.get("interface", "previewOpacity", 75);
        Property speed = config
            .get("viewport", "flightSpeedSteps", ToolPreferences.Interface.DEFAULT.cameraSpeedSteps());
        Property shortcuts = config.get("interface", "showShortcuts", true);
        Map<ViewportPart, Property> visibility = new EnumMap<>(ViewportPart.class);
        EnumSet<ViewportPart> viewport = EnumSet.noneOf(ViewportPart.class);
        for (ViewportPart part : ViewportPart.values()) {
            Property option = config.get(
                "viewport",
                part.name()
                    .toLowerCase(Locale.ROOT),
                ToolPreferences.Interface.DEFAULT.viewport()
                    .contains(part));
            visibility.put(part, option);
            if (option.getBoolean()) viewport.add(part);
        }
        preferences.appearance = new ToolPreferences.Interface(
            scale.getInt(),
            width.getInt(),
            panels.getInt(),
            contrast.getBoolean(),
            motion.getBoolean(),
            opacity.getInt(),
            speed.getInt(),
            shortcuts.getBoolean(),
            viewport);
        preferences.saveInterface = value -> {
            scale.set(value.scale());
            width.set(value.width());
            panels.set(value.sections());
            contrast.set(value.highContrast());
            motion.set(value.reducedMotion());
            opacity.set(value.opacity());
            speed.set(value.cameraSpeedSteps());
            shortcuts.set(value.shortcuts());
            visibility.forEach(
                (part, option) -> option.set(
                    value.viewport()
                        .contains(part)));
            config.save();
        };
        if (config.hasChanged()) config.save();
        Configuration palettes = new Configuration(new File(file.getParentFile(), "forma-palettes.cfg"));
        palettes.load();
        Property entries = palettes.get("recolor", "palettes", new String[0]);
        preferences.palettes = new com.worive.forma.client.editor.RecolorLibrary(entries.getStringList(), lines -> {
            entries.set(lines);
            palettes.save();
        });
        preferences.materialSets = materialSets(new File(file.getParentFile(), "forma-materials.cfg"));
        return preferences;
    }

    static MaterialSets materialSets(File file) {
        Configuration config = new Configuration(file);
        config.load();
        Property recent = config.get("materials", "recent", new String[0], "Recently chosen blocks, newest first.");
        Property sets = config.get(
            "materials",
            "sets",
            new String[0],
            "Saved materials and mixes: weight, registry name, and metadata per block, then the name, separated by tabs.");
        if (config.hasChanged()) config.save();
        return new MaterialSets(recent.getStringList(), sets.getStringList(), (recentLines, setLines) -> {
            recent.set(recentLines);
            sets.set(setLines);
            config.save();
        });
    }

    private static List<Tool> tools(Property property) {
        List<Tool> tools = new ArrayList<>();
        for (String id : property.getStringList()) {
            for (Tool tool : ToolPreferences.CATALOG) {
                if (tool.name()
                    .equals(id)) tools.add(tool);
            }
        }
        return tools;
    }

    private static String[] names(Collection<Tool> tools) {
        return tools.stream()
            .map(Tool::name)
            .toArray(String[]::new);
    }

    private EditorPreferences() {}
}
