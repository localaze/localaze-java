package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeRuntime;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * The health indicator on Spring Boot 4. Always UP: an outage of the
 * translation service means stale text, never an unhealthy instance. It is in
 * neither the liveness nor the readiness group. Boot 3 keeps the health types
 * elsewhere, and has its own copy of this class.
 */
@AutoConfiguration(after = LocalazeAutoConfiguration.class)
@ConditionalOnClass(name = "org.springframework.boot.health.contributor.HealthIndicator")
@ConditionalOnBean(LocalazeRuntime.class)
@ConditionalOnProperty(prefix = "management.health.localaze", name = "enabled", matchIfMissing = true)
public class LocalazeBoot4HealthAutoConfiguration {

    /** For Spring. */
    public LocalazeBoot4HealthAutoConfiguration() {}

    /**
     * @param runtime the runtime
     * @return UP, with the versions and the last refresh outcome
     */
    @Bean
    @ConditionalOnMissingBean(name = "localazeHealthIndicator")
    public HealthIndicator localazeHealthIndicator(LocalazeRuntime runtime) {
        return () -> {
            try {
                return Health.up().withDetails(StatusDetails.health(runtime)).build();
            } catch (RuntimeException unexpected) {
                return Health.up().withDetail("error", unexpected.getClass().getSimpleName()).build();
            }
        };
    }
}
