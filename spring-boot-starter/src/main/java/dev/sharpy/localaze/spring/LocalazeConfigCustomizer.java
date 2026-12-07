package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeConfig;

/**
 * Changes the runtime's configuration after the properties are applied, for
 * what properties cannot say: a transport, a storage, a date format, or a
 * listener of the service's own. Declare it as a bean.
 *
 * <p>An {@code onDiagnostic} or {@code onRefresh} set here is called besides
 * the starter's own, which keep logging to {@code localaze} and counting
 * {@code localaze.refresh}; it never replaces them.
 */
@FunctionalInterface
public interface LocalazeConfigCustomizer {

    /** @param builder the configuration, with every {@code localaze.*} property applied */
    void customize(LocalazeConfig.Builder builder);
}
