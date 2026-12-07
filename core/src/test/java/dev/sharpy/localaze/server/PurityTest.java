package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PurityTest {

    static final Path SOURCES = Path.of("src/main/java");

    static Map<String, String> sources() throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(SOURCES)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                files.put(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8));
            }
        }
        assertFalse(files.isEmpty(), "no sources under " + SOURCES.toAbsolutePath());
        return files;
    }

    static void nowhere(Pattern pattern, Set<String> except) throws IOException {
        sources().forEach((name, text) -> {
            if (!except.contains(name)) assertFalse(pattern.matcher(text).find(), name + " contains " + pattern);
        });
    }

    @Test
    @Conformance("purity.no-mf2-parser")
    void noMessageFormat() throws IOException {
        // The JavaScript SDK's markers, at a word boundary, so Java's Matcher is not mistaken for MF2.
        nowhere(Pattern.compile("\\.match\\b|\\.input\\b|\\{\\{"), Set.of());
    }

    @Test
    @Conformance("purity.no-cldr-data")
    void noPluralTables() throws IOException {
        nowhere(Pattern.compile("\"(zero|one|two|few|many|other)\""), Set.of());
    }

    @Test
    @Conformance("purity.no-translations-in-package")
    void noProjectContent() throws IOException {
        for (String content : List.of("auth.sign_out", "inbox.unread", "billing.due", "Выход", "Cixis", "6da3ab75b29e3a4d")) {
            nowhere(Pattern.compile(Pattern.quote(content)), Set.of());
        }
    }

    @Test
    @Conformance("purity.core-has-no-platform-io")
    void ioOnlyBehindTheSeams() throws IOException {
        nowhere(Pattern.compile("HttpURLConnection|openConnection|java\\.net\\.Socket|HttpClient"),
                Set.of("LocalazeHttpTransport.java"));
        nowhere(Pattern.compile("\\bFiles\\.|FileInputStream|FileOutputStream|getResourceAsStream"),
                Set.of("LocalazeStorage.java"));
        assertTrue(sources().containsKey("LocalazeTransport.java"));
    }
}
