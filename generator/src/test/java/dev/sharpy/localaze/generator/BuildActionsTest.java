package dev.sharpy.localaze.generator;

import static dev.sharpy.localaze.generator.Fixtures.json;
import static dev.sharpy.localaze.generator.Fixtures.key;
import static dev.sharpy.localaze.generator.Fixtures.list;
import static dev.sharpy.localaze.generator.Fixtures.object;
import static dev.sharpy.localaze.generator.Fixtures.param;
import static dev.sharpy.localaze.generator.Fixtures.read;
import static dev.sharpy.localaze.generator.Fixtures.text;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sharpy.localaze.server.LocalazeResponse;
import dev.sharpy.localaze.server.LocalazeTransport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the Maven and Gradle plugins do, tested once, below both. */
class BuildActionsTest {

    @TempDir
    Path directory;

    private final List<String> requests = new ArrayList<>();

    /** A server publishing {@code manifest} and {@code catalogs}. */
    private LocalazeTransport serving(String manifest, Map<String, String> catalogs) {
        return (url, headers) -> {
            requests.add(url);
            if (url.contains("/manifest")) return new LocalazeResponse(200, manifest, null, null);
            String language = url.substring(url.lastIndexOf('/') + 1, url.indexOf('?'));
            String catalog = catalogs.get(language);
            return catalog == null ? new LocalazeResponse(404, "{}", null, null) : new LocalazeResponse(200, catalog, null, null);
        };
    }

    private LocalazeTransport fixtureServer() {
        return serving(read("manifest.json"), Fixtures.catalogs());
    }

    /** The fixture manifest moved to {@code version}. */
    private static Map<String, Object> release(String version) {
        Map<String, Object> manifest = json(read("manifest.json"));
        manifest.put("version", version);
        return manifest;
    }

    private static Map<String, String> catalogsAt(String version) {
        Map<String, String> catalogs = new LinkedHashMap<>();
        for (String language : List.of("az", "ru")) {
            Map<String, Object> catalog = json(read("catalogs/" + language + ".json"));
            catalog.put("version", version);
            catalogs.put(language, text(catalog));
        }
        return catalogs;
    }

    private Path release() {
        return directory.resolve("src/main/localaze");
    }

    // ---- Changes ------------------------------------------------------------------------------------

    @Test
    void theWorstChangeDecidesAndEveryChangeIsNamed() {
        Map<String, Object> after = release("2.0.0");
        List<Object> keys = list(after.get("keys"));
        keys.remove(3);
        Map<String, Object> welcome = object(keys.get(1));
        welcome.put("params", List.of(param("name", "STRING"), param("title", "STRING")));
        keys.add(key("auth.reset", List.of(), false));
        Map<String, String> catalogs = catalogsAt("2.0.0");

        Changes.Classification classification =
                Changes.between(read("manifest.json"), Fixtures.catalogs(), text(after), catalogs);
        assertEquals(Changes.Bump.MAJOR, classification.bump());
        assertEquals("1.0.0 -> 2.0.0 major: inbox.unread removed; auth.welcome gained title (STRING); auth.reset added",
                classification.summary("1.0.0", "2.0.0", 25));
        assertEquals("1.0.0 -> 2.0.0 major: inbox.unread removed; and 2 more", classification.summary("1.0.0", "2.0.0", 1));
    }

    @Test
    void retypingLosingAndSelectionAreMajor() {
        Map<String, Object> after = release("2.0.0");
        List<Object> keys = list(after.get("keys"));
        object(keys.get(1)).put("params", List.of());
        object(keys.get(2)).put("params", List.of(param("when", "STRING")));
        object(keys.get(3)).put("selects", false);
        Changes.Classification classification =
                Changes.between(read("manifest.json"), Fixtures.catalogs(), text(after), catalogsAt("2.0.0"));
        assertEquals(List.of("auth.welcome lost name", "billing.due: when is now STRING, was DATETIME",
                "inbox.unread no longer selects"),
                classification.changes().stream().map(Changes.Change::description).toList(), "manifest order");
        assertEquals(Changes.Bump.MAJOR, classification.bump());
    }

