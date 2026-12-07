package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeConfig;
import dev.sharpy.localaze.server.LocalazeDiagnostic;
import dev.sharpy.localaze.server.LocalazeFetchStatus;
import dev.sharpy.localaze.server.LocalazeGenerated;
import dev.sharpy.localaze.server.LocalazeLocaleContext;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.server.LocalazeUpdatePolicy;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportRuntimeHints;

/**
 * The runtime and the generated type, from {@code localaze.*}. Nothing here
 * contacts the network: refresh starts once the application is ready.
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "localaze", name = "enabled", matchIfMissing = true)
@Conditional(GeneratedRelease.Found.class)
@EnableConfigurationProperties(LocalazeProperties.class)
@Import(LocalazeGeneratedBeans.Registrar.class)
@ImportRuntimeHints(LocalazeRuntimeHints.class)
public class LocalazeAutoConfiguration {

    /** The one logger every diagnostic goes to. */
    public static final String LOGGER = "localaze";

    /** A repeated failure is logged again after this long, so a log still shows it is ongoing. */
    static final Duration QUIET = Duration.ofHours(1);

    /** For Spring. */
    public LocalazeAutoConfiguration() {}

    /**
     * Each distinct diagnostic once an hour, as a warning on the {@value #LOGGER} logger.
     *
     * @return the diagnostic sink
     */
    @Bean
    @ConditionalOnMissingBean
    public LocalazeDiagnostic localazeDiagnostic() {
        Log log = LogFactory.getLog(LOGGER);
        return LocalazeDiagnostic.throttled((message, error) -> log.warn(error == null ? message : message + ": " + error),
                QUIET);
    }

    /**
     * @param localazeGenerated the generated class's registration
     * @param properties {@code localaze.*}
     * @param diagnostic where failures are reported
     * @param localeContext how the current request is found, in a web application
     * @param listeners told every refresh outcome
     * @param customizers the service's changes to the configuration
     * @return the runtime, rendering the bundled text until an update is taken
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public LocalazeRuntime localazeRuntime(LocalazeGenerated<?> localazeGenerated, LocalazeProperties properties,
            LocalazeDiagnostic diagnostic, ObjectProvider<LocalazeLocaleContext> localeContext,
            ObjectProvider<RefreshListener> listeners, ObjectProvider<LocalazeConfigCustomizer> customizers) {
        LocalazeConfig.Builder config = configure(properties, diagnostic);
        localeContext.ifAvailable(config::localeContext);
        List<RefreshListener> told = listeners.orderedStream().toList();
        Consumer<LocalazeFetchStatus> counted = told.isEmpty() ? null
                : status -> told.forEach(listener -> listener.accept(status));
        config.onRefresh(counted);
        customizers.orderedStream().forEach(customizer -> customizer.customize(config));
        // A customizer's listeners are called besides the starter's, never instead of them:
        // replacing these would silently stop the localaze logger and the refresh metric.
        LocalazeConfig customized = config.build();
        if (customized.onDiagnostic() != diagnostic) config.onDiagnostic(both(diagnostic, customized.onDiagnostic()));
        if (customized.onRefresh() != counted) config.onRefresh(both(counted, customized.onRefresh()));
        return LocalazeRuntime.create(localazeGenerated.release(), config.build());
    }

    private static LocalazeDiagnostic both(LocalazeDiagnostic first, LocalazeDiagnostic second) {
        if (second == null) return first;
        return (message, error) -> {
            first.report(message, error);
            second.report(message, error);
        };
    }

    private static Consumer<LocalazeFetchStatus> both(Consumer<LocalazeFetchStatus> first,
            Consumer<LocalazeFetchStatus> second) {
        if (first == null || second == null) return first == null ? second : first;
        return first.andThen(second);
    }

    static LocalazeConfig.Builder configure(LocalazeProperties properties, LocalazeDiagnostic diagnostic) {
        LocalazeConfig.Builder config = LocalazeConfig.builder(properties.getApiKey())
                .onDiagnostic(diagnostic)
                .refresh(properties.isRefresh())
                .refreshInterval(properties.getRefreshInterval())
                .timeout(properties.getTimeout())
                .applyImmediately(properties.isApplyImmediately())
                .pinnedVersion(blankToNull(properties.getPinnedVersion()))
                .aliases(properties.getAliases())
                .defaultLocale(blankToNull(properties.getDefaultLocale()));
        if (properties.getBaseUrl() != null) config.baseUrl(properties.getBaseUrl());
        if (properties.getAssetPath() != null) config.assetPath(properties.getAssetPath());
        if (blankToNull(properties.getCacheDirectory()) != null) config.cacheDirectory(Path.of(properties.getCacheDirectory()));
        LocalazeUpdatePolicy policy = LocalazeUpdatePolicy.named(properties.getPolicy());
        if (policy != null) {
            config.policy(policy);
        } else {
            diagnostic.report("localaze.policy is \"" + properties.getPolicy()
                    + "\", which is not minor-and-patch, patch-only or none; using minor-and-patch", null);
        }
        return config;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Bean
    RefreshStart localazeRefreshStart(LocalazeRuntime runtime, LocalazeDiagnostic diagnostic) {
        return new RefreshStart(runtime, diagnostic);
    }

    /** Starts refresh once the application is ready, so nothing reaches the network during start-up. */
    static final class RefreshStart implements ApplicationListener<ApplicationReadyEvent> {

        private final LocalazeRuntime runtime;
        private final LocalazeDiagnostic diagnostic;

        RefreshStart(LocalazeRuntime runtime, LocalazeDiagnostic diagnostic) {
            this.runtime = runtime;
            this.diagnostic = diagnostic;
        }

        @Override
        public void onApplicationEvent(ApplicationReadyEvent event) {
            LocalazeConfig config = runtime.config();
            if (!config.refresh()) return;
            if (config.apiKey().isBlank()) {
                diagnostic.report("localaze.api-key is not set, so refresh is off and the service renders the text it "
                        + "was built with", null);
                return;
            }
            runtime.start();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.boot.actuate.info.InfoContributor")
    static class Info {

        /** The version built from, the version serving and the latest version seen. */
        @Bean
        @ConditionalOnMissingBean(name = "localazeInfoContributor")
        InfoContributor localazeInfoContributor(LocalazeRuntime runtime) {
            return builder -> {
                try {
                    builder.withDetail("localaze", StatusDetails.info(runtime));
                } catch (RuntimeException unexpected) {
                    builder.withDetail("localaze", unexpected.getClass().getSimpleName());
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    static class Metrics {

        @Bean
        RefreshMetrics localazeRefreshMetrics() {
            return new RefreshMetrics();
        }
    }
}
