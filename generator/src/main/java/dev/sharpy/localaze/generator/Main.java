package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.LocalazeTransport;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code java -jar localaze-java-generator.jar}: the typed source and catalogs
 * for one published release, with the options every Localaze generator takes.
 *
 * <p>Most services run the generator through the Maven or Gradle plugin
 * instead, which call {@link Generator} in process.
 */
public final class Main {

    private Main() {}

    static final int USAGE = 64;

    private static final String HELP = String.join("\n",
            "Generates typed Localaze translations for one published release.",
            "",
            "Usage:",
            "  LOCALAZE_KEY=<integration key> java -jar localaze-java-generator.jar --version <x.y.z> --package <name>",
            "  java -jar localaze-java-generator.jar --manifest <file> --catalogs <dir> --package <name>",
            "",
            "Options:",
            "  --key          Integration key. Carries the project and the environment.",
            "                 Prefer the LOCALAZE_KEY environment variable: an argument",
            "                 shows in the process list and the shell history. --key wins",
            "                 when both are set.",
            "  --version      Release to generate from. A build should pin it.",
            "                 Omitted means the environment's live release.",
            "  --base-url     Default https://localaze.com. Must be https, except for",
            "                 localhost, 127.0.0.1, ::1 and 10.0.2.2.",
            "  --package      Package of the generated file. Required.",
            "  --out          Generated file. Default src/main/java/<package>/Localaze.java",
            "  --assets       Catalog directory. Default src/main/resources/localaze,",
            "                 the classpath folder the runtime reads.",
            "  --allow-gaps   Generate even when a translation is missing.",
            "  --manifest     Read the manifest from a file instead of the server.",
            "  --catalogs     Read <language>.json catalogs from a directory.",
            "  --help         Show this text.",
            "");

    private static final Set<String> FLAGS = Set.of("allow-gaps", "help");
    private static final Set<String> VALUED =
            Set.of("key", "version", "base-url", "package", "out", "assets", "manifest", "catalogs");

    /**
     * Runs the generator and exits with its status.
     *
     * @param arguments the command line
     */
    public static void main(String[] arguments) {
        System.exit(run(Arrays.asList(arguments), System.getenv("LOCALAZE_KEY"), Generator.defaultTransport(),
                System.out, System.err));
    }

    /**
     * Runs the generator.
     *
     * @param arguments the command line
     * @param environmentKey the value of {@code LOCALAZE_KEY}, or null
     * @param transport how to reach the server
     * @param out where progress goes
     * @param err where problems go
     * @return the exit code: 0 on success, 1 when generation failed, 64 for a usage error
     */
    static int run(List<String> arguments, String environmentKey, LocalazeTransport transport, PrintStream out,
            PrintStream err) {
        Map<String, String> options;
        try {
            options = parse(arguments);
        } catch (IllegalArgumentException usage) {
            err.println("error: " + usage.getMessage());
            err.println();
            err.print(HELP);
            return USAGE;
        }
        if (options.containsKey("help")) {
            out.print(HELP);
            return 0;
        }

        boolean offline = options.get("manifest") != null || options.get("catalogs") != null;
        if (offline && (options.get("manifest") == null || options.get("catalogs") == null)) {
            err.println("error: --manifest and --catalogs go together.");
            return USAGE;
        }
        String key = Generator.resolveKey(options.get("key"), environmentKey);
        if (!offline && key == null) {
            err.println("error: LOCALAZE_KEY or --key is required, or --manifest with --catalogs.");
            return USAGE;
        }
        String packageName = options.get("package");
        if (!Generator.isPackageName(packageName)) {
            err.println("error: --package is required, as a Java package name.");
            return USAGE;
        }

        boolean allowGaps = options.containsKey("allow-gaps");
        String baseUrl = options.getOrDefault("base-url", Generator.DEFAULT_BASE_URL);
        Generator.Inputs inputs = offline
                ? Generator.read(Path.of(options.get("manifest")), Path.of(options.get("catalogs")))
                : Generator.fetch(transport, key, options.get("version"), baseUrl, allowGaps);

        Path source = options.get("out") != null
                ? Path.of(options.get("out"))
                : Generator.sourceFile(Path.of("src", "main", "java"), packageName);
        Path assets = Path.of(options.getOrDefault("assets", "src/main/resources/localaze"));
        Generator.Result result = Generator.generate(inputs, allowGaps, packageName, source, assets);
        for (String warning : result.warnings()) err.println("warning: " + warning);
        if (!result.succeeded()) {
            err.println("Generation failed:");
            for (String problem : result.problems()) err.println("  - " + problem);
            return 1;
        }
        Plan.Generation plan = result.plan();
        out.println("Generated " + source + " from " + plan.version() + " (" + plan.environment() + "): "
                + plan.keys().size() + " keys, " + plan.languages().size() + " languages. Catalogs in " + assets + "/.");
        return 0;
    }

    private static Map<String, String> parse(List<String> arguments) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            if (!argument.startsWith("--")) throw new IllegalArgumentException("Unexpected argument \"" + argument + "\".");
            int equals = argument.indexOf('=');
            String name = equals < 0 ? argument.substring(2) : argument.substring(2, equals);
            if (FLAGS.contains(name)) {
                options.put(name, null);
            } else if (VALUED.contains(name)) {
                if (equals >= 0) options.put(name, argument.substring(equals + 1));
                else if (index + 1 < arguments.size()) options.put(name, arguments.get(++index));
                else throw new IllegalArgumentException("--" + name + " needs a value.");
            } else {
                throw new IllegalArgumentException("Unknown option \"--" + name + "\".");
            }
        }
        return options;
    }
}
