package com.example.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sharpy.localaze.server.LocalazeFetchOutcome;
import dev.sharpy.localaze.server.LocalazeFetchStatus;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationListener;

/**
 * LZ-116: a real application against a server that fails in every way it can.
 * Whatever the server does, the service starts, serves the text it was built
 * with, stays healthy, and never shows its key.
 */
@ExtendWith(OutputCaptureExtension.class)
class NeverBreaksTest {

    static final String KEY = "lz-secret-key-7f3a9";
    static final String WELCOME = "Xos geldiniz, Ayan";

    enum Failure {
        UNREACHABLE(null, LocalazeFetchOutcome.FAILED),
        WRONG_KEY(Stub.Mode.UNAUTHORIZED, LocalazeFetchOutcome.FAILED),
        SERVER_ERROR(Stub.Mode.ERROR, LocalazeFetchOutcome.FAILED),
        TIMEOUT(Stub.Mode.SLOW, LocalazeFetchOutcome.FAILED),
        MALFORMED_BODY(Stub.Mode.MALFORMED, LocalazeFetchOutcome.FAILED),
        OVERSIZED_BODY(Stub.Mode.OVERSIZED, LocalazeFetchOutcome.FAILED),
        CROSS_ORIGIN_REDIRECT(Stub.Mode.REDIRECT_AWAY, LocalazeFetchOutcome.FAILED),
        MAJOR_RELEASE(Stub.Mode.RELEASE, LocalazeFetchOutcome.REFUSED_BY_POLICY);

        final Stub.Mode mode;
        final LocalazeFetchOutcome outcome;

        Failure(Stub.Mode mode, LocalazeFetchOutcome outcome) {
            this.mode = mode;
            this.outcome = outcome;
        }
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    void keepsServingWhateverTheServerDoes(Failure failure, CapturedOutput output) {
        try (Stub stub = new Stub()) {
            if (failure == Failure.MAJOR_RELEASE) stub.release("2.0.0", Stub.fixture("updates/major-2.0.0-ru.json"));
            if (failure.mode != null) stub.mode = failure.mode;
            String baseUrl = failure == Failure.UNREACHABLE ? "http://127.0.0.1:1" : stub.url();
            try (Running app = Running.start("localaze.api-key=" + KEY, "localaze.base-url=" + baseUrl)) {
                LocalazeFetchStatus status = app.runtime().refreshNow();

                assertEquals(failure.outcome, status.outcome(), String.valueOf(status));
                assertEquals(WELCOME, app.get("/welcome"));
                assertEquals("Выход", app.get("/sign-out", "Accept-Language", "ru"));
                assertEquals("1.0.0", app.runtime().version("ru"), "still serving what it was built with");

                String health = app.get("/actuator/health");
                assertEquals("\"UP\"", Json.member(Json.without(health, "components"), "status"), health);
                String localaze = Json.member(Json.member(health, "components"), "localaze");
                assertEquals("\"UP\"", Json.member(localaze, "status"), health);
                String outcome = failure.outcome.name().toLowerCase(Locale.ROOT);
                assertTrue(localaze.contains("\"lastRefresh\":{\"outcome\":\"" + outcome + "\""), health);

                MeterRegistry metrics = app.context.getBean(MeterRegistry.class);
                assertEquals(1.0, metrics.get("localaze.refresh").tag("outcome", outcome).counter().count());
                assertEquals(0.0, metrics.get("localaze.refresh").tag("outcome", "applied").counter().count());

                String info = app.get("/actuator/info");
                String metricsEndpoint = app.get("/actuator/metrics/localaze.refresh");
                for (String shown : List.of(health, info, metricsEndpoint, output.getAll())) {
                    assertFalse(shown.contains(KEY), "the key was shown: " + shown);
                }
                if (failure.mode != null) assertTrue(stub.keys.stream().allMatch(KEY::equals), "the key was sent");
            }
        }
    }

