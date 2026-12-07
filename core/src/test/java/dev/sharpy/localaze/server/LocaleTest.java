package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class LocaleTest {

    static Map<String, Object> table(String name) {
        return Fixtures.map(Fixtures.object(Fixtures.read("locale-matching.json")).get(name));
    }

    @SuppressWarnings("unchecked")
    static List<String> strings(Object value) {
        return (List<String>) value;
    }

    @Test
    @Conformance("locale.matching")
    void matchingTable() {
        Map<String, Object> table = table("matching");
        LocalazeLocales locales = new LocalazeLocales(strings(table.get("supported")), (String) table.get("fallback"),
                Map.of(), null);
        for (Object entry : Fixtures.list(table.get("rows"))) {
            Map<String, Object> row = Fixtures.map(entry);
            assertEquals(row.get("expect"), locales.choose(strings(row.get("preferred"))), row.toString());
        }
    }

    @Test
    @Conformance("locale.aliases")
    void aliasTable() {
        Map<String, Object> table = table("aliases");
        Map<String, String> aliases = new LinkedHashMap<>();
        Fixtures.map(table.get("map")).forEach((name, language) -> aliases.put(name, (String) language));
        LocalazeLocales locales = new LocalazeLocales(strings(table.get("supported")), (String) table.get("fallback"),
                aliases, null);
        for (Object entry : Fixtures.list(table.get("rows"))) {
            Map<String, Object> row = Fixtures.map(entry);
            assertEquals(row.get("expect"), locales.choose(strings(row.get("preferred"))), row.toString());
        }
    }

    @Test
    @Conformance("locale.alias-to-nothing-reported")
    void aliasToNothingReportedOnce() {
        Map<String, Object> table = table("aliases");
        Map<String, String> aliases = new LinkedHashMap<>();
        Fixtures.map(table.get("map")).forEach((name, language) -> aliases.put(name, (String) language));
        List<String> reported = new CopyOnWriteArrayList<>();
        LocalazeLocales locales = new LocalazeLocales(strings(table.get("supported")), (String) table.get("fallback"),
                aliases, (message, error) -> reported.add(message));
        for (int i = 0; i < 10; i++) locales.choose("KLINGON");

        assertEquals(1, reported.size(), reported.toString());
        for (Object name : Fixtures.list(table.get("reportedOnce"))) {
            assertEquals(1, reported.stream().filter(m -> m.contains("\"" + name + "\"")).count());
        }
        assertEquals("en", locales.choose("KLINGON"));
    }

    @Test
    @Conformance("locale.never-throws")
    void hostileTagsNeverThrow() {
        LocalazeLocales locales = new LocalazeLocales(List.of("az", "ru"), "az", Map.of(), null);
        List<String> hostile = new ArrayList<>(Arrays.asList("", "   ", "ру", "日本語", "\u0000", "-", "_", "--ru", "-ru",
                "a".repeat(10_000), null));
        for (String tag : hostile) assertEquals("az", assertDoesNotThrow(() -> locales.choose(tag)), String.valueOf(tag));
        assertEquals("az", locales.choose(List.of()));
        assertEquals("az", locales.choose((List<String>) null));
        assertEquals("ru", locales.choose(Arrays.asList(null, "", "ru")));
        assertDoesNotThrow(() -> LocalazeLocales.acceptLanguage(",".repeat(100_000) + "ru;q=0.5;;;" + "x".repeat(10_000)));
    }

    @Test
    @Conformance("locale.accept-language")
    void acceptLanguageTable() {
        for (Object entry : Fixtures.list(Fixtures.object(Fixtures.read("accept-language.json")).get("rows"))) {
            Map<String, Object> row = Fixtures.map(entry);
            assertEquals(row.get("tags"), LocalazeLocales.acceptLanguage((String) row.get("header")), row.toString());
        }
    }
}
