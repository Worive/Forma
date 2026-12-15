package com.worive.forma.client.render;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Render-thread cache. Failed loads occupy a slot until modified or evicted. */
final class ThumbnailCache<T> {

    private record Entry<T> (long modified, T texture) {}

    private final LinkedHashMap<Path, Entry<T>> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final int limit;
    private final Consumer<T> dispose;

    ThumbnailCache(int limit, Consumer<T> dispose) {
        this.limit = limit;
        this.dispose = dispose;
    }

    T get(Path file, long modified, Supplier<T> load) {
        Entry<T> cached = entries.get(file);
        if (cached != null && cached.modified == modified) return cached.texture;
        if (cached != null) release(entries.remove(file));
        else if (entries.size() >= limit) release(
            entries.remove(
                entries.keySet()
                    .iterator()
                    .next()));
        T texture = load.get();
        entries.put(file, new Entry<>(modified, texture));
        return texture;
    }

    void clear() {
        entries.values()
            .forEach(this::release);
        entries.clear();
    }

    private void release(Entry<T> entry) {
        if (entry.texture != null) dispose.accept(entry.texture);
    }
}
