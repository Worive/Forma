package com.worive.forma.client.editor;

import java.util.Locale;

import com.worive.forma.common.core.BlockVariant;

public final class Material {

    public final String name;
    public final String registry;
    public final int metadata;
    public final Object icon;
    /** Published on the client tick once the resource pack's textures have decoded. */
    public MaterialColors.Sample sample;
    public boolean blockEntity;
    public boolean hasRecipe;
    private final String search;
    private final String variant;

    public Material(String name, String registry, int metadata, Object icon) {
        this.name = name;
        this.registry = registry;
        this.metadata = metadata;
        this.icon = icon;
        variant = registry.toLowerCase(Locale.ROOT) + ":" + metadata;
        search = (name + " " + registry + " " + metadata).toLowerCase(Locale.ROOT);
    }

    public boolean matches(String[] words) {
        for (String word : words) {
            int colon = word.indexOf(':');
            boolean exactVariant = colon >= 0 && colon < word.lastIndexOf(':');
            if (exactVariant ? !variant.equals(word) : !search.contains(word)) return false;
        }
        return true;
    }

    public BlockVariant block() {
        return new BlockVariant(registry, metadata);
    }

    public String identity() {
        return registry + " · " + metadata;
    }
}
