package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.GeneratorSupport;
import dev.sharpy.localaze.server.LocalazeTransport;
import dev.sharpy.localaze.server.LocalazeVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The three actions of the Maven and Gradle plugins, so both behave alike:
 * {@link #pull pull} a release into the project, {@link #generate generate}
 * from it on every build, and check whether it is {@link #outdated outdated}.
 *
 * <p>A saved release is a directory holding {@code manifest.json} and
 * {@code catalogs/<language>.json}, exactly as the read API served them, which
 * are the generator's offline inputs. Saving it in the project is what lets CI
 * build with no key and no network.
 *
 * <p>Nothing here logs; every action returns a {@link Report} the plugin prints
 * through its build tool's logger.
 */
public final class BuildActions {

    private BuildActions() {}

    /** This generator's version, which generated code is promised to work with the runtime of. */
    public static final String VERSION = version();

    /** Where a saved release lives unless a build says otherwise, relative to the project. */
    public static final String RELEASE_DIRECTORY = "src/main/localaze";

    /** How many changes {@code pull} names before counting the rest. */
    static final int CHANGES_SHOWN = 25;

    /**
     * What an action did, for the plugin to log.
     *
     * @param failed whether the build should fail
     * @param info progress, for the normal log
     * @param warnings what the build should see but not fail for
     * @param problems why it failed; empty when it did not
     */
    public record Report(boolean failed, List<String> info, List<String> warnings, List<String> problems) {

        /** Copies, so the record cannot change under a caller. */
        public Report {
            info = List.copyOf(info);
            warnings = List.copyOf(warnings);
            problems = List.copyOf(problems);
        }

        static Report failure(List<String> problems, List<String> warnings) {
            return new Report(true, List.of(), warnings, problems);
        }
    }

    private static String version() {
        try (InputStream in = BuildActions.class.getResourceAsStream("version.properties")) {
            Properties properties = new Properties();
            if (in != null) properties.load(in);
            return properties.getProperty("version", "unknown");
        } catch (IOException | RuntimeException unreadable) {
            return "unknown";
        }
    }

    // ---- Configuration ------------------------------------------------------------------------------

    /**
     * The package generated code goes in when a build names none: the
     * project's group plus {@code .localaze}, with every character a package
     * cannot hold removed.
     *
     * @param group the Maven groupId or Gradle group
     * @return the package, or null when none can be derived and the build must name one
     */
    public static String defaultPackage(String group) {
        if (group == null) return null;
        List<String> segments = new ArrayList<>();
        for (String raw : group.split("\\.")) {
            String segment = raw.replaceAll("[^A-Za-z0-9_]", "");
            if (segment.isEmpty()) continue;
            if (Character.isDigit(segment.charAt(0))) segment = "_" + segment;
            if (JavaEmitter.RESERVED_WORDS.contains(segment)) segment = segment + "_";
            segments.add(segment);
        }
        if (segments.isEmpty()) return null;
        segments.add("localaze");
        String name = String.join(".", segments);
        return Generator.isPackageName(name) ? name : null;
    }

    /** @return the message for a build that names no package and has no group to derive one from */
    public static String noPackage() {
        return "No package for the generated code: the project has no group to derive one from. "
                + "Set packageName, for example com.example.i18n.";
    }

    /**
     * A warning when the runtime a project depends on is not this generator's
     * version: generated code is promised to work only with the runtime of its
     * own version.
     *
     * @param runtimeVersion the {@code com.localaze:localaze-java} version on the project's classpath, or null
     * @return the warning, or null when there is nothing to say
     */
    public static String runtimeMismatch(String runtimeVersion) {
        if (runtimeVersion == null || runtimeVersion.equals(VERSION)) return null;
        return "The Localaze plugin is " + VERSION + " but the project depends on the runtime "
                + runtimeVersion + ". Generated code is only promised to work with the runtime of its own version; "
                + "use the same version for both.";
    }

    // ---- Pull ---------------------------------------------------------------------------------------

    /**
     * Fetches a release, checks that it generates, saves it into the project,
     * and names what changed against the release saved before.
     *
     * @param transport how to reach the server
     * @param key the integration key; it is never written anywhere
     * @param version the release, or null for the environment's live release
     * @param baseUrl the platform's URL
     * @param allowGaps whether a missing translation is a warning rather than a failure
     * @param release the saved-release directory
     * @return what was done
     */
    public static Report pull(LocalazeTransport transport, String key, String version, String baseUrl,
            boolean allowGaps, Path release) {
        if (key == null) {
            return Report.failure(List.of("No integration key: set the LOCALAZE_KEY environment variable."), List.of());
        }
        Generator.Inputs inputs = Generator.fetch(transport, key, version, baseUrl, allowGaps);
        if (!inputs.problems().isEmpty() || inputs.manifest() == null) {
            return Report.failure(inputs.problems().isEmpty() ? List.of("No manifest was read.") : inputs.problems(), List.of());
        }
        // A release that would not generate is not saved: the next build would only fail on it.
        Plan.Result planned = Plan.plan(inputs.manifest(), inputs.catalogs(), allowGaps);
        if (planned.plan() == null) return Report.failure(planned.problems(), planned.warnings());
        Plan.Generation plan = planned.plan();

        List<String> info = new ArrayList<>();
        Path manifestFile = release.resolve("manifest.json");
        if (Files.isRegularFile(manifestFile)) {
            Generator.Inputs saved = Generator.read(manifestFile, release.resolve("catalogs"));
            if (saved.manifest() != null) {
                String before = GeneratorSupport.parseJson(saved.manifest()) instanceof Map<?, ?> m
                        && m.get("version") instanceof String v ? v : "unknown";
                info.add(Changes.between(saved.manifest(), saved.catalogs(), inputs.manifest(), inputs.catalogs())
                        .summary(before, plan.version(), CHANGES_SHOWN));
            }
        } else {
            info.add("First pull: " + plan.version() + " (" + plan.environment() + "), " + plan.keys().size()
                    + " keys in " + String.join(", ", plan.languages()) + ".");
        }

        try {
            Path catalogs = release.resolve("catalogs");
            Set<Path> kept = new HashSet<>();
            for (String language : plan.languages()) {
                Path file = Generator.catalogFile(catalogs, language);
                if (file == null) return Report.failure(List.of("The \"" + language + "\" catalog would be written outside "
                        + catalogs + "."), planned.warnings());
                Generator.write(file, plan.catalogs().get(language));
                kept.add(file);
            }
            Generator.write(manifestFile, inputs.manifest());
            prune(catalogs, kept);
        } catch (IOException | RuntimeException failed) {
            return Report.failure(List.of("Could not save the release: " + failed.getMessage()), planned.warnings());
        }
        info.add("Saved " + plan.version() + " to " + release + ". Commit it: builds generate from it offline.");
        return new Report(false, info, planned.warnings(), List.of());
    }

    /** Removes the catalogs of languages the release no longer has. */
    private static void prune(Path catalogs, Set<Path> kept) throws IOException {
        if (!Files.isDirectory(catalogs)) return;
        try (Stream<Path> files = Files.list(catalogs)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".json") || !Plan.LANGUAGE.matcher(name.substring(0, name.length() - 5)).matches()) continue;
                if (!kept.contains(file.toFile().getCanonicalFile().toPath())) Files.delete(file);
            }
        }
    }

    // ---- Generate -----------------------------------------------------------------------------------

    /**
     * Generates from the saved release, or, when there is none and a version
     * is pinned, from the server. Writes {@code Localaze.java} under
     * {@code sources}, the catalogs under {@code resources/localaze/} and the
     * registration under {@code resources/META-INF/services/}, and removes
     * what an earlier run wrote that this one did not, such as the file of a
     * package since renamed.
     *
     * @param release the saved-release directory
     * @param packageName the package of the generated source
     * @param allowGaps whether a missing translation is a warning rather than a failure
     * @param sources the generated-sources root the build compiles
     * @param resources the generated-resources root the build packages
     * @param online how to fetch when nothing is saved, or null to never go online
     * @return what was done
     */
    public static Report generate(Path release, String packageName, boolean allowGaps, Path sources, Path resources,
            Online online) {
        List<String> warnings = new ArrayList<>();
        Generator.Inputs inputs;
        Path manifest = release.resolve("manifest.json");
        if (Files.isRegularFile(manifest)) {
            inputs = Generator.read(manifest, release.resolve("catalogs"));
        } else if (online != null && online.version() != null && !online.version().isEmpty() && online.key() != null) {
            warnings.add("No saved release at " + release + ": generating online from " + online.version()
                    + ". This build now needs the network and LOCALAZE_KEY. Run pull and commit the release to build offline.");
            inputs = Generator.fetch(online.transport(), online.key(), online.version(), online.baseUrl(), allowGaps);
        } else {
            return Report.failure(List.of("No saved release at " + release + ". Run the Localaze pull "
                    + "(mvn localaze:pull, or gradle localazePull) with LOCALAZE_KEY set and commit what it saves, "
                    + "or set version and LOCALAZE_KEY to generate online."), warnings);
        }

        Path source = Generator.sourceFile(sources, packageName);
        Path catalogs = resources.resolve("localaze");
        Generator.Result result = Generator.generate(inputs, allowGaps, packageName, source, catalogs);
        warnings.addAll(result.warnings());
        if (!result.succeeded()) return Report.failure(result.problems(), warnings);

        Path services = resources.resolve(Generator.SERVICES_ENTRY);
        try {
            Generator.write(services, Generator.registration(packageName));
            Set<Path> written = new HashSet<>();
            for (Path file : result.written()) written.add(file.toFile().getCanonicalFile().toPath());
            removeStale(sources, written, "Localaze.java");
            prune(catalogs, written);
        } catch (IOException | RuntimeException failed) {
            return Report.failure(List.of("Could not write: " + failed.getMessage()), warnings);
        }
        Plan.Generation plan = result.plan();
        List<String> info = List.of("Generated " + packageName + ".Localaze from " + plan.version() + " ("
                + plan.environment() + "): " + plan.keys().size() + " keys, " + plan.languages().size() + " languages.");
        return new Report(false, info, warnings, List.of());
    }

    /**
     * How {@link #generate} fetches when nothing is saved.
     *
     * @param transport how to reach the server
     * @param key the integration key, or null
     * @param version the pinned release, or null
     * @param baseUrl the platform's URL
     */
    public record Online(LocalazeTransport transport, String key, String version, String baseUrl) {}

    /** Removes every file called {@code name} under {@code root} that this run did not write. */
    private static void removeStale(Path root, Set<Path> written, String name) throws IOException {
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.getFileName().toString().equals(name)).toList()) {
                if (!written.contains(file.toFile().getCanonicalFile().toPath())) Files.delete(file);
            }
        }
    }

    // ---- Outdated -----------------------------------------------------------------------------------

    /**
     * Compares the saved release with the environment's live one.
     *
     * @param transport how to reach the server
     * @param key the integration key
     * @param baseUrl the platform's URL
     * @param release the saved-release directory
     * @param failIfOutdated whether a newer live release fails the build, for a CI gate
     * @return what was found
     */
    public static Report outdated(LocalazeTransport transport, String key, String baseUrl, Path release,
            boolean failIfOutdated) {
        Path manifest = release.resolve("manifest.json");
        String saved = null;
        try {
            if (Files.isRegularFile(manifest)
                    && GeneratorSupport.parseJson(Files.readString(manifest, StandardCharsets.UTF_8)) instanceof Map<?, ?> m
                    && m.get("version") instanceof String v) {
                saved = v;
            }
        } catch (IOException | RuntimeException unreadable) {
            saved = null;
        }
        if (saved == null) return Report.failure(List.of("No saved release at " + release + " to compare."), List.of());
        if (key == null) {
            return Report.failure(List.of("No integration key: set the LOCALAZE_KEY environment variable."), List.of());
        }

        Map.Entry<String, List<String>> live = Generator.liveVersion(transport, key, baseUrl);
        if (!live.getValue().isEmpty()) return Report.failure(live.getValue(), List.of());
        LocalazeVersion savedVersion = LocalazeVersion.parse(saved);
        LocalazeVersion liveVersion = LocalazeVersion.parse(live.getKey());
        if (savedVersion == null || liveVersion == null) {
            return Report.failure(List.of("Cannot compare " + saved + " with " + live.getKey() + "."), List.of());
        }

        int order = liveVersion.compareTo(savedVersion);
        if (order == 0) return new Report(false, List.of("Up to date: the saved release is the live " + saved + "."), List.of(), List.of());
        if (order < 0) {
            return new Report(false, List.of("The saved release " + saved + " is ahead of the live " + live.getKey()
                    + ": the environment was rolled back. Services keep " + saved + " until it is live again."), List.of(), List.of());
        }
        String message;
        if (liveVersion.major() > savedVersion.major()) {
            message = String.format(Locale.ROOT, "The live release %s is a newer major than the saved %s. A service built "
                    + "from %d.x refuses every %d.x update, including later wording fixes, until it is pulled and rebuilt.",
                    live.getKey(), saved, savedVersion.major(), liveVersion.major());
        } else {
            message = "The live release " + live.getKey() + " is newer than the saved " + saved
                    + ". Running services take it without a rebuild under the default policy; pull it to bundle it.";
        }
        return failIfOutdated
                ? Report.failure(List.of(message), List.of())
                : new Report(false, List.of(), List.of(message), List.of());
    }
}
