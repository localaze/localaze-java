package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ServerTest {

    @Test
    @Conformance("server.swap-is-atomic")
    void readersSeeOneCatalogOrTheOther() throws Exception {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();
        Harness.Messages ru = Harness.Messages.of(runtime).forLocale("ru");
        AtomicBoolean stop = new AtomicBoolean();
        List<String> wrong = new CopyOnWriteArrayList<>();
        List<Thread> readers = new java.util.ArrayList<>();
        for (int t = 0; t < 8; t++) {
            Thread reader = new Thread(() -> {
                while (!stop.get()) {
                    String signOut = ru.authSignOut();
                    if (!signOut.equals("Выход") && !signOut.equals("Выйти")) wrong.add(signOut);
                    String unread = ru.inboxUnread(5);
                    if (!unread.startsWith("У вас 5")) wrong.add(unread);
                }
            });
            reader.start();
            readers.add(reader);
        }
        Thread.sleep(50);
        assertEquals(LocalazeFetchOutcome.APPLIED, runtime.refreshNow().outcome());
        Thread.sleep(50);
        stop.set(true);
        for (Thread reader : readers) reader.join(5_000);

        assertTrue(wrong.isEmpty(), wrong.toString());
        assertEquals("Выйти", ru.authSignOut());
    }

    @Test
    @Conformance("server.languages-independent")
    void oneLanguageFailingHoldsBackNoOther() {
        Harness harness = new Harness();
        harness.transport.live("1.0.1");
        harness.transport.serve("ru", Fixtures.read("updates/patch-1.0.1-ru.json"));
        harness.transport.catalogs.put("az", new LocalazeResponse(500, "{}", null, null));
        LocalazeRuntime runtime = harness.runtime();

        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals("1.0.1", runtime.version("ru"));
        assertEquals("1.0.0", runtime.version("az"));
        assertEquals(LocalazeFetchOutcome.FAILED, status.outcome());
        assertTrue(harness.reported("returned 500"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("server.request-sees-one-release")
    void oneRequestRendersOneRelease() {
        Harness harness = new Harness();
        ThreadLocal<LocalazeScope> request = new ThreadLocal<>();
        harness.config.localeContext(request::get);
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();
        Harness.Messages messages = Harness.Messages.of(runtime);

        request.set(runtime.newScope(() -> LocalazeLocales.acceptLanguage("ru-RU,ru;q=0.9")));
        assertEquals("ru", messages.language());
        assertEquals("Выход", messages.authSignOut());
        runtime.refreshNow();
        assertEquals("Выход", messages.authSignOut());
        assertEquals("Выход", messages.forLocale("ru").authSignOut());

        request.set(runtime.newScope("ru"));
        assertEquals("Выйти", messages.authSignOut());
        request.remove();
        assertEquals("Cixis", messages.authSignOut());
    }

    @Test
    void scopeAsksForTheLanguageOnceAndOnlyWhenRendering() {
        Harness harness = new Harness();
        ThreadLocal<LocalazeScope> request = new ThreadLocal<>();
        harness.config.localeContext(request::get).aliases(java.util.Map.of("RUS", "ru"));
        LocalazeRuntime runtime = harness.runtime();
        AtomicInteger lookups = new AtomicInteger();
        request.set(runtime.newScope(() -> {
            lookups.incrementAndGet();
            return List.of("RUS");
        }));
        assertEquals(0, lookups.get());

        Harness.Messages messages = Harness.Messages.of(runtime);
        assertEquals("Выход", messages.authSignOut());
        assertEquals("У вас 1 сообщение", messages.inboxUnread(1));
        assertEquals(1, lookups.get());
    }

    @Test
    @Conformance("server.no-network-at-start")
    void startingMakesNoRequest() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = harness.runtime().start();
        Harness.Messages messages = Harness.Messages.of(runtime);
        for (Object entry : RenderingTest.rows()) {
            var row = Fixtures.map(entry);
            messages.forLocale((String) row.get("locale")).render((String) row.get("key"), Fixtures.map(row.get("args")));
        }

        assertTrue(harness.transport.requests.isEmpty());
        assertEquals(1, harness.scheduler.pending());
        assertEquals(60_000L, harness.scheduler.delays.get(0));
    }

    @Test
    @Conformance("server.refreshes-on-its-own")
    void refreshesWithoutBeingAsked() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime().start();

        harness.scheduler.elapse();

        assertTrue(harness.transport.urls().get(0).endsWith("/api/v1/read/version"));
        assertEquals("1.0.1", runtime.version("ru"));
        assertEquals(1, harness.scheduler.pending());

        Harness none = new Harness();
        none.config.policy(LocalazeUpdatePolicy.NONE);
        none.runtime().start();
        assertEquals(0, none.scheduler.pending());
        assertTrue(none.transport.requests.isEmpty());
    }

    @Test
    @Conformance("server.wait-varied")
    void waitsAreVaried() {
        Random random = new Random(7);
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            long wait = RefreshSchedule.delayMillis(Duration.ofSeconds(60), 0, random.nextDouble());
            assertTrue(wait >= 54_000 && wait <= 66_000, String.valueOf(wait));
            seen.add(wait);
        }
        assertTrue(seen.size() > 1);

        Harness harness = new Harness();
        harness.random = 0.0;
        harness.runtime().start();
        assertEquals(54_000L, harness.scheduler.delays.get(0));
    }

    @Test
    @Conformance("server.backoff")
    void failuresBackOffAndSuccessResets() {
        Harness harness = new Harness();
        harness.transport.version = new LocalazeResponse(503, "{}", null, null);
        harness.runtime().start();
        for (int i = 0; i < 6; i++) harness.scheduler.elapse();
        harness.transport.live("1.0.0");
        harness.scheduler.elapse();

        assertEquals(List.of(60_000L, 120_000L, 240_000L, 480_000L, 900_000L, 900_000L, 900_000L, 60_000L),
                harness.scheduler.delays);
        for (int failures = 0; failures < 40; failures++) {
            assertTrue(RefreshSchedule.delayMillis(Duration.ofSeconds(60), failures, 0.999) <= 900_000);
        }
    }

    @Test
    @Conformance("server.close-stops-refresh")
    void closeStopsRefresh() throws Exception {
        CountDownLatch inFlight = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        LocalazeTransport hanging = (url, headers) -> {
            started.incrementAndGet();
            inFlight.countDown();
            try {
                Thread.sleep(60_000);
                return FakeTransport.ok("{\"version\":\"1.0.0\"}");
            } catch (InterruptedException interrupted) {
                return LocalazeResponse.failed("interrupted");
            }
        };
        LocalazeConfig config = LocalazeConfig.builder("demo-key")
                .transport(hanging)
                .storage(MemoryStorage.bundled())
                .refreshInterval(Duration.ofMillis(20))
                .timeout(Duration.ofSeconds(2))
                .build();
        LocalazeRuntime runtime = LocalazeRuntime.create(Fixtures.release(), config).start();
        assertTrue(inFlight.await(5, TimeUnit.SECONDS));

        long closing = System.nanoTime();
        runtime.close();
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closing);
        assertTrue(took < 2_500, "close took " + took + "ms");
        int afterClose = started.get();
        Thread.sleep(200);
        assertEquals(afterClose, started.get());
        assertFalse(runtime.status().refreshing());

        AtomicInteger idle = new AtomicInteger();
        LocalazeRuntime quiet = LocalazeRuntime.create(Fixtures.release(), LocalazeConfig.builder("demo-key")
                .transport((url, headers) -> {
                    idle.incrementAndGet();
                    return FakeTransport.ok("{\"version\":\"1.0.0\"}");
                })
                .refreshInterval(Duration.ofMillis(20))
                .build()).start();
        quiet.close();
        Thread.sleep(200);
        assertEquals(0, idle.get());
        assertEquals("Cixis", Harness.Messages.of(quiet).authSignOut());
    }

    @Test
    @Conformance("server.health-informational")
    void statusReportsWithoutJudging() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = harness.runtime();

        harness.transport.version = new LocalazeResponse(401, "{}", null, null);
        runtime.refreshNow();
        LocalazeStatus rejected = runtime.status();
        assertEquals(LocalazeFetchOutcome.FAILED, rejected.lastRefresh().outcome());
        assertEquals("1.0.0", rejected.serving().get("ru"));

        harness.transport.thrown = new IllegalStateException("unreachable");
        runtime.refreshNow();
        assertEquals(LocalazeFetchOutcome.FAILED, runtime.status().lastRefresh().outcome());

        harness.transport.thrown = null;
        harness.transport.release("2.0.0", Fixtures.read("updates/major-2.0.0-ru.json"));
        runtime.refreshNow();
        LocalazeStatus refused = runtime.status();
        assertEquals(LocalazeFetchOutcome.REFUSED_BY_POLICY, refused.lastRefresh().outcome());
        assertEquals("2.0.0", refused.latestSeen());
        assertEquals("1.0.0", refused.generatedFrom());
        assertNotNull(refused.languages().get("ru").detail());
    }
}
