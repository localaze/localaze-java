package dev.sharpy.localaze.generator;

import static dev.sharpy.localaze.generator.Fixtures.bothWith;
import static dev.sharpy.localaze.generator.Fixtures.catalogs;
import static dev.sharpy.localaze.generator.Fixtures.json;
import static dev.sharpy.localaze.generator.Fixtures.key;
import static dev.sharpy.localaze.generator.Fixtures.object;
import static dev.sharpy.localaze.generator.Fixtures.param;
import static dev.sharpy.localaze.generator.Fixtures.plan;
import static dev.sharpy.localaze.generator.Fixtures.read;
import static dev.sharpy.localaze.generator.Fixtures.ruWithout;
import static dev.sharpy.localaze.generator.Fixtures.simple;
import static dev.sharpy.localaze.generator.Fixtures.text;
import static dev.sharpy.localaze.generator.Fixtures.withKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Every check of generator-contract.md section 4, made before anything is written. */
class PlanTest {

    private static Map<String, Object> manifestWithRule(String language, String category, String condition) {
        Map<String, Object> manifest = json(read("manifest.json"));
        object(manifest.get("pluralRules")).put(language, Map.of(category, condition));
        return manifest;
    }

    @Test
    void theFixturePlansCleanly() {
        Plan.Result result = plan();
        assertEquals(List.of(), result.problems());
        assertEquals(List.of(), result.warnings());
        Plan.Generation plan = result.plan();
        assertEquals("production", plan.environment());
        assertEquals("1.0.0", plan.version());
        assertEquals("az", plan.sourceLanguage());
        assertEquals(List.of("az", "ru"), plan.languages());
        assertEquals(List.of("authSignOut", "authWelcome", "billingDue", "inboxUnread"),
                plan.keys().stream().map(Plan.Key::accessor).toList());
        assertEquals("count", plan.keys().get(3).selector());
        assertEquals(List.of("few", "many", "one"),
                plan.plurals().get(1).categories().stream().map(Map.Entry::getKey).toList(), "name order");
    }

    @Test
    void catalogsAreCarriedByteForByte() {
        assertEquals(catalogs(), plan().plan().catalogs());
    }

    @Test
    @Conformance("generator.missing-catalog")
    void missingCatalog() {
        Plan.Result result = Plan.plan(read("manifest.json"), Map.of("az", read("catalogs/az.json")), false);
        assertNull(result.plan());
        assertTrue(result.problems().contains("No catalog for language \"ru\"."), result.problems().toString());
    }

    @Test
    @Conformance("generator.missing-key")
    void missingKey() {
        Map<String, String> catalogs = catalogs();
        catalogs.put("ru", ruWithout("auth.sign_out"));
        Plan.Result result = Plan.plan(read("manifest.json"), catalogs, false);
        assertNull(result.plan());
        assertEquals(List.of("auth.sign_out is missing in ru."), result.problems());
    }

    @Test
    @Conformance("generator.allow-gaps")
    void allowGaps() {
        Map<String, String> catalogs = catalogs();
        catalogs.put("ru", ruWithout("auth.sign_out"));
        Plan.Result result = Plan.plan(read("manifest.json"), catalogs, true);
        assertNotNull(result.plan());
        assertEquals(List.of(), result.problems());
        assertEquals(List.of("auth.sign_out is missing in ru."), result.warnings());
    }

    @Test
    @Conformance("generator.version-mismatch")
    void versionMismatch() {
        Map<String, Object> ru = json(read("catalogs/ru.json"));
        ru.put("version", "1.0.1");
        Map<String, String> catalogs = catalogs();
        catalogs.put("ru", text(ru));
        Plan.Result result = Plan.plan(read("manifest.json"), catalogs, false);
        assertNull(result.plan());
        assertEquals(List.of("The \"ru\" catalog is version 1.0.1, but the manifest is 1.0.0."), result.problems());
    }

