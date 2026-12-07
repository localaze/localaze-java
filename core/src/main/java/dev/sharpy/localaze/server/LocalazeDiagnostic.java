package dev.sharpy.localaze.server;

import java.time.Duration;

/**
 * Called for every failure the runtime declines to throw.
 *
 * <p>Nothing in this package throws, and that is a dangerous choice: a wrong
 * key and a quiet network look the same from outside. This callback is how
 * anyone finds out an integration never worked.
 */
@FunctionalInterface
public interface LocalazeDiagnostic {

    /**
     * @param message what failed and why
     * @param error the underlying error's text, or null
     */
    void report(String message, String error);

    /**
     * {@code sink}, told each distinct message at most once per {@code window}.
     *
     * <p>The runtime reports every failure, as the contract requires, and a
     * server repeats them: the same refused major on every poll, the same
     * missing key on every render. Wrapping a log sink in this keeps a hot path
     * from flooding the log, while a failure that persists past the window is
     * reported again, so a log still shows that it is ongoing. The Spring Boot
     * starter wraps its logger in this with a window of one hour.
     *
     * @param sink where the reports go
     * @param window how long a message stays quiet after it is reported
     * @return the throttled callback
     */
    static LocalazeDiagnostic throttled(LocalazeDiagnostic sink, Duration window) {
        return Throttle.of(sink, window, System::nanoTime);
    }
}
