package dev.sharpy.localaze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * How generated code makes itself known. The generated {@code Localaze} class
 * has a nested {@code Registration} implementing this, and the build plugins
 * register it under {@code META-INF/services}, so the Spring Boot starter, or
 * any service, finds it without being told a class name.
 *
 * @param <T> the generated type
 */
public interface LocalazeGenerated<T> {

    /** @return what the code was generated from */
    LocalazeRelease release();

    /** @return the generated type */
    Class<T> type();

    /**
     * @param runtime a runtime built from {@link #release()}
     * @return the generated type, rendering through {@code runtime}
     */
    T wrap(LocalazeRuntime runtime);

    /**
     * Every registration visible to {@code loader}. Never throws: a registration
     * that cannot be loaded is skipped.
     *
     * @param loader the class loader to search; null for the thread's
     * @return the registrations, possibly empty
     */
    @SuppressWarnings("rawtypes")
    static List<LocalazeGenerated<?>> find(ClassLoader loader) {
        ClassLoader from = loader != null ? loader : Thread.currentThread().getContextClassLoader();
        List<LocalazeGenerated<?>> found = new ArrayList<>();
        try {
            var iterator = ServiceLoader.load(LocalazeGenerated.class, from).iterator();
            while (true) {
                try {
                    if (!iterator.hasNext()) break;
                    LocalazeGenerated generated = iterator.next();
                    found.add(generated);
                } catch (ServiceConfigurationError broken) {
                    // A stale entry naming a class that no longer exists: skip it.
                }
            }
        } catch (RuntimeException | ServiceConfigurationError unreadable) {
            // Nothing more can be found.
        }
        return Collections.unmodifiableList(found);
    }
}
