package com.worive.forma.client;

import java.io.File;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import com.worive.forma.client.editor.CameraViews;

/** Per-world camera views in config/forma-views.cfg, keyed by the save folder name. */
final class EditorViews {

    static void bind(File file, String world, CameraViews views) {
        Configuration config = new Configuration(file);
        config.load();
        Property property = config
            .get("views", world, new String[0], "Camera views: dimension|x|y|z|yaw|pitch|centered|name.");
        views.bind(property.getStringList(), lines -> {
            property.set(lines);
            config.save();
        });
    }

    private EditorViews() {}
}
