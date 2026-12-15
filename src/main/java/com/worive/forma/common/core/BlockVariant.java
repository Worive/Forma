package com.worive.forma.common.core;

import java.util.Objects;

/** Identifies a block variant by registry name and Minecraft 1.7.10 metadata. */
public record BlockVariant(String registry, int metadata) {

    public BlockVariant {
        Objects.requireNonNull(registry, "registry");
    }
}
