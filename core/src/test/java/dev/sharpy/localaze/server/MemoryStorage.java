package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Bundled catalogs and a cache, in memory, recording every write. */
final class MemoryStorage implements LocalazeStorage {

    final Map<String, String> assets = new ConcurrentHashMap<>();
    final Map<String, String> cache = new ConcurrentHashMap<>();
    final List<String> writes = new CopyOnWriteArrayList<>();
    volatile boolean unwritable;

    /** The fixture catalogs as bundled assets, as the build plugins would ship them. */
    static MemoryStorage bundled() {
        MemoryStorage storage = new MemoryStorage();
        storage.assets.put("az", Fixtures.read("catalogs/az.json"));
        storage.assets.put("ru", Fixtures.read("catalogs/ru.json"));
        return storage;
    }

    @Override
    public String readAsset(String language) {
        return assets.get(language);
    }

    @Override
    public String readCache(String key) {
        return cache.get(key);
    }

    @Override
    public boolean writeCache(String key, String body) {
        writes.add(key);
        if (unwritable) return false;
        cache.put(key, body);
        return true;
    }
}