    @Test
    void aTranslationFilledInOrTakenAwayIsNamedSoNotReworded() {
        Map<String, Object> ru = json(Fixtures.catalogs().get("ru"));
        object(ru.get("messages")).remove("auth.sign_out");
        Map<String, String> gap = new HashMap<>(Fixtures.catalogs());
        gap.put("ru", text(ru));

        Changes.Classification filled = Changes.between(read("manifest.json"), gap, read("manifest.json"), Fixtures.catalogs());
        assertEquals("1.0.0 -> 1.0.1 patch: auth.sign_out translated (ru)", filled.summary("1.0.0", "1.0.1", 25));
        Changes.Classification lost = Changes.between(read("manifest.json"), Fixtures.catalogs(), read("manifest.json"), gap);
        assertEquals("1.0.0 -> 1.0.1 patch: auth.sign_out untranslated (ru)", lost.summary("1.0.0", "1.0.1", 25));
    }

    @Test
    void addingIsMinorAndRewordingIsPatch() {
        Map<String, Object> after = release("1.1.0");
        after.put("languages", List.of("az", "ru", "en"));
        Changes.Classification minor = Changes.between(read("manifest.json"), Fixtures.catalogs(), text(after), catalogsAt("1.1.0"));
        assertEquals(Changes.Bump.MINOR, minor.bump());
        assertEquals("1.0.0 -> 1.1.0 minor: language en added", minor.summary("1.0.0", "1.1.0", 25));

        Map<String, String> reworded = catalogsAt("1.0.1");
        Map<String, Object> ru = json(reworded.get("ru"));
        object(object(ru.get("messages")).get("auth.sign_out")).put("variants", Map.of("*", List.of(Map.of("text", "Выйти"))));
        reworded.put("ru", text(ru));
        Changes.Classification patch = Changes.between(read("manifest.json"), Fixtures.catalogs(), text(release("1.0.1")), reworded);
        assertEquals(Changes.Bump.PATCH, patch.bump());
        assertEquals("1.0.0 -> 1.0.1 patch: auth.sign_out reworded (ru)", patch.summary("1.0.0", "1.0.1", 25));

        Map<String, Object> fewer = release("2.0.0");
        fewer.put("languages", List.of("az"));
        assertEquals("language ru removed",
                Changes.between(read("manifest.json"), Fixtures.catalogs(), text(fewer), catalogsAt("2.0.0")).changes().get(0).description());

        assertEquals(Changes.Bump.NONE,
                Changes.between(read("manifest.json"), Fixtures.catalogs(), read("manifest.json"), Fixtures.catalogs()).bump());
    }

    // ---- Pull ---------------------------------------------------------------------------------------

    @Test
    void theFirstPullSavesTheReleaseAsServed() throws IOException {
        BuildActions.Report report = BuildActions.pull(fixtureServer(), "secret-key", "1.0.0", "https://localaze.com", false, release());
        assertFalse(report.failed(), report.problems().toString());
        assertTrue(report.info().get(0).startsWith("First pull: 1.0.0 (production), 4 keys in az, ru."), report.info().toString());
        assertArrayEquals(Files.readAllBytes(Fixtures.FIXTURES.resolve("manifest.json")), Files.readAllBytes(release().resolve("manifest.json")));
        for (String language : List.of("az", "ru")) {
            assertArrayEquals(Files.readAllBytes(Fixtures.FIXTURES.resolve("catalogs/" + language + ".json")),
                    Files.readAllBytes(release().resolve("catalogs/" + language + ".json")));
        }
        assertEquals("https://localaze.com/api/v1/read/manifest?version=1.0.0&strict=true", requests.get(0));
        assertNoFileContains(directory, "secret-key");
    }

