package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeConfig;

/**
 * Changes the runtime's configuration after the properties are applied, for
 * what properties cannot say: a transport, a storage or a date format.
 * Declare it as a bean.
 */
@FunctionalInterface
public interface LocalazeConfigCustomizer {

    /** @param builder the configuration, with every {@code localaze.*} property applied */
    void customize(LocalazeConfig.Builder builder);
}
