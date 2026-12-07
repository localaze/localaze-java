package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.GeneratorSupport;
import dev.sharpy.localaze.server.LocalazeHttpTransport;
import dev.sharpy.localaze.server.LocalazeResponse;
import dev.sharpy.localaze.server.LocalazeTransport;
import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The generator as a library: what the command line and the Maven and Gradle
 * plugins all run. The decisions are in {@link Plan} and the source in
 * {@link JavaEmitter}; this class reads the inputs and writes the outputs.
 *
 * <p>See {@code contract/generator-contract.md}. Nothing here prints or exits;
 * every outcome is returned.
 */
public final class Generator {

    private Generator() {}

    /** The platform, unless a build says otherwise. */
    public static final String DEFAULT_BASE_URL = "https://localaze.com";

    /** For each request, body included, per generator-contract.md section 3. */
    public static final Duration TIMEOUT = Duration.ofSeconds(30);

    /** Where a service's registration is listed, for {@link java.util.ServiceLoader}. */
    public static final String SERVICES_ENTRY = "META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated";

    private static final Pattern PACKAGE_SEGMENT = Pattern.compile("^[A-Za-z_$][A-Za-z0-9_$]*$");

    /**
     * A release as the read API returned it, or every reason it could not be read.
     *
     * @param manifest the manifest's JSON, or null
     * @param catalogs each language's catalog JSON, as served
     * @param problems why the release could not be read; empty when it was
     */
    public record Inputs(String manifest, Map<String, String> catalogs, List<String> problems) {

        /** Copies, so the record cannot change under a caller. */
        public Inputs {
            catalogs = Map.copyOf(catalogs);
            problems = List.copyOf(problems);
        }

        static Inputs failed(String problem) {
            return new Inputs(null, Map.of(), List.of(problem));
        }
    }

    /**
     * What one generation did.
     *
     * @param plan what was generated, or null when nothing was
     * @param problems why nothing was generated; empty on success
     * @param warnings what was generated anyway, such as gaps under allow-gaps
     * @param written every file written, in order; empty when nothing was
     */
    public record Result(Plan.Generation plan, List<String> problems, List<String> warnings, List<Path> written) {

        /** Copies, so the record cannot change under a caller. */
        public Result {
            problems = List.copyOf(problems);
            warnings = List.copyOf(warnings);
            written = List.copyOf(written);
        }

        /** @return whether the source and catalogs were written */
        public boolean succeeded() {
            return plan != null && problems.isEmpty();
        }
    }

    /** @return the transport the generator uses unless it is given one: 30 seconds, 5 MiB, same-origin redirects */
    public static LocalazeTransport defaultTransport() {
        return new LocalazeHttpTransport(TIMEOUT);
    }

