package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyTest {

    @Test
    @Conformance("policy.patch-accepted")
    void patchAccepted() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.APPLIED, status.outcome());
        assertEquals("Выйти", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertEquals("1.0.1", runtime.version("ru"));
    }

    @Test
    @Conformance("policy.patch-accepted-under-patch-only")
    void patchAcceptedUnderPatchOnly() {
        Harness harness = new Harness();
        harness.config.policy(LocalazeUpdatePolicy.PATCH_ONLY);
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        assertEquals(LocalazeFetchOutcome.APPLIED, harness.runtime().refreshNow().outcome());
    }

    @Test
    @Conformance({"policy.minor-accepted", "signature.added-key-ignored"})
    void minorAcceptedWithItsAddedKey() {
        Harness harness = new Harness();
        harness.transport.release("1.1.0", Fixtures.read("updates/minor-1.1.0-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        assertEquals(LocalazeFetchOutcome.APPLIED, runtime.refreshNow().outcome());
        assertEquals("1.1.0", runtime.version("ru"));
        assertNotNull(runtime.state("ru").lookup("settings.title"));
    }

    @Test
    @Conformance("policy.minor-refused-under-patch-only")
    void minorRefusedUnderPatchOnly() {
        Harness harness = new Harness();
        harness.config.policy(LocalazeUpdatePolicy.PATCH_ONLY);
        harness.transport.release("1.1.0", Fixtures.read("updates/minor-1.1.0-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_POLICY, runtime.refreshNow().outcome());
        assertEquals("1.0.0", runtime.version("ru"));
        assertEquals(0, harness.transport.catalogRequests());
        assertTrue(harness.reported("patchOnly"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("policy.major-refused-always")
    void majorRefusedUnderEveryPolicy() {
        for (LocalazeUpdatePolicy policy : List.of(LocalazeUpdatePolicy.NONE, LocalazeUpdatePolicy.PATCH_ONLY,
                LocalazeUpdatePolicy.MINOR_AND_PATCH, LocalazeUpdatePolicy.range("1.0.0", "9.9.9"))) {
            Harness harness = new Harness();
            harness.config.policy(policy);
            harness.transport.release("2.0.0", Fixtures.read("updates/major-2.0.0-ru.json"));
            LocalazeRuntime runtime = harness.runtime();

            assertFalse(runtime.refreshNow().isApplied(), policy.toString());
            assertEquals("1.0.0", runtime.version("ru"), policy.toString());
            assertEquals(0, harness.transport.catalogRequests(), policy.toString());
            assertTrue(harness.storage.writes.isEmpty(), policy.toString());
        }
        assertFalse(LocalazeVersion.accepts("1.0.0", "2.0.0", LocalazeUpdatePolicy.range("1.0.0", "9.9.9")));
    }

    @Test
    @Conformance("policy.none-fetches-nothing")
    void noneMakesNoRequest() {
        Harness harness = new Harness();
        harness.config.policy(LocalazeUpdatePolicy.NONE);
        LocalazeRuntime runtime = harness.runtime().start();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_POLICY, runtime.refreshNow().outcome());
        assertTrue(harness.transport.requests.isEmpty());
        assertEquals(0, harness.scheduler.pending());
    }

    @Test
    @Conformance("policy.same-version-is-up-to-date")
    void sameVersionIsUpToDate() {
        Harness harness = new Harness();
        LocalazeFetchStatus status = harness.runtime().refreshNow();

        assertEquals(LocalazeFetchOutcome.UP_TO_DATE, status.outcome());
        assertEquals(0, harness.transport.catalogRequests());
        assertTrue(harness.diagnostics.isEmpty(), harness.diagnostics.toString());
    }

    @Test
    @Conformance("policy.numeric-comparison")
    void versionsCompareNumerically() {
        assertTrue(LocalazeVersion.accepts("1.9.0", "1.10.0", LocalazeUpdatePolicy.MINOR_AND_PATCH));
        assertTrue(LocalazeVersion.parse("1.10.0").compareTo(LocalazeVersion.parse("1.9.0")) > 0);
        assertTrue(LocalazeVersion.accepts("1.0.9", "1.0.10", LocalazeUpdatePolicy.PATCH_ONLY));
    }

    @Test
    @Conformance("policy.malformed-version-refused")
    void malformedVersionRefused() {
        for (String malformed : List.of("latest", "2.0", "1.0.0.0", "1.0.x", "-1.0.0", "", " ")) {
            assertNull(LocalazeVersion.parse(malformed), malformed);
            assertFalse(LocalazeVersion.accepts("1.0.0", malformed, LocalazeUpdatePolicy.MINOR_AND_PATCH));
        }
        Harness harness = new Harness();
        harness.transport.live("latest");
        LocalazeRuntime runtime = harness.runtime();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_POLICY, runtime.refreshNow().outcome());
        assertEquals(0, harness.transport.catalogRequests());
        assertTrue(harness.reported("latest"), harness.diagnostics.toString());
    }

    @Test
    void rangeTakesOnlyItsBounds() {
        LocalazeUpdatePolicy range = LocalazeUpdatePolicy.range("1.0.2", "1.3.0");
        assertFalse(LocalazeVersion.accepts("1.0.0", "1.0.1", range));
        assertTrue(LocalazeVersion.accepts("1.0.0", "1.0.2", range));
        assertTrue(LocalazeVersion.accepts("1.0.0", "1.3.0", range));
        assertFalse(LocalazeVersion.accepts("1.0.0", "1.3.1", range));
        assertEquals(LocalazeUpdatePolicy.PATCH_ONLY, LocalazeUpdatePolicy.named("patch-only"));
        assertEquals(LocalazeUpdatePolicy.MINOR_AND_PATCH, LocalazeUpdatePolicy.named("MINOR_AND_PATCH"));
        assertNull(LocalazeUpdatePolicy.named("everything"));
    }
}
