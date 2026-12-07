package com.example.app;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sharpy.localaze.spring.LocalazeAutoConfiguration;
import dev.sharpy.localaze.spring.LocalazeRuntimeHints;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.aot.generate.DefaultGenerationContext;
import org.springframework.aot.generate.GeneratedFiles;
import org.springframework.aot.generate.InMemoryGeneratedFiles;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.TypeReference;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.aot.ApplicationContextAotGenerator;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.InputStreamSource;
import org.springframework.javapoet.ClassName;

/** LZ-116: what ships besides behaviour: the IDE's metadata and what a native image needs. */
class PackagingTest {

    static final String REGISTRATION = "com.example.app.localaze.Localaze$Registration";

    @Test
    void everyPropertyIsDescribedForTheIde() throws IOException {
        String metadata;
        try (InputStream in = LocalazeAutoConfiguration.class.getClassLoader()
                .getResourceAsStream("META-INF/spring-configuration-metadata.json")) {
            assertNotNull(in, "the starter ships configuration metadata");
            metadata = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String property : new String[] {"localaze.api-key", "localaze.policy", "localaze.aliases",
                "localaze.request.query-parameter", "localaze.request.content-language", "management.health.localaze.enabled"}) {
            assertTrue(metadata.contains("\"name\": \"" + property + "\""), property + " is described");
        }
        assertTrue(metadata.contains("\"value\": \"patch-only\""), "the policy's values are offered");
    }

    @Test
    void aNativeImageKeepsTheCatalogsAndTheRegistration() {
        RuntimeHints hints = new RuntimeHints();
        new LocalazeRuntimeHints().registerHints(hints, getClass().getClassLoader());
        assertTrue(RuntimeHintsPredicates.resource().forResource("localaze/az.json").test(hints));
        assertTrue(RuntimeHintsPredicates.resource()
                .forResource("META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated").test(hints));
        assertTrue(RuntimeHintsPredicates.reflection().onType(TypeReference.of(REGISTRATION)).test(hints));
    }

    @Test
    void aheadOfTimeProcessingWritesEveryBeanAsCode() {
        GenericApplicationContext context = new GenericApplicationContext();
        AnnotationConfigUtils.registerAnnotationConfigProcessors(context);
        context.registerBean(LocalazeAutoConfiguration.class);
        InMemoryGeneratedFiles files = new InMemoryGeneratedFiles();
        DefaultGenerationContext generation = generationContext(files);

        new ApplicationContextAotGenerator().processAheadOfTime(context, generation);
        generation.writeGeneratedContent();

        String code = files.getGeneratedFiles(GeneratedFiles.Kind.SOURCE).values().stream()
                .map(PackagingTest::read).collect(Collectors.joining("\n"));
        assertTrue(code.contains("LocalazeGeneratedBeans.messages("), "the generated type is made in code");
        assertTrue(code.contains(REGISTRATION.replace('$', '.')) || code.contains(REGISTRATION), code);
        assertTrue(RuntimeHintsPredicates.resource().forResource("localaze/ru.json").test(generation.getRuntimeHints()));
    }

    /** Spring 6 calls the name generator ClassNameGenerator, and Spring 7 NameGenerator. */
    private static DefaultGenerationContext generationContext(GeneratedFiles files) {
        for (String name : new String[] {"org.springframework.aot.generate.NameGenerator",
                "org.springframework.aot.generate.ClassNameGenerator"}) {
            try {
                Class<?> type = Class.forName(name);
                Object names = type.getConstructor(ClassName.class).newInstance(ClassName.get("com.example.app", "SampleAot"));
                return DefaultGenerationContext.class.getConstructor(type, GeneratedFiles.class).newInstance(names, files);
            } catch (ClassNotFoundException otherLine) {
                // The other Spring line's name.
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("no name generator");
    }

    private static String read(InputStreamSource source) {
        try (InputStream in = source.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
