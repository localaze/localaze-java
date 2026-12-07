package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** What a framework binding, such as the Spring Boot starter, builds on. */
class BindingTest {

    @Test
    void findLocaleMatchesOrSaysNone() {
        Harness harness = new Harness();
        harness.config.aliases(Map.of("AZE", "az"));
        LocalazeRuntime runtime = harness.runtime();
        assertEquals("az", runtime.findLocale("AZE"));
        assertEquals("ru", runtime.findLocale("ru_RU"));
        assertEquals("ru", runtime.findLocale(" RU "));
        assertNull(runtime.findLocale("de-DE"), "no fallback: the caller moves on to its next source");
        assertNull(runtime.findLocale(""));
        assertNull(runtime.findLocale(null));
        assertEquals("az", runtime.matchLocale("de-DE"), "matchLocale still falls back");
    }

    @Test
    void theRefreshListenerHearsEveryOutcome() {
        Harness harness = new Harness();
        List<LocalazeFetchOutcome> heard = new CopyOnWriteArrayList<>();
        harness.config.onRefresh(status -> heard.add(status.outcome()));
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();
        runtime.refreshNow();
        runtime.refreshNow();
        assertEquals(List.of(LocalazeFetchOutcome.APPLIED, LocalazeFetchOutcome.UP_TO_DATE), heard);
    }

    @Test
    void aListenerThatThrowsIsCaughtAndReported() {
        Harness harness = new Harness();
        harness.config.onRefresh(status -> {
            throw new IllegalStateException("metrics are down");
        });
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();
        assertEquals(LocalazeFetchOutcome.APPLIED, runtime.refreshNow().outcome());
        assertTrue(harness.reported("The refresh listener failed"), harness.diagnostics.toString());
    }

    @Test
    void renderingOutsideARequestUnderABindingIsSaidOnce() {
        Harness harness = new Harness();
        harness.config.localeContext(() -> null);
        Harness.Messages messages = Harness.Messages.of(harness.runtime());
        assertEquals("Cixis", messages.authSignOut());
        assertEquals("Cixis", messages.authSignOut());
        assertEquals(1, harness.diagnostics.stream().filter(d -> d.contains("Text rendered outside a request")).count());
        assertTrue(harness.reported("forLocale(user.getLanguage())"));

        Harness fixed = new Harness();
        fixed.config.localeContext(() -> null);
        assertEquals("Выход", Harness.Messages.of(fixed.runtime()).forLocale("ru").authSignOut());
        assertTrue(fixed.diagnostics.isEmpty(), "a named language is not a mistake");

        Harness plain = new Harness();
        assertEquals("Cixis", Harness.Messages.of(plain.runtime()).authSignOut());
        assertTrue(plain.diagnostics.isEmpty(), "without a binding there are no requests to be outside of");
    }
}