    @Test
    void aLaterPullNamesWhatChanged() throws IOException {
        assertFalse(BuildActions.pull(fixtureServer(), "k", null, "https://localaze.com", false, release()).failed());
        Map<String, Object> after = release("1.1.0");
        after.put("languages", List.of("az"));
        Map<String, String> catalogs = catalogsAt("1.1.0");
        catalogs.remove("ru");
        BuildActions.Report report = BuildActions.pull(serving(text(after), catalogs), "k", null, "https://localaze.com", false, release());
        assertFalse(report.failed(), report.problems().toString());
        assertEquals("1.0.0 -> 1.1.0 major: language ru removed", report.info().get(0));
        assertFalse(Files.exists(release().resolve("catalogs/ru.json")), "a removed language's catalog is removed");
        assertTrue(Files.exists(release().resolve("catalogs/az.json")));
    }

    @Test
    void aReleaseThatWouldNotGenerateIsNotSaved() throws IOException {
        Map<String, String> catalogs = Fixtures.catalogs();
        catalogs.put("ru", Fixtures.ruWithout("auth.sign_out"));
        BuildActions.Report report = BuildActions.pull(serving(read("manifest.json"), catalogs), "k", null,
                "https://localaze.com", false, release());
        assertTrue(report.failed());
        assertEquals(List.of("auth.sign_out is missing in ru."), report.problems());
        assertFalse(Files.exists(release()));
    }

    @Test
    void pullNeedsAKey() {
        BuildActions.Report report = BuildActions.pull(fixtureServer(), null, null, "https://localaze.com", false, release());
        assertTrue(report.failed());
        assertTrue(report.problems().get(0).contains("LOCALAZE_KEY"));
        assertEquals(List.of(), requests);
    }

    // ---- Generate -----------------------------------------------------------------------------------

    private BuildActions.Report generate(String packageName, BuildActions.Online online) {
        return BuildActions.generate(release(), packageName, false, directory.resolve("build/sources"),
                directory.resolve("build/resources"), online);
    }

    @Test
    void generatesOfflineFromTheSavedRelease() throws IOException {
        assertFalse(BuildActions.pull(fixtureServer(), "k", null, "https://localaze.com", false, release()).failed());
        requests.clear();
        BuildActions.Report report = generate("com.example.i18n", null);
        assertFalse(report.failed(), report.problems().toString());
        assertEquals(List.of(), report.warnings());
        assertEquals(List.of(), requests, "offline");
        Path source = directory.resolve("build/sources/com/example/i18n/Localaze.java");
        assertTrue(Files.readString(source).contains("package com.example.i18n;"));
        assertEquals("com.example.i18n.Localaze$Registration\n",
                Files.readString(directory.resolve("build/resources/META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated")));
        assertArrayEquals(Files.readAllBytes(Fixtures.FIXTURES.resolve("catalogs/ru.json")),
                Files.readAllBytes(directory.resolve("build/resources/localaze/ru.json")));

        // Unchanged output keeps its timestamp, so nothing downstream rebuilds.
        Files.setLastModifiedTime(source, FileTime.fromMillis(0));
        assertFalse(generate("com.example.i18n", null).failed());
        assertEquals(0, Files.getLastModifiedTime(source).toMillis());

        // A renamed package leaves no second Localaze behind.
        assertFalse(generate("com.example.text", null).failed());
        assertFalse(Files.exists(source));
        assertTrue(Files.exists(directory.resolve("build/sources/com/example/text/Localaze.java")));
    }

    @Test
    void withNothingSavedItSaysHowToFixIt() {
        BuildActions.Report report = generate("p", null);
        assertTrue(report.failed());
        assertTrue(report.problems().get(0).startsWith("No saved release at "), report.problems().toString());
        assertTrue(report.problems().get(0).contains("localaze:pull"));

        BuildActions.Report unpinned = generate("p", new BuildActions.Online(fixtureServer(), "k", null, "https://localaze.com"));
        assertTrue(unpinned.failed(), "online generation needs a pinned version");
        assertEquals(List.of(), requests);
    }

