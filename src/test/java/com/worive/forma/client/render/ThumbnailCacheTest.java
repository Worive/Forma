package com.worive.forma.client.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class ThumbnailCacheTest {

    @Test
    public void evictionReplacementAndCloseReleaseOnlyLiveTexturesOnce() {
        List<String> disposed = new ArrayList<>();
        ThumbnailCache<String> cache = new ThumbnailCache<>(2, disposed::add);
        Path a = Path.of("a"), b = Path.of("b"), c = Path.of("c");
        cache.get(a, 0, () -> "a");
        cache.get(b, 0, () -> "b");
        assertEquals("a", cache.get(a, 0, () -> "unexpected"));
        cache.get(c, 0, () -> null);
        assertEquals(List.of("b"), disposed);
        assertNull(cache.get(c, 0, () -> "unexpected"));
        cache.get(a, 1, () -> "new");
        cache.get(c, 1, () -> "c");
        cache.clear();
        cache.clear();
        assertEquals(List.of("b", "a", "new", "c"), disposed);
    }
}