    @Test
    void takesAnUpdateAndShowsWhichVersionServes() {
        try (Stub stub = new Stub().release("1.0.1", Stub.fixture("updates/patch-1.0.1-ru.json"));
                Running app = Running.start("localaze.api-key=" + KEY, "localaze.base-url=" + stub.url())) {
            assertEquals(LocalazeFetchOutcome.APPLIED, app.runtime().refreshNow().outcome());
            assertEquals("Выйти", app.get("/sign-out", "Accept-Language", "ru"));

            String info = app.get("/actuator/info");
            assertTrue(info.contains("\"localaze\":{\"generatedFrom\":\"1.0.0\""), info);
            assertTrue(info.contains("\"ru\":\"1.0.1\""), info);
            assertTrue(info.contains("\"latestSeen\":\"1.0.1\""), info);
            String health = app.get("/actuator/health");
            assertTrue(health.contains("\"lastRefresh\":{\"outcome\":\"applied\",\"version\":\"1.0.1\""), health);
            assertEquals(1.0, app.context.getBean(MeterRegistry.class).get("localaze.refresh")
                    .tag("outcome", "applied").counter().count());
        }
    }

    @Test
    void startsWithNoKeyAndSaysOnceThatRefreshIsOff(CapturedOutput output) {
        try (Running app = Running.start()) {
            assertEquals(WELCOME, app.get("/welcome"));
            assertFalse(app.runtime().status().refreshing());
        }
        String warning = "localaze.api-key is not set, so refresh is off";
        assertEquals(1, output.getAll().split(warning, -1).length - 1, output.getAll());
    }

    @Test
    void neverContactsTheNetworkBeforeTheApplicationIsReady() {
        try (Stub stub = new Stub()) {
            AtomicInteger atStart = new AtomicInteger(-1);
            ApplicationListener<ApplicationStartedEvent> started = event -> atStart.set(stub.requests.get());
            try (Running app = Running.start(List.of(SampleApp.class), List.of(started),
                    "localaze.api-key=" + KEY, "localaze.base-url=" + stub.url())) {
                assertEquals(0, atStart.get(), "nothing reached the network while starting");
                assertEquals(WELCOME, app.get("/welcome"));
                assertEquals(0, stub.requests.get(), "the first check waits an interval after ready");
                assertTrue(app.runtime().status().refreshing());
                app.runtime().refreshNow();
                assertTrue(stub.requests.get() > 0, "the stub is reachable");
            }
        }
    }

    @Test
    void healthIsUpWithDetailsAndInNeitherProbe() {
        try (Running app = Running.start()) {
            String health = app.get("/actuator/health");
            String localaze = Json.member(Json.member(health, "components"), "localaze");
            assertEquals("\"UP\"", Json.member(localaze, "status"), health);
            String details = Json.member(localaze, "details");
            assertEquals("\"1.0.0\"", Json.member(details, "generatedFrom"), details);
            assertEquals("{\"az\":\"1.0.0\",\"ru\":\"1.0.0\"}", Json.member(details, "serving"), details);
            assertEquals("{\"outcome\":\"none\"}", Json.member(details, "lastRefresh"), details);
            for (String probe : List.of("/actuator/health/liveness", "/actuator/health/readiness")) {
                String body = app.get(probe);
                assertFalse(body.contains("localaze"), probe + " " + body);
            }
        }
    }

    @Test
    void stopsWithTheContextWithinTheTimeOfOneRequest() throws Exception {
        Set<Thread> before = refreshThreads();
        try (Stub stub = new Stub()) {
            stub.mode = Stub.Mode.HANG;
            Running app = Running.start("localaze.api-key=" + KEY, "localaze.base-url=" + stub.url(),
                    "localaze.refresh-interval=100ms", "localaze.timeout=1s");
            assertTrue(stub.firstRequest.await(10, TimeUnit.SECONDS), "a check is in flight");
            long started = System.nanoTime();
            app.close();
            long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            assertTrue(millis < 2_500, "shutdown waited " + millis + " ms for a request with a 1 s timeout");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!stopped(before) && System.nanoTime() < deadline) Thread.sleep(50);
            assertTrue(stopped(before), "the refresh thread stopped with the context");
        }
    }

    /** Another test's cached context may hold one of its own, so only this test's count. */
    private static boolean stopped(Set<Thread> before) {
        return before.containsAll(refreshThreads());
    }

    private static Set<Thread> refreshThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.isAlive() && thread.getName().startsWith("localaze-refresh"))
                .collect(Collectors.toSet());
    }
}