    @Test
    void withNothingSavedAPinnedVersionGeneratesOnlineAndSaysSo() {
        BuildActions.Report report = generate("p", new BuildActions.Online(fixtureServer(), "k", "1.0.0", "https://localaze.com"));
        assertFalse(report.failed(), report.problems().toString());
        assertTrue(report.warnings().get(0).contains("This build now needs the network and LOCALAZE_KEY"), report.warnings().toString());
        assertEquals(3, requests.size());
    }

    @Test
    void aGenerationFailureNamesEveryProblem() throws IOException {
        assertFalse(BuildActions.pull(fixtureServer(), "k", null, "https://localaze.com", false, release()).failed());
        Files.delete(release().resolve("catalogs/ru.json"));
        BuildActions.Report report = generate("p", null);
        assertTrue(report.failed());
        assertEquals(List.of("No catalog for language \"ru\"."), report.problems());
    }

    // ---- Outdated -----------------------------------------------------------------------------------

    private BuildActions.Report outdated(String live, boolean failIfOutdated) {
        return BuildActions.outdated(serving(text(release(live)), Map.of()), "k", "https://localaze.com", release(), failIfOutdated);
    }

    @Test
    void outdatedComparesTheSavedReleaseWithTheLiveOne() {
        assertFalse(BuildActions.pull(fixtureServer(), "k", null, "https://localaze.com", false, release()).failed());

        BuildActions.Report same = outdated("1.0.0", true);
        assertFalse(same.failed());
        assertEquals(List.of("Up to date: the saved release is the live 1.0.0."), same.info());

        BuildActions.Report minor = outdated("1.2.0", false);
        assertFalse(minor.failed());
        assertTrue(minor.warnings().get(0).contains("newer than the saved 1.0.0"), minor.warnings().toString());

        BuildActions.Report major = outdated("2.0.0", false);
        assertFalse(major.failed(), "only a configured gate fails the build");
        assertTrue(major.warnings().get(0).contains("is a newer major than the saved 1.0.0. A service built from 1.x refuses every 2.x update"),
                major.warnings().toString());

        BuildActions.Report gated = outdated("1.0.1", true);
        assertTrue(gated.failed());

        BuildActions.Report behind = outdated("0.9.0", true);
        assertFalse(behind.failed());
        assertTrue(behind.info().get(0).contains("rolled back"));

        assertTrue(BuildActions.outdated(fixtureServer(), null, "https://localaze.com", release(), false).failed());
    }

    @Test
    void outdatedWithNothingSavedFails() {
        BuildActions.Report report = outdated("1.0.0", false);
        assertTrue(report.failed());
        assertTrue(report.problems().get(0).startsWith("No saved release"));
    }

    // ---- Configuration ------------------------------------------------------------------------------

    @Test
    void theDefaultPackageComesFromTheGroup() {
        assertEquals("com.example.localaze", BuildActions.defaultPackage("com.example"));
        assertEquals("com.mycompany.localaze", BuildActions.defaultPackage("com.my-company"));
        assertEquals("org._3d.localaze", BuildActions.defaultPackage("org.3d"));
        assertEquals("com.int_.localaze", BuildActions.defaultPackage("com.int"));
        assertEquals("io.localaze", BuildActions.defaultPackage("io..-"));
        assertNull(BuildActions.defaultPackage(""));
        assertNull(BuildActions.defaultPackage("-.-"));
        assertNull(BuildActions.defaultPackage(null));
        assertTrue(BuildActions.noPackage().contains("packageName"));
    }

    @Test
    void theRuntimeVersionIsCompared() {
        assertNotEquals("unknown", BuildActions.VERSION, "the build stamps the version");
        assertNull(BuildActions.runtimeMismatch(BuildActions.VERSION));
        assertNull(BuildActions.runtimeMismatch(null));
        assertTrue(BuildActions.runtimeMismatch("0.0.1").contains("depends on the runtime 0.0.1"));
    }

    private static void assertNoFileContains(Path root, String secret) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                assertFalse(Files.readString(file, StandardCharsets.UTF_8).contains(secret), file + " holds the key");
            }
        }
    }
}
