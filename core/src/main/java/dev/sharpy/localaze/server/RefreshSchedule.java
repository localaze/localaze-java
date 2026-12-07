package dev.sharpy.localaze.server;

import java.time.Duration;

/**
 * How long to wait before the next check for updates.
 *
 * <p>Each wait is varied at random by up to a tenth, so a fleet started
 * together does not poll in step. After a failed check the wait doubles each
 * time, to at most 15 minutes, and a success returns it to the interval. See
 * {@code contract/runtime-contract.md} section 14.3.
 */
final class RefreshSchedule {

    static final Duration MAX_BACKOFF = Duration.ofMinutes(15);

    private RefreshSchedule() {}

    /**
     * @param interval the configured refresh interval
     * @param failures consecutive failed checks, 0 after a success
     * @param random a value in [0, 1); 0.5 means no variation
     */
    static long delayMillis(Duration interval, int failures, double random) {
        long base = interval.toMillis();
        long cap = Math.max(MAX_BACKOFF.toMillis(), base);
        for (int i = 0; i < failures && base < cap; i++) base = Math.min(cap, base * 2);
        long varied = base + Math.round((random * 2 - 1) * base / 10.0);
        return Math.max(1, Math.min(cap, varied));
    }
}