    @Test
    @Conformance("generator.unsupported-operand")
    void unsupportedOperand() {
        Plan.Result result = plan(manifestWithRule("ru", "one", "f == 1"), catalogs(), false);
        assertNull(result.plan());
        assertEquals(1, result.problems().size());
        assertTrue(result.problems().get(0).contains("\"ru\""), result.problems().get(0));
        assertTrue(result.problems().get(0).contains("uses f"), result.problems().get(0));
    }

    @Test
    @Conformance("generator.unrecognised-rule")
    void unrecognisedRule() {
        for (String condition : List.of("n == 1; exit(0)", "n == 1 ? 1 : 0", "n == \"1\"", "n == 1 /* */")) {
            Plan.Result result = plan(manifestWithRule("ru", "one", condition), catalogs(), false);
            assertNull(result.plan(), condition);
            assertEquals(1, result.problems().size(), condition);
            assertTrue(result.problems().get(0).contains("\"ru\""), result.problems().get(0));
        }
    }

    @Test
    void anUnrecognisedCategoryIsRefused() {
        Plan.Result result = plan(manifestWithRule("ru", "One\"; x", "n == 1"), catalogs(), false);
        assertNull(result.plan());
        assertTrue(result.problems().get(0).contains("unrecognised category"), result.problems().toString());
    }

    @Test
    @Conformance("generator.accessor-collision")
    void accessorCollision() {
        Map<String, Object> manifest = json(read("manifest.json"));
        manifest.put("keys", List.of(key("a.b_c", List.of(), false), key("a_b.c", List.of(), false)));
        Map<String, String> catalogs = bothWith("a_b.c", simple("x"));
        Plan.Result result = plan(manifest, catalogs, true);
        assertNull(result.plan());
        assertTrue(result.problems().contains("Keys \"a.b_c\" and \"a_b.c\" both generate the accessor \"aBC\"."),
                result.problems().toString());
    }

    @Test
    @Conformance("generator.reserved-member")
    void reservedMember() {
        for (String reserved : List.of("runtime", "for_locale", "supported.locales", "to-string", "hash_code")) {
            Plan.Result result = plan(withKey(key(reserved, List.of(), false)), bothWith(reserved, simple("x")), false);
            assertNull(result.plan(), reserved);
            assertTrue(result.problems().get(0).startsWith("Key \"" + reserved + "\""), result.problems().toString());
            assertTrue(result.problems().get(0).contains("which is reserved"), result.problems().toString());
        }
    }

    @Test
    void aKeyWithNoValidAccessorIsRefused() {
        for (String bad : List.of("9lives", "café", "a b", "...")) {
            Plan.Result result = plan(withKey(key(bad, List.of(), false)), bothWith(bad, simple("x")), false);
            assertNull(result.plan(), bad);
            assertTrue(result.problems().get(0).contains("gives no valid accessor name"), result.problems().toString());
        }
    }

    @Test
    void parametersThatCollideAreRefused() {
        List<Map<String, Object>> params = List.of(param("user_name", "STRING"), param("user.name", "STRING"));
        Map<String, Object> message = new LinkedHashMap<>(simple("x"));
        message.put("params", params);
        Plan.Result result = plan(withKey(key("greeting", params, false)), bothWith("greeting", message), false);
        assertNull(result.plan());
        assertTrue(result.problems().get(0).contains("both generate \"userName\""), result.problems().toString());
    }

    @Test
    @Conformance("generator.non-number-selector")
    void nonNumberSelector() {
        List<Map<String, Object>> params = List.of(param("who", "STRING"));
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("selectors", List.of("who"));
        message.put("params", params);
        message.put("variants", Map.of("*", List.of(Map.of("var", "who", "type", "STRING"))));
        Plan.Result result = plan(withKey(key("greeting", params, true)), bothWith("greeting", message), false);
        assertNull(result.plan());
        assertEquals(1, result.problems().size());
        assertTrue(result.problems().get(0).contains("\"greeting\" selects on $who, a STRING"), result.problems().toString());
    }

    @Test
    @Conformance("generator.all-problems-reported")
    void allProblemsReported() {
        Plan.Result result = plan(manifestWithRule("ru", "one", "t == 1"), Map.of("az", read("catalogs/az.json")), false);
        assertNull(result.plan());
        assertEquals(2, result.problems().size(), result.problems().toString());
    }

