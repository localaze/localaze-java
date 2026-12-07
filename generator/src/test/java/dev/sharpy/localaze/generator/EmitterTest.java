package dev.sharpy.localaze.generator;

import static dev.sharpy.localaze.generator.Fixtures.bothWith;
import static dev.sharpy.localaze.generator.Fixtures.json;
import static dev.sharpy.localaze.generator.Fixtures.key;
import static dev.sharpy.localaze.generator.Fixtures.object;
import static dev.sharpy.localaze.generator.Fixtures.param;
import static dev.sharpy.localaze.generator.Fixtures.plan;
import static dev.sharpy.localaze.generator.Fixtures.read;
import static dev.sharpy.localaze.generator.Fixtures.simple;
import static dev.sharpy.localaze.generator.Fixtures.text;
import static dev.sharpy.localaze.generator.Fixtures.withKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The source the generator writes: generator-contract.md sections 5 to 8. */
class EmitterTest {

    static final String PACKAGE = "dev.sharpy.localaze.golden";

    @Test
    @Conformance("generator.golden")
    void golden() throws IOException {
        String source = JavaEmitter.emit(plan().plan(), PACKAGE);
        // UPDATE_GOLDEN=1 rewrites the file. The diff is then reviewed like any
        // other change, which is the point of a golden.
        if ("1".equals(System.getenv("UPDATE_GOLDEN"))) Files.writeString(Fixtures.GOLDEN, source, StandardCharsets.UTF_8);
        assertEquals(Fixtures.read(Fixtures.GOLDEN), source);
    }

    @Test
    void sameInputSameOutput() {
        assertEquals(JavaEmitter.emit(plan().plan(), "p"), JavaEmitter.emit(plan().plan(), "p"));
    }

    @Test
    void theFileIsPureAscii() {
        String source = JavaEmitter.emit(plan().plan(), "p");
        assertTrue(source.chars().allMatch(c -> c == '\n' || (c >= 0x20 && c < 0x7F)), "only printable ASCII and newlines");
    }

    @Test
    @Conformance("generator.typed-accessors")
    void typedAccessors() {
        String source = JavaEmitter.emit(plan().plan(), "p");
        assertTrue(source.contains("    public String authSignOut() {\n"), source);
        assertTrue(source.contains("    public String authWelcome(String name) {\n"
                + "        return this.messages.render(Keys.ALL[1], \"name\", name);\n"), source);
        assertTrue(source.contains("    public String billingDue(Instant when) {\n"), source);
        assertTrue(source.contains("    public String inboxUnread(Number count) {\n"
                + "        return this.messages.select(Keys.ALL[3], count, \"count\", count);\n"), source);
        assertTrue(source.contains("     * @param count {@code count}, a number; it chooses the plural form\n"), source);
    }

    @Test
    void reservedWordsAndObjectMethodsTakeAnUnderscore() {
        List<Map<String, Object>> params = List.of(param("new", "STRING"), param("class", "NUMBER"));
        Map<String, Object> message = new LinkedHashMap<>(simple("x"));
        message.put("params", params);
        Map<String, Object> manifest = withKey(key("default", params, false));
        Fixtures.list(manifest.get("keys")).add(key("wait", List.of(), false));
        Map<String, String> catalogs = new LinkedHashMap<>(bothWith("default", message));
        for (String language : List.of("az", "ru")) {
            Map<String, Object> catalog = json(catalogs.get(language));
            object(catalog.get("messages")).put("wait", simple("y"));
            catalogs.put(language, text(catalog));
        }
        Plan.Result result = plan(manifest, catalogs, false);
        assertEquals(List.of(), result.problems());
        String source = JavaEmitter.emit(result.plan(), "p");
        assertTrue(source.contains("public String default_(String new_, Number class_) {"), source);
        assertTrue(source.contains("render(Keys.ALL[4], \"new\", new_, \"class\", class_);"), source);
        assertTrue(source.contains("     * @param new_ {@code new}, a string\n"), source);
        assertTrue(source.contains("public String wait_() {"), source);
    }

    @Test
    void aLargeCatalogIsSplitBelowTheConstantLimit() {
        Plan.Generation fixture = plan().plan();
        String big = "x".repeat(25_000);
        Plan.Generation large = new Plan.Generation(fixture.environment(), fixture.version(), fixture.contentHash(),
                fixture.sourceLanguage(), fixture.languages(), fixture.keys(), fixture.plurals(),
                Map.of("az", big, "ru", big));
        String source = JavaEmitter.emit(large, "p");
        assertTrue(source.contains("return String.join(\"\",\n"), source.substring(0, 200));
        assertTrue(source.lines().allMatch(line -> line.length() < JavaEmitter.CHUNK + 100), "no literal exceeds a chunk");
    }

    @Test
    void chunksNeverSplitASurrogatePair() {
        String text = "a".repeat(JavaEmitter.CHUNK - 1) + "\uD83D\uDE00" + "b";
        List<String> chunks = JavaEmitter.chunks(text);
        assertEquals(2, chunks.size());
        assertEquals(JavaEmitter.CHUNK - 1, chunks.get(0).length());
        assertEquals(text, String.join("", chunks));
        assertEquals(List.of(""), JavaEmitter.chunks(""));
    }

