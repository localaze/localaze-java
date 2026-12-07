package dev.sharpy.localaze.spring;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

/**
 * Turns refresh off under Spring's test support, so a test suite never calls
 * Localaze. A test that wants it sets {@code localaze.refresh=true} in
 * {@code @SpringBootTest(properties = ...)} or {@code @TestPropertySource}.
 * Registered in {@code META-INF/spring.factories}, which only Spring's test
 * support reads.
 */
public final class LocalazeTestSupport implements ContextCustomizerFactory {

    /** For Spring's test support. */
    public LocalazeTestSupport() {}

    @Override
    public ContextCustomizer createContextCustomizer(Class<?> testClass,
            List<ContextConfigurationAttributes> configAttributes) {
        return RefreshOff.INSTANCE;
    }

    /** One instance, so it never splits Spring's context cache. */
    enum RefreshOff implements ContextCustomizer {
        INSTANCE;

        private static final Pattern ASKED = Pattern.compile("\\s*localaze\\.refresh\\s*[=:].*");

        @Override
        public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration merged) {
            for (String property : merged.getPropertySourceProperties()) {
                if (ASKED.matcher(property).matches()) return;
            }
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("localazeTestSupport", Map.of("localaze.refresh", "false")));
        }
    }
}
