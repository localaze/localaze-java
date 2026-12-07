package com.example.app;

import dev.sharpy.localaze.server.LocalazeRuntime;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;

/** A real application on a real port, as a service runs it. */
final class Running implements AutoCloseable {

    static final List<String> DEFAULTS = List.of(
            "server.port=0",
            "spring.main.banner-mode=off",
            "management.endpoints.web.exposure.include=health,info,metrics",
            "management.endpoint.health.show-details=always",
            "management.endpoint.health.show-components=always",
            "management.endpoint.health.probes.enabled=true",
            "localaze.refresh-interval=1h",
            "localaze.timeout=1s");

    final ConfigurableApplicationContext context;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private Running(ConfigurableApplicationContext context) {
        this.context = context;
    }

    static Running start(List<Class<?>> sources, List<ApplicationListener<?>> listeners, String... properties) {
        List<String> all = new ArrayList<>(DEFAULTS);
        all.addAll(List.of(properties));
        return new Running(new SpringApplicationBuilder(sources.toArray(Class<?>[]::new))
                .listeners(listeners.toArray(ApplicationListener<?>[]::new))
                .properties(all.toArray(String[]::new))
                .run());
    }

    static Running start(String... properties) {
        return start(List.of(SampleApp.class), List.of(), properties);
    }

    LocalazeRuntime runtime() {
        return context.getBean(LocalazeRuntime.class);
    }

    HttpResponse<String> call(String path, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + context.getEnvironment().getProperty("local.server.port") + path))
                .timeout(Duration.ofSeconds(10));
        for (int i = 0; i < headers.length; i += 2) request.header(headers[i], headers[i + 1]);
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** The body of a request that must succeed. */
    String get(String path, String... headers) {
        HttpResponse<String> response = call(path, headers);
        if (response.statusCode() != 200) {
            throw new AssertionError(path + " returned " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }

    @Override
    public void close() {
        context.close();
    }
}
