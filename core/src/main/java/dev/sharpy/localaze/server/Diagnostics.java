package dev.sharpy.localaze.server;

/** Wraps the service's callback, so a broken one cannot take the service with it. */
final class Diagnostics {

    private final LocalazeDiagnostic sink;
    private volatile boolean silent;

    Diagnostics(LocalazeDiagnostic sink) {
        this.sink = sink;
    }

    /** After close: a check interrupted by closing is not a failure worth reporting. */
    void silence() {
        silent = true;
    }

    void report(String message) {
        report(message, null);
    }

    void report(String message, String error) {
        if (sink == null || silent) return;
        try {
            sink.report(message, error);
        } catch (RuntimeException | LinkageError | AssertionError broken) {
            // Reporting this would mean calling the thing that just failed.
        }
    }
}
