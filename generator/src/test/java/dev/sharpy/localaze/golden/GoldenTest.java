package dev.sharpy.localaze.golden;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.sharpy.localaze.generator.Conformance;
import dev.sharpy.localaze.generator.Fixtures;
import dev.sharpy.localaze.server.LocalazeConfig;
import dev.sharpy.localaze.server.LocalazeGenerated;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.server.LocalazeStorage;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The checked-in golden file, compiled against the runtime: the generators
 * agree because their output renders the same strings (generator-contract.md
 * section 9). This class compiles with {@code -Xlint:all -Werror}, so the
 * generated source compiles without a warning.
 */
class GoldenTest {

    private final List<String> diagnostics = new ArrayList<>();

    private final LocalazeRuntime runtime = LocalazeRuntime.create(Localaze.RELEASE,
            LocalazeConfig.builder("demo-key")
                    .storage(LocalazeStorage.none())
                    .refresh(false)
                    .onDiagnostic((message, error) -> diagnostics.add(message))
                    .build());

    private final Localaze t = Localaze.of(runtime);

    @AfterEach
    void close() {
        runtime.close();
    }

    private static String render(Localaze t, String key, Map<?, ?> args) {
        switch (key) {
            case "auth.sign_out":
                return t.authSignOut();
            case "auth.welcome":
                return t.authWelcome((String) args.get("name"));
            case "billing.due":
                return t.billingDue(Instant.parse((String) args.get("when")));
            case "inbox.unread":
                double count = (Double) args.get("count");
                return t.inboxUnread(count == Math.rint(count) ? (Number) (long) count : (Number) count);
            default:
                return fail("No accessor for " + key);
        }
    }

    @Test
    @Conformance("generator.renders-all")
    void everyExpectedRowRenders() {
        List<Object> rows = Fixtures.list(Fixtures.json(Fixtures.read("expected-renders.json")).get("renders"));
        assertTrue(rows.size() > 10);
        for (Object entry : rows) {
            Map<String, Object> row = Fixtures.object(entry);
            String locale = (String) row.get("locale");
            String key = (String) row.get("key");
            assertEquals(row.get("expect"), render(t.forLocale(locale), key, (Map<?, ?>) row.get("args")),
                    locale + " " + key + " " + row.get("args"));
            if (row.get("category") instanceof String category) {
                double count = (Double) ((Map<?, ?>) row.get("args")).get("count");
                assertEquals("*".equals(category) ? null : category, plural(locale, count), locale + " " + count);
            }
        }
        assertEquals(List.of(), diagnostics, "the compiled-in floor needs nothing else");
    }

    private static String plural(String language, double value) {
        try {
            Method category = Class.forName(Localaze.class.getName() + "$Plurals")
                    .getDeclaredMethod("category", String.class, double.class);
            category.setAccessible(true);
            return (String) category.invoke(null, language, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    @Conformance("generator.plural-guard")
    void aValueOutsideTheGuardResolvesToNoCategory() {
        for (double value : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e15, -1e15, 1e300}) {
            assertNull(plural("ru", value), String.valueOf(value));
            assertNull(plural("az", value), String.valueOf(value));
            assertNotNull(t.forLocale("ru").inboxUnread(value), "renders the catch-all, does not crash");
        }
        assertEquals("one", plural("ru", 1e15 - 9), "just under the guard still resolves");
        assertEquals("one", plural("ru", -1), "the absolute value");
        assertNull(plural("xx", 1), "a language the release does not carry");
        assertTrue(t.forLocale("ru").inboxUnread(Double.POSITIVE_INFINITY).endsWith(" сообщения"), "the * variant");
    }

    @Test
    void theMembersDescribeTheRelease() {
        assertEquals(List.of("az", "ru"), t.supportedLocales());
        assertEquals("az", t.sourceLocale());
        assertEquals("1.0.0", t.generatedFrom());
        assertEquals("6da3ab75b29e3a4d", t.contentHash());
        assertSame(runtime, t.runtime());
    }

    @Test
    void forLocaleMatchesAnySpellingAServiceHolds() {
        assertEquals("Выход", t.forLocale("ru_RU").authSignOut());
        assertEquals("Cixis", t.forLocale("AZ").authSignOut());
        assertEquals("Cixis", t.forLocale("de-DE").authSignOut(), "the default for a language the release lacks");
        assertSame(t.forLocale("ru"), t.forLocale("ru-RU"), "one instance per language");
        assertEquals("Cixis", t.authSignOut(), "outside a request, the default language");
    }

    @Test
    void theRegistrationIsFoundWithoutAClassName() {
        List<LocalazeGenerated<?>> found = LocalazeGenerated.find(GoldenTest.class.getClassLoader());
        assertEquals(1, found.size());
        LocalazeGenerated<?> registration = found.get(0);
        assertSame(Localaze.class, registration.type());
        assertSame(Localaze.RELEASE, registration.release());
        assertEquals("Выход", ((Localaze) registration.wrap(runtime)).forLocale("ru").authSignOut());
    }
}
