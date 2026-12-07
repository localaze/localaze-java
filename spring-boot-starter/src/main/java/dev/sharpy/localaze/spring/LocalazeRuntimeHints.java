package dev.sharpy.localaze.spring;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;

/**
 * What a GraalVM native image needs kept: the bundled catalogs, which the
 * runtime reads from the classpath, and the generated registrations, which the
 * starter creates by name. A service that moves the catalogs with
 * {@code localaze.asset-path} registers that folder itself.
 */
public class LocalazeRuntimeHints implements RuntimeHintsRegistrar {

    static final String SERVICES = "META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated";

    /** For Spring. */
    public LocalazeRuntimeHints() {}

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerPattern("localaze/*.json");
        hints.resources().registerPattern(SERVICES);
        ClassLoader loader = classLoader != null ? classLoader : LocalazeRuntimeHints.class.getClassLoader();
        try {
            for (URL services : Collections.list(loader.getResources(SERVICES))) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(services.openStream(), StandardCharsets.UTF_8))) {
                    reader.lines().map(line -> line.replaceAll("#.*", "").trim()).filter(line -> !line.isEmpty())
                            .forEach(name -> hints.reflection().registerType(TypeReference.of(name),
                                    MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS));
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            // Hints are a build-time aid; an unreadable entry leaves the registration to the runtime's own lookup.
        }
    }
}
