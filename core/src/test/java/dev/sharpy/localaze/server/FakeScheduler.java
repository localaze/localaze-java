package dev.sharpy.localaze.server;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A clock that only moves when a test says so. */
final class FakeScheduler implements Scheduler {

    final List<Long> delays = new ArrayList<>();
    private final Deque<Runnable> due = new ArrayDeque<>();
    boolean shutDown;

    @Override
    public synchronized void schedule(Runnable task, long delayMillis) {
        if (shutDown) return;
        delays.add(delayMillis);
        due.add(task);
    }

    @Override
    public synchronized void shutdown(Duration grace) {
        shutDown = true;
        due.clear();
    }

    /** Lets the next wait elapse, and runs what was waiting. */
    void elapse() {
        Runnable task;
        synchronized (this) {
            task = due.poll();
        }
        if (task == null) throw new AssertionError("nothing is scheduled");
        task.run();
    }

    synchronized int pending() {
        return due.size();
    }
}