    /**
     * Whether {@code name} is a Java package name: dot-separated identifiers,
     * none of them a reserved word.
     *
     * @param name a candidate
     * @return true when it is one
     */
    public static boolean isPackageName(String name) {
        if (name == null || name.isEmpty()) return false;
        for (String segment : name.split("\\.", -1)) {
            if (!PACKAGE_SEGMENT.matcher(segment).matches() || JavaEmitter.RESERVED_WORDS.contains(segment)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The integration key: {@code option} when given, otherwise the
     * environment's {@code LOCALAZE_KEY}. The environment is the better home,
     * since an argument shows in the process list and the shell history, but an
     * explicit option still wins so a one-off run can override it.
     *
     * @param option the key a build or command line was given, or null
     * @param environment the value of {@code LOCALAZE_KEY}, or null
     * @return the key, or null when there is none
     */
    public static String resolveKey(String option, String environment) {
        if (option != null && !option.isEmpty()) return option;
        if (environment != null && !environment.isEmpty()) return environment;
        return null;
    }

    // ---- Reading ------------------------------------------------------------------------------------

    /**
     * Reads a release saved by a build: a manifest file and a directory of
     * {@code <language>.json} catalogs, in the shapes the read API returns.
     *
     * @param manifest the manifest file
     * @param catalogs the catalog directory
     * @return the inputs, or why they could not be read
     */
    public static Inputs read(Path manifest, Path catalogs) {
        if (!Files.isRegularFile(manifest)) return Inputs.failed("No manifest at " + manifest + ".");
        String manifestText;
        try {
            manifestText = Files.readString(manifest, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException unreadable) {
            return Inputs.failed("Could not read " + manifest + ": " + unreadable.getMessage());
        }
        if (!Files.isDirectory(catalogs)) {
            return new Inputs(manifestText, Map.of(), List.of("No catalog directory at " + catalogs + "."));
        }
        // Every catalog present. A missing language is the plan's to report,
        // alongside every other problem.
        Map<String, String> found = new LinkedHashMap<>();
        File[] files = catalogs.toFile().listFiles((directory, name) -> name.endsWith(".json"));
        if (files != null) {
            Arrays.sort(files);
            for (File file : files) {
                if (!file.isFile()) continue;
                try {
                    String name = file.getName();
                    found.put(name.substring(0, name.length() - ".json".length()),
                            Files.readString(file.toPath(), StandardCharsets.UTF_8));
                } catch (IOException | RuntimeException unreadable) {
                    return Inputs.failed("Could not read " + file + ": " + unreadable.getMessage());
                }
            }
        }
        return new Inputs(manifestText, found, List.of());
    }

    /**
     * Fetches a release from the read API: the manifest, then each language's
     * catalog pinned to the version the manifest returned, even when the caller
     * did not pin. A release published between the two requests would otherwise
     * pair one version's manifest with another's catalogs.
     *
     * @param transport how to send each GET
     * @param key the integration key
     * @param version the release, or null for the environment's live release
     * @param baseUrl the platform's URL
     * @param allowGaps whether the server may return a release with missing translations
     * @return the inputs, or why they could not be fetched
     */
    public static Inputs fetch(LocalazeTransport transport, String key, String version, String baseUrl, boolean allowGaps) {
        if (key == null || key.isEmpty()) return Inputs.failed("No integration key: set LOCALAZE_KEY.");
        // Before any request, so the key never goes to a URL that would expose it.
        String refused = GeneratorSupport.baseUrlProblem(baseUrl);
        if (refused != null) return Inputs.failed("--base-url: " + refused + ".");
        String base = GeneratorSupport.trimmedBaseUrl(baseUrl);

        List<String[]> query = new ArrayList<>();
        if (version != null && !version.isEmpty()) query.add(new String[] {"version", version});
        query.add(new String[] {"strict", allowGaps ? "false" : "true"});
        Fetched manifest = get(transport, base, "/api/v1/read/manifest", query, key);
        if (manifest.body() == null) return new Inputs(null, Map.of(), manifest.problems());

        if (!(GeneratorSupport.parseJson(manifest.body()) instanceof Map<?, ?> parsed)
                || !(parsed.get("version") instanceof String pinned)
                || !(parsed.get("languages") instanceof List<?> languages)) {
            // The plan reports what is wrong with it, beside every other problem.
            return new Inputs(manifest.body(), Map.of(), List.of());
        }
        Map<String, String> catalogs = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (Object language : languages) {
            // A language that is not a tag is never put into a URL. The plan reports it.
            if (!(language instanceof String tag) || !Plan.LANGUAGE.matcher(tag).matches()) continue;
            List<String[]> pinnedQuery = List.of(new String[] {"format", "resolved"}, new String[] {"version", pinned});
            Fetched catalog = get(transport, base, "/api/v1/read/translations/" + encode(tag), pinnedQuery, key);
            problems.addAll(catalog.problems());
            if (catalog.body() != null) catalogs.put(tag, catalog.body());
        }
        return new Inputs(manifest.body(), catalogs, problems);
    }

    /**
     * The live release's manifest version, for the {@code outdated} check.
     *
     * @param transport how to send the GET
     * @param key the integration key
     * @param baseUrl the platform's URL
     * @return the version, or the problems that prevented reading it
     */
    public static Map.Entry<String, List<String>> liveVersion(LocalazeTransport transport, String key, String baseUrl) {
        if (key == null || key.isEmpty()) return Map.entry("", List.of("No integration key: set LOCALAZE_KEY."));
        String refused = GeneratorSupport.baseUrlProblem(baseUrl);
        if (refused != null) return Map.entry("", List.of("--base-url: " + refused + "."));
        List<String[]> query = List.<String[]>of(new String[] {"strict", "false"});
        Fetched manifest = get(transport, GeneratorSupport.trimmedBaseUrl(baseUrl), "/api/v1/read/manifest", query, key);
        if (manifest.body() == null) return Map.entry("", manifest.problems());
        if (GeneratorSupport.parseJson(manifest.body()) instanceof Map<?, ?> parsed
                && parsed.get("version") instanceof String version) {
            return Map.entry(version, List.of());
        }
        return Map.entry("", List.of("The live manifest has no version."));
    }

    private record Fetched(String body, List<String> problems) {}

    private static Fetched get(LocalazeTransport transport, String base, String path, List<String[]> query, String key) {
        StringBuilder url = new StringBuilder(base).append(path);
        for (int i = 0; i < query.size(); i++) {
            url.append(i == 0 ? '?' : '&').append(query.get(i)[0]).append('=').append(encode(query.get(i)[1]));
        }
        LocalazeResponse response;
        try {
            response = transport.get(url.toString(), Map.of("X-Localaze-Key", key, "Accept", "application/json"));
        } catch (RuntimeException thrown) {
            response = LocalazeResponse.failed(String.valueOf(thrown.getMessage()));
        }
        if (response == null) response = LocalazeResponse.failed("the transport returned nothing");
        if (response.error() != null) {
            return new Fetched(null, List.of("Could not reach " + base + ": " + response.error()));
        }
        if (response.status() == 200 && response.body() != null) return new Fetched(response.body(), List.of());
        return new Fetched(null, problemsOf(path, response.status(), response.body()));
    }

    /** The server's RFC 9457 problem, read for its detail and any gaps. */
    private static List<String> problemsOf(String path, int status, String body) {
        Object parsed = body == null ? null : GeneratorSupport.parseJson(body);
        Map<?, ?> problem = parsed instanceof Map<?, ?> map ? map : Map.of();
        String detail = problem.get("detail") instanceof String d ? ": " + d : ".";
        String hint = status == 401 || status == 403 ? " Check the integration key." : "";
        List<String> problems = new ArrayList<>();
        problems.add(path + " returned " + status + detail + hint);
        if (problem.get("gaps") instanceof List<?> gaps) {
            for (Object gap : gaps) problems.add(String.valueOf(gap));
        }
        return problems;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    // ---- Writing ------------------------------------------------------------------------------------

    /**
     * Plans, then writes the source and one catalog per language. Every check,
     * and every path, is settled before the first byte is written, so a failed
     * run leaves the previous output as it was. A file whose content is
     * unchanged is not rewritten, so its timestamp does not trigger a rebuild.
     *
     * @param inputs the release
     * @param allowGaps whether a missing translation is a warning rather than a failure
     * @param packageName the package of the generated source
     * @param source the source file to write, normally {@code <root>/<package path>/Localaze.java}
     * @param assets the catalog directory, normally a resources root's {@code localaze/}
     * @return what was done
     */
    public static Result generate(Inputs inputs, boolean allowGaps, String packageName, Path source, Path assets) {
        if (!inputs.problems().isEmpty() || inputs.manifest() == null) {
            List<String> problems = inputs.problems().isEmpty() ? List.of("No manifest was read.") : inputs.problems();
            return new Result(null, problems, List.of(), List.of());
        }
        if (!isPackageName(packageName)) {
            return new Result(null, List.of("\"" + packageName + "\" is not a Java package name."), List.of(), List.of());
        }
        Plan.Result planned = Plan.plan(inputs.manifest(), inputs.catalogs(), allowGaps);
        if (planned.plan() == null) return new Result(null, planned.problems(), planned.warnings(), List.of());
        Plan.Generation plan = planned.plan();

        Map<Path, String> files = new LinkedHashMap<>();
        files.put(source, JavaEmitter.emit(plan, packageName));
        List<String> outside = new ArrayList<>();
        for (String language : plan.languages()) {
            Path file = catalogFile(assets, language);
            if (file == null) outside.add("The \"" + language + "\" catalog would be written outside " + assets + ".");
            else files.put(file, plan.catalogs().get(language));
        }
        if (!outside.isEmpty()) return new Result(null, outside, planned.warnings(), List.of());

        List<Path> written = new ArrayList<>();
        try {
            for (Map.Entry<Path, String> file : files.entrySet()) {
                write(file.getKey(), file.getValue());
                written.add(file.getKey());
            }
        } catch (IOException | RuntimeException failed) {
            return new Result(null, List.of("Could not write: " + failed.getMessage()), planned.warnings(), written);
        }
        return new Result(plan, List.of(), planned.warnings(), written);
    }

    /**
     * @param root a source root, such as a build's generated-sources directory
     * @param packageName the package
     * @return where {@code Localaze.java} goes under {@code root}
     */
    public static Path sourceFile(Path root, String packageName) {
        return root.resolve(packageName.replace('.', File.separatorChar)).resolve("Localaze.java");
    }

    /**
     * @param packageName the package of the generated source
     * @return the line a {@code META-INF/services} file lists, so a service finds the generated type
     */
    public static String registration(String packageName) {
        return packageName + ".Localaze$Registration\n";
    }

    /**
     * Where {@code language}'s catalog goes: directly inside {@code assets}, or
     * null when the resolved path would land anywhere else. The plan has already
     * refused any language that is not a plain tag; this is a second lock on the
     * same door.
     */
    static Path catalogFile(Path assets, String language) {
        try {
            File directory = assets.toFile().getCanonicalFile();
            File file = new File(directory, language + ".json").getCanonicalFile();
            return directory.equals(file.getParentFile()) ? file.toPath() : null;
        } catch (IOException unresolvable) {
            return null;
        }
    }

    /**
     * Writes {@code content} as UTF-8 unless the file already holds exactly that.
     *
     * @param file the file
     * @param content its content
     * @throws IOException when it cannot be written
     */
    public static void write(Path file, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), bytes)) return;
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.write(file, bytes);
    }
}