    @Test
    @Conformance("generator.bad-language")
    void badLanguage() {
        for (String bad : List.of("pt_BR", "EN")) {
            Map<String, Object> manifest = json(read("manifest.json"));
            manifest.put("languages", List.of("az", "ru", bad));
            Map<String, String> catalogs = catalogs();
            catalogs.put(bad, read("catalogs/ru.json"));
            Plan.Result result = plan(manifest, catalogs, false);
            assertNull(result.plan());
            assertEquals(1, result.problems().size(), result.problems().toString());
            assertTrue(result.problems().get(0).startsWith(
                    "Language \"" + bad + "\" does not match ^[a-z]{2}(-[A-Za-z0-9]{2,8})*$"), result.problems().get(0));
        }
        for (String good : List.of("az", "ru", "pt-BR", "zh-Hant-TW", "sr-Latn")) {
            assertTrue(Plan.LANGUAGE.matcher(good).matches(), good);
        }
        for (String bad : List.of("", "a", "AZ", "eng", "az_AZ", "az-", "az-x", "../az", "az/..", "az.json",
                "az-‮ru", "az\n")) {
            assertFalse(Plan.LANGUAGE.matcher(bad).matches(), bad);
        }
    }

    @Test
    @Conformance("generator.path-traversal")
    void aLanguageThatIsAPathFails() {
        Map<String, Object> manifest = json(read("manifest.json"));
        manifest.put("languages", List.of("az", "ru", "../../package"));
        Map<String, String> catalogs = catalogs();
        catalogs.put("../../package", read("catalogs/ru.json"));
        Plan.Result result = plan(manifest, catalogs, false);
        assertNull(result.plan());
        assertEquals(1, result.problems().size(), result.problems().toString());
        assertTrue(result.problems().get(0).startsWith("Language \"../../package\" does not match"), result.problems().get(0));
    }

    @Test
    @Conformance("generator.source-language-missing")
    void sourceLanguageMissing() {
        Map<String, Object> manifest = json(read("manifest.json"));
        manifest.put("sourceLanguage", "en");
        Plan.Result result = plan(manifest, catalogs(), false);
        assertNull(result.plan());
        assertEquals(List.of("The source language \"en\" is not one of the manifest's languages."), result.problems());
    }

    @Test
    void malformedInputsAreProblemsNotExceptions() {
        assertEquals(List.of("The manifest is not valid JSON."), Plan.plan("{", catalogs(), false).problems());
        assertEquals(List.of("The manifest is not a JSON object."), Plan.plan("[]", catalogs(), false).problems());
        Map<String, String> catalogs = catalogs();
        catalogs.put("ru", "not json");
        assertEquals(List.of("The \"ru\" catalog is not valid JSON."),
                Plan.plan(read("manifest.json"), catalogs, false).problems());
    }

    @Test
    void thePreviewIsOneLineAndNeverSplitsASurrogatePair() {
        String emoji = "😀";
        String text = "a".repeat(79) + emoji + "\nmore";
        Plan.Result result = plan(withKey(key("long.text", List.of(), false)), bothWith("long.text", simple(text)), false);
        String preview = result.plan().keys().get(4).preview();
        assertEquals("a".repeat(79) + "…", preview);
        String lines = "one\ntwo\r\nthree\tfour";
        result = plan(withKey(key("lines", List.of(), false)), bothWith("lines", simple(lines)), false);
        assertEquals("one two three four", result.plan().keys().get(4).preview());
    }

    @Test
    void lowerCamel() {
        assertEquals("authSignOut", Plan.lowerCamel("auth.sign_out"));
        assertEquals("userName", Plan.lowerCamel("user_name"));
        assertEquals("aBC", Plan.lowerCamel("a.b_c"));
        assertEquals("xY", Plan.lowerCamel("-x--y-"));
        assertEquals("", Plan.lowerCamel("._-"));
    }
}
