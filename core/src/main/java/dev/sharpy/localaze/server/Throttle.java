package dev.sharpy.localaze.server;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** {@link LocalazeDiagnostic#throttled}, with a clock a test can move. */
final class Throttle {

    /** Bounded: a message that embeds a changing value cannot grow the memory without limit. */
    static final int MAX_REMEMBERED = 1_000;

    private Throttle() {}

    static LocalazeDiagnostic of(LocalazeDiagnostic sink, Duration window, LongSupplier nanos) {
        long quiet = window.toNanos();
        ConcurrentHashMap<String, Long> last = new ConcurrentHashMap<>();
        return (message, error) -> {
            long now = nanos.getAsLong();
            boolean[] report = {false};
            last.compute(message + "\n" + error, (key, previous) -> {
                if (previous != null && now - previous < quiet) return previous;
                report[0] = true;
                return now;
            });
            if (last.size() > MAX_REMEMBERED) last.clear();
            if (report[0] && sink != null) sink.report(message, error);
        };
    }
}
