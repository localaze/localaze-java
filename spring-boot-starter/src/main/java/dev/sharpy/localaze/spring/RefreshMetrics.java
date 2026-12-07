package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeFetchOutcome;
import dev.sharpy.localaze.server.LocalazeFetchStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * {@code localaze.refresh}, a counter of checks for updates tagged by
 * {@code outcome}: applied, up_to_date, refused_by_policy, refused_by_signature
 * or failed. Every outcome is registered at zero, so a dashboard shows a
 * failure rate from the first check.
 */
final class RefreshMetrics implements MeterBinder, RefreshListener {

    static final String NAME = "localaze.refresh";

    private final Map<LocalazeFetchOutcome, List<Counter>> counters = new EnumMap<>(LocalazeFetchOutcome.class);

    RefreshMetrics() {
        for (LocalazeFetchOutcome outcome : LocalazeFetchOutcome.values()) {
            if (outcome != LocalazeFetchOutcome.NONE) counters.put(outcome, new CopyOnWriteArrayList<>());
        }
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        counters.forEach((outcome, bound) -> bound.add(Counter.builder(NAME)
                .description("Checks for translation updates, by outcome")
                .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
                .register(registry)));
    }

    @Override
    public void accept(LocalazeFetchStatus status) {
        List<Counter> bound = status == null ? null : counters.get(status.outcome());
        if (bound != null) bound.forEach(Counter::increment);
    }
}