    @Test
    void manyKeysAreSplitIntoParts() {
        Plan.Key key = new Plan.Key("k", "k", List.of(), null, "");
        List<Plan.Key> keys = java.util.Collections.nCopies(5_000, key);
        List<List<Plan.Key>> parts = JavaEmitter.parts(keys);
        assertTrue(parts.size() > 1);
        assertEquals(5_000, parts.stream().mapToInt(List::size).sum());
    }

    @Test
    void resolverNamesKeepOnlyLettersAndDigits() {
        assertEquals("pluralPtBr", JavaEmitter.resolverName("plural", "pt-BR"));
        assertEquals("CatalogZhHantTw", JavaEmitter.resolverName("Catalog", "zh-Hant-TW"));
        assertEquals("pluralAz", JavaEmitter.resolverName("plural", "a\u202Ez"));
    }

    @Test
    void aPreviewCannotOpenOrCloseTheJavadocBlock() {
        String trap = "a /* b */ c */* d @return \\u002A/ <b>&";
        Plan.Result result = plan(withKey(key("comment.trap", List.of(), false)), bothWith("comment.trap", simple(trap)), false);
        String source = JavaEmitter.emit(result.plan(), "p");
        // The exact line, so a change to the rewrite is a reviewed diff.
        assertTrue(source.contains("     * a /* b *&#47; c *&#47;* d &#64;return &#92;u002A/ &lt;b&gt;&amp;\n"), source);
        String without = JavaEmitter.emit(plan().plan(), "p");
        // Outside the compiled-in catalogs, whose string literals carry the text as it is.
        assertEquals(count(code(without), "*/") + 1, count(code(source), "*/"), "the trap's block ends once, where it should");
    }

    private static String code(String source) {
        return source.substring(0, source.indexOf("private static final class Catalogs {"));
    }

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    @Test
    @Conformance("generator.bidi-escaped")
    void bidiEscaped() {
        String hidden = "x\u202Ey\u2066z\u200Bw\u200F";
        assertEquals("\"x\\u202Ey\\u2066z\\u200Bw\\u200F\"", JavaEmitter.literal(hidden));
        assertEquals("xyzw", JavaEmitter.doc(hidden));
        assertEquals("xyzw", JavaEmitter.comment(hidden));
        for (int code = 0x200B; code <= 0x200F; code++) assertTrue(JavaEmitter.isInvisible(code));
        for (int code = 0x202A; code <= 0x202E; code++) assertTrue(JavaEmitter.isInvisible(code));
        for (int code = 0x2066; code <= 0x2069; code++) assertTrue(JavaEmitter.isInvisible(code));
        assertFalse(JavaEmitter.isInvisible(0x200A));
        assertFalse(JavaEmitter.isInvisible(0x2070));

        Map<String, Object> manifest = withKey(key("bidi.trap", List.of(), false));
        manifest.put("environment", "prod\u202Euction");
        Plan.Result result = plan(manifest, bothWith("bidi.trap", simple(hidden)), false);
        String source = JavaEmitter.emit(result.plan(), "p");
        assertTrue(source.chars().noneMatch(JavaEmitter::isInvisible), "no invisible character reaches the source");
        assertTrue(source.contains("     * xyzw\n"), "the preview drops them");
        assertTrue(source.contains("// environment: production\n"), "the header drops them");
        assertTrue(source.contains("x\\u202Ey\\u2066z\\u200Bw\\u200F"), "the compiled-in catalog escapes them");
    }

    @Test
    void literalsSurviveEveryCharacter() {
        assertEquals("\"\\\\u000a \\\" \\n \\r \\t \\u0000 \\u00E9 \\uD83D\\uDE00\"",
                JavaEmitter.literal("\\u000a \" \n \r \t \u0000 \u00e9 \uD83D\uDE00"));
    }

    @Test
    void aCommentCannotBeEndedByAnEscapedLineBreak() {
        assertEquals("a \\\\u000a b", JavaEmitter.comment("a \\u000a b"));
        assertEquals("a b c", JavaEmitter.comment("a\nb\u2028c"));
    }

    @Test
    void anOperandIsDeclaredOnlyWhenUsed() {
        String source = JavaEmitter.emit(plan().plan(), "p");
        String az = source.substring(source.indexOf("private static String pluralAz"), source.indexOf("private static String pluralRu"));
        assertFalse(az.contains("double i ="), az);
        assertFalse(az.contains("double v ="), az);
        String ru = source.substring(source.indexOf("private static String pluralRu"));
        assertTrue(ru.contains("double i = Math.floor(n);"));
        assertTrue(ru.contains("double v = n == i ? 0 : 1;"));
    }

    @Test
    void theHeaderHasNoTimestampOrPath() {
        String source = JavaEmitter.emit(plan().plan(), "p");
        String header = source.substring(0, source.indexOf("package "));
        assertFalse(header.matches("(?s).*\\d{4}-\\d{2}-\\d{2}.*"), header);
        assertFalse(header.contains(System.getProperty("user.dir")), header);
        assertTrue(header.contains("// version:     1.0.0\n"));
        assertTrue(header.contains("// hash:        6da3ab75b29e3a4d\n"));
    }

    @Test
    void theFixtureManifestNamesItsEnvironment() {
        assertEquals("production", json(read("manifest.json")).get("environment"));
    }
}
