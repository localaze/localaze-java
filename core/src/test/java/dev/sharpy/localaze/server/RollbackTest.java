package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RollbackTest {

    /** A runtime generated from 1.0.0 that has taken {@code held} for every language. */
    static LocalazeRuntime holding(Harness harness, String version, String ru) {
        harness.transport.release(version, ru);
        LocalazeRuntime runtime = harness.runtime();
        assertEquals(LocalazeFetchOutcome.APPLIED, runtime.refreshNow().outcome());
        harness.transport.requests.clear();
        harness.storage.writes.clear();
        harness.diagnostics.clear();
        return runtime;
    }

    @Test
    @Conformance("rollback.followed")
    void rollbackIsFollowed() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = holding(harness, "1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));

        harness.transport.release("1.0.0", Fixtures.read("catalogs/ru.json"));
        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.APPLIED, status.outcome());
        assertEquals("1.0.0", runtime.version("ru"));
        assertEquals("Выход", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertTrue(harness.transport.urls().stream().filter(u -> u.contains("/translations/ru"))
                .allMatch(u -> u.contains("version=1.0.0")));
        assertTrue(harness.reported("from 1.0.1 to 1.0.0"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("rollback.across-a-minor")
    void rollbackAcrossAMinor() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = holding(harness, "1.1.0", Fixtures.read("updates/minor-1.1.0-ru.json"));

        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        runtime.refreshNow();

        assertEquals("1.0.1", runtime.version("ru"));
        assertEquals("Выйти", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
    }

    @Test
    @Conformance("rollback.below-generated-refused")
    void rollbackBelowTheGeneratedVersionRefused() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = holding(harness, "1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));

        harness.transport.release("0.9.0", Fixtures.catalog("catalogs/ru.json", "0.9.0"));
        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_POLICY, status.outcome());
        assertEquals(0, harness.transport.catalogRequests());
        assertEquals("1.0.1", runtime.version("ru"));
    }

    @Test
    @Conformance("rollback.signature-checked")
    void rollbackIsSignatureChecked() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = holding(harness, "1.1.0", Fixtures.read("updates/minor-1.1.0-ru.json"));

        harness.transport.release("1.0.2", Fixtures.read("updates/retyped-1.0.2-ru.json"));
        runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_SIGNATURE, runtime.status().languages().get("ru").outcome());
        assertEquals("1.1.0", runtime.version("ru"));
        assertFalse(harness.storage.writes.contains(harness.cacheKey("ru")));
    }

    @Test
    @Conformance("rollback.pinned-not-followed")
    void pinnedRuntimeFollowsNoRollback() {
        Harness harness = new Harness();
        harness.config.pinnedVersion("1.0.1");
        LocalazeRuntime runtime = holding(harness, "1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));

        harness.transport.release("1.0.0", Fixtures.read("catalogs/ru.json"));
        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.UP_TO_DATE, status.outcome());
        assertEquals("1.0.1", runtime.version("ru"));
        assertTrue(harness.transport.requests.isEmpty());
    }

    @Test
    void ruleBoundaries() {
        LocalazeUpdatePolicy minor = LocalazeUpdatePolicy.MINOR_AND_PATCH;
        assertTrue(Outcomes.followsRollback("1.2.0", "1.1.0", "1.0.0", minor));
        assertFalse(Outcomes.followsRollback("1.2.0", "1.1.0", "1.0.0", LocalazeUpdatePolicy.PATCH_ONLY));
        assertTrue(Outcomes.followsRollback("1.0.3", "1.0.1", "1.0.0", LocalazeUpdatePolicy.PATCH_ONLY));
        assertTrue(Outcomes.followsRollback("1.0.1", "1.0.0", "1.0.0", LocalazeUpdatePolicy.PATCH_ONLY));
        assertFalse(Outcomes.followsRollback("1.0.1", "1.0.0", "1.0.0", LocalazeUpdatePolicy.NONE));
        assertFalse(Outcomes.followsRollback("1.0.1", "0.9.9", "1.0.0", minor));
        assertFalse(Outcomes.followsRollback("1.0.1", "1.0.2", "1.0.0", minor));
        assertFalse(Outcomes.followsRollback("1.0.1", "latest", "1.0.0", minor));
    }
}
