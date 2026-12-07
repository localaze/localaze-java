package dev.sharpy.localaze.server;

import java.time.Duration;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Where the background refresh waits and runs. A seam so a test can drive it
 * on a fake clock instead of sleeping.
 */
interface Scheduler {

    void schedule(Runnable task, long delayMillis);

    /** Stops scheduling, interrupts a task in flight, and waits at most {@code grace} for it. */
    void shutdown(Duration grace);

    /**
     * One daemon thread, created on first use. Daemon, so a service that forgets
     * to close the runtime still exits.
     */
    static Scheduler daemon() {
        return new Scheduler() {
            private final ScheduledThreadPoolExecutor executor = executor();

            private ScheduledThreadPoolExecutor executor() {
                ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(1, task -> {
                    Thread thread = new Thread(task, "localaze-refresh");
                    thread.setDaemon(true);
                    return thread;
                });
                pool.setRemoveOnCancelPolicy(true);
                return pool;
            }

            @Override
            public void schedule(Runnable task, long delayMillis) {
                try {
                    executor.schedule(task, delayMillis, TimeUnit.MILLISECONDS);
                } catch (RejectedExecutionException closed) {
                    // Shut down: nothing more is scheduled, which is the point.
                }
            }

            @Override
            public void shutdown(Duration grace) {
                executor.shutdownNow();
                try {
                    executor.awaitTermination(grace.toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        };
    }
}
