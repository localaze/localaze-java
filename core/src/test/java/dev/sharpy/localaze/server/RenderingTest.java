package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RenderingTest {

    static List<Object> rows() {
        return Fixtures.list(Fixtures.object(Fixtures.read("expected-renders.json")).get("renders"));
    }

    @Test
    @Conformance({"render.all", "server.every-language"})
    void everyRowRendersFromOneRuntime() {
        Harness harness = new Harness();
        Harness.Messages messages = Harness.Messages.of(harness.runtime());
        for (Object entry : rows()) {
            Map<String, Object> row = Fixtures.map(entry);
            Harness.Messages fixed = messages.forLocale((String) row.get("locale"));
            assertEquals(row.get("expect"), fixed.render((String) row.get("key"), Fixtures.map(row.get("args"))),
                    row.toString());
        }
    }

    @Test
    @Conformance("render.missing-category-falls-back")
    void missingCategoryRendersTheCatchAll() {
        Harness harness = new Harness();
        harness.storage.assets.put("ru", Fixtures.catalog("catalogs/ru.json", "1.0.0", messages ->
                Fixtures.map(Fixtures.map(messages.get("inbox.unread")).get("variants")).remove("many")));
        Harness.Messages ru = Harness.Messages.of(harness.runtime()).forLocale("ru");
        assertEquals("У вас 5 сообщения", ru.inboxUnread(5));
    }

    @Test
    @Conformance("render.malformed-part-skipped")
    void malformedPartIsSkipped() {
        Harness harness = new Harness();
        harness.storage.assets.put("ru", Fixtures.catalog("catalogs/ru.json", "1.0.0", messages -> {
            Map<String, Object> variants = Fixtures.map(Fixtures.map(messages.get("auth.welcome")).get("variants"));
            List<Object> parts = new java.util.ArrayList<>(Fixtures.list(variants.get("*")));
            parts.add(1, Map.of("neither", "text nor var"));
            variants.put("*", parts);
        }));
        Harness.Messages ru = Harness.Messages.of(harness.runtime()).forLocale("ru");
        assertEquals("Добро пожаловать, Аян", ru.authWelcome("Аян"));
    }

    @Test
    void numbersRenderAsEverySdkRendersThem() {
        Harness.Messages az = Harness.Messages.of(new Harness().runtime()).forLocale("az");
        assertEquals("3 mesaj", az.inboxUnread(3.0));
        assertEquals("3 mesaj", az.inboxUnread(3L));
        assertEquals("2.5 mesaj", az.inboxUnread(2.5));
        assertEquals(" mesaj", az.inboxUnread(null));
    }
}
