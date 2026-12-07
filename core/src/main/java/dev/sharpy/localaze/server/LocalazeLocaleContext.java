package dev.sharpy.localaze.server;

/**
 * How the runtime finds the request it is rendering for. A framework binding
 * supplies one; the Spring Boot starter does. Outside a framework there is
 * none, and text renders in the default language unless a call names one.
 */
@FunctionalInterface
public interface LocalazeLocaleContext {

    /**
     * Called on every render, so it must be cheap and must not throw.
     *
     * @return the current request's scope, or null when there is no request
     */
    LocalazeScope current();
}
