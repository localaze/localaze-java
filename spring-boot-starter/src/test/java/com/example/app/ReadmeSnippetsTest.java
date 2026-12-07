package com.example.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.app.localaze.Localaze;
import dev.sharpy.localaze.server.LocalazeFetchOutcome;
import dev.sharpy.localaze.spring.LocalazeConfigCustomizer;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Runs the code the README quotes, so what it says is what happens. */
@ExtendWith(OutputCaptureExtension.class)
class ReadmeSnippetsTest {

    static final String KEY = "lz-secret-key-7f3a9";

    @Test
    void typedAccessorsRenderEveryPluralForm() {
        try (Running app = Running.start()) {
            assertEquals(List.of("Выход", "Добро пожаловать, Аян", "У вас 1 сообщение", "У вас 11 сообщений"),
                    ReadmeSnippets.why(app.context.getBean(Localaze.class)));
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Raised {
        final List<String> messages = new CopyOnWriteArrayList<>();

        @Bean
        ReadmeSnippets.Alerts alerts() {
            return messages::add;
        }
    }

    @Test
    void aCustomizersListenerIsCalledBesidesTheMetricAndTheLogger(CapturedOutput output) {
        try (Stub stub = new Stub().release("1.0.2", Stub.fixture("updates/retyped-1.0.2-ru.json"));
                Running app = Running.start(List.of(SampleApp.class, ReadmeSnippets.Customizer.class, Raised.class),
                        List.of(), "localaze.api-key=" + KEY, "localaze.base-url=" + stub.url())) {
            assertEquals(LocalazeFetchOutcome.REFUSED_BY_SIGNATURE, app.runtime().refreshNow().outcome());

            List<String> raised = app.context.getBean(Raised.class).messages;
            assertEquals(1, raised.size(), raised.toString());
            assertTrue(raised.get(0).startsWith("Localaze 1.0.2 does not fit this build: "), raised.get(0));
            assertEquals(1.0, app.context.getBean(MeterRegistry.class).get("localaze.refresh")
                    .tag("outcome", "refused_by_signature").counter().count(), "the metric still counts");
            assertTrue(output.getAll().lines().anyMatch(line -> line.contains(" localaze ") && line.contains("1.0.2")),
                    "the localaze logger still logs");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TellsToo {
        final List<String> told = new CopyOnWriteArrayList<>();

        @Bean
        LocalazeConfigCustomizer alsoTell() {
            return config -> config.onDiagnostic((message, error) -> told.add(message + " " + error));
        }
    }

    @Test
    void aCustomizersDiagnosticIsCalledBesidesTheLogger(CapturedOutput output) {
        try (Stub stub = new Stub();
                Running app = Running.start(List.of(SampleApp.class, TellsToo.class), List.of(),
                        "localaze.api-key=" + KEY, "localaze.base-url=" + stub.url())) {
            stub.mode = Stub.Mode.UNAUTHORIZED;
            assertEquals(LocalazeFetchOutcome.FAILED, app.runtime().refreshNow().outcome());

            List<String> told = app.context.getBean(TellsToo.class).told;
            assertTrue(told.stream().anyMatch(line -> line.contains("401")), told.toString());
            assertTrue(output.getAll().lines().anyMatch(line -> line.contains(" localaze ") && line.contains("401")),
                    "the localaze logger was told too");
        }
    }

    @Test
    void withoutSpringTheRuntimeRendersTheBundledText() {
        try (Stub stub = new Stub()) {
            assertEquals("Cixis", ReadmeSnippets.withoutSpring(KEY, stub.url()));
        }
    }
}
