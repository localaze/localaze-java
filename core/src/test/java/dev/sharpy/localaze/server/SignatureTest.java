package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SignatureTest {

    @Test
    @Conformance("signature.retyped-parameter-refused")
    void retypedParameterRefused() {
        Harness harness = new Harness();
        harness.transport.release("1.0.2", Fixtures.read("updates/retyped-1.0.2-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_SIGNATURE, runtime.status().languages().get("ru").outcome());
        assertEquals("1.0.0", runtime.version("ru"));
        assertTrue(harness.reported("inbox.unread.count is now string, generated as number"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("signature.missing-key-refused")
    void missingKeyRefused() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.catalog("updates/patch-1.0.1-ru.json", "1.0.1",
                messages -> messages.remove("auth.sign_out")));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.REFUSED_BY_SIGNATURE, runtime.status().languages().get("ru").outcome());
        assertEquals("1.0.0", runtime.version("ru"));
        assertTrue(harness.reported("auth.sign_out is missing"));
    }

    @Test
    @Conformance("signature.extra-parameter-ignored")
    void extraParameterAccepted() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.catalog("updates/patch-1.0.1-ru.json", "1.0.1", messages ->
                Fixtures.map(messages.get("auth.sign_out")).put("params", List.of(Map.of("name", "extra", "type", "STRING")))));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        assertEquals("1.0.1", runtime.version("ru"));
    }

    @Test
    @Conformance("signature.refusal-is-whole")
    void refusalIsWhole() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.catalog("updates/patch-1.0.1-ru.json", "1.0.1", messages -> {
            Fixtures.text(messages, "auth.welcome", "Привет");
            Fixtures.map(messages.get("auth.welcome")).put("params", List.of());
            Fixtures.text(messages, "billing.due", "Счёт");
        }));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        Harness.Messages ru = Harness.Messages.of(runtime).forLocale("ru");
        assertEquals("Выход", ru.authSignOut());
        assertEquals("Добро пожаловать, Аян", ru.authWelcome("Аян"));
        assertEquals("Оплата до 2026-03-01T00:00:00Z", ru.billingDue(java.time.Instant.parse("2026-03-01T00:00:00Z")));
        assertTrue(harness.storage.writes.stream().noneMatch(key -> key.endsWith("-ru")));
    }

    @Test
    @Conformance("signature.rechecked-after-upgrade")
    void cachedCatalogRecheckedAgainstTheNewSignature() {
        Harness harness = new Harness();
        harness.release = Fixtures.release("settings.title");
        harness.storage.cache.put(harness.cacheKey("ru"), Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        assertEquals("1.0.0", runtime.version("ru"));
        assertEquals("Выход", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertTrue(harness.reported("settings.title is missing"), harness.diagnostics.toString());
    }
}
