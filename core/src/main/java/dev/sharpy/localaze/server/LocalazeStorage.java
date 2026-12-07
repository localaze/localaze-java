package dev.sharpy.localaze.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Where bundled catalogs are read from, and where fetched ones are cached.
 *
 * <p>Two concerns behind one interface: the catalogs that shipped with the
 * service, and a cache that survives a restart. They fail differently, so they
 * are separate methods. Implementations must not throw: anything unreadable is
 * null.
 */
public interface LocalazeStorage {

    /**
     * The catalog that shipped with the service for {@code language}, or null.
     * A missing asset is not an error: the compiled-in copy is behind it.
     *
     * @param language a language the release carries
     * @return the catalog's JSON, or null
     */
    String readAsset(String language);

    /**
     * A catalog cached by an earlier run under {@code key}, or null. The key is
     * the language behind a hash of the base URL and the integration key, so a
     * staging configuration never reads production's cache.
     *
     * @param key an opaque name: lowercase hex, a hyphen and a language
     * @return the catalog's JSON, or null
     */
    String readCache(String key);

    /**
     * Caches {@code body} under {@code key}. False when it could not be written,
     * which is not worth stopping for: the update still applies until restart.
     *
     * @param key as {@link #readCache(String)} reads it
     * @param body the catalog's JSON
     * @return whether it was written
     */
    boolean writeCache(String key, String body);

    /** @return storage that has nothing and keeps nothing */
    static LocalazeStorage none() {
        return Storages.NONE;
    }

    /**
     * Bundled catalogs from the classpath, at {@code <folder>/<language>.json},
     * where the build plugins put them; nothing cached. The server default.
     *
     * @param folder the classpath folder, {@code localaze} by default
     * @param loader the class loader to read through
     * @return the storage
     */
    static LocalazeStorage classpath(String folder, ClassLoader loader) {
        return new Storages.Classpath(folder, loader);
    }

    /**
     * {@code assets}' bundled catalogs, and a cache in {@code directory}. For a
     * server whose disk outlives a restart; most containers' does not.
     *
     * @param assets where bundled catalogs come from
     * @param directory where fetched catalogs are cached
     * @return the storage
     */
    static LocalazeStorage cachingIn(LocalazeStorage assets, Path directory) {
        return new Storages.Directory(assets, directory);
    }
}

final class Storages {

    private Storages() {}

    /** Languages and cache keys are letters, digits and hyphens; anything else is never a file name. */
    static boolean safeName(String name) {
        return name != null && !name.isEmpty() && name.chars().allMatch(c ->
                (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-');
    }

    static final LocalazeStorage NONE = new LocalazeStorage() {
        @Override
        public String readAsset(String language) {
            return null;
        }

        @Override
        public String readCache(String key) {
            return null;
        }

        @Override
        public boolean writeCache(String key, String body) {
            return false;
        }

        @Override
        public String toString() {
            return "LocalazeStorage.none()";
        }
    };

    record Classpath(String folder, ClassLoader loader) implements LocalazeStorage {
        @Override
        public String readAsset(String language) {
            if (!safeName(language)) return null;
            String path = (folder.isEmpty() ? "" : folder.replaceAll("/+$", "") + "/") + language + ".json";
            ClassLoader from = loader != null ? loader : Storages.class.getClassLoader();
            try (InputStream in = from.getResourceAsStream(path)) {
                return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException unreadable) {
                return null;
            }
        }

        @Override
        public String readCache(String key) {
            return null;
        }

        @Override
        public boolean writeCache(String key, String body) {
            return false;
        }
    }

    record Directory(LocalazeStorage assets, Path directory) implements LocalazeStorage {
        @Override
        public String readAsset(String language) {
            return assets.readAsset(language);
        }

        @Override
        public String readCache(String key) {
            if (!safeName(key)) return null;
            try {
                Path file = directory.resolve(key + ".json");
                return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
            } catch (IOException | RuntimeException unreadable) {
                return null;
            }
        }

        /** Written to a temporary file and moved, so a crash mid-write never leaves half a catalog. */
        @Override
        public boolean writeCache(String key, String body) {
            if (!safeName(key)) return false;
            Path temporary = null;
            try {
                Files.createDirectories(directory);
                temporary = Files.createTempFile(directory, key, ".tmp");
                Files.writeString(temporary, body, StandardCharsets.UTF_8);
                Path target = directory.resolve(key + ".json");
                try {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException notAtomic) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } catch (IOException | RuntimeException unwritable) {
                if (temporary != null) {
                    try {
                        Files.deleteIfExists(temporary);
                    } catch (IOException ignored) {
                        // Nothing more to do; the write is already reported as failed.
                    }
                }
                return false;
            }
        }
    }
}
