package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeGenerated;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Finds the class the generator wrote, so a service never names it: through
 * the registration the build plugins list under {@code META-INF/services}, or
 * {@code localaze.generated-class} when there are several.
 */
final class GeneratedRelease {

    static final String PROPERTY = "localaze.generated-class";

    private GeneratedRelease() {}

    /** The registration found, or why there is none. */
    record Lookup(LocalazeGenerated<?> generated, String problem) {}

    static Lookup find(ClassLoader loader, String configured, List<String> packages) {
        List<LocalazeGenerated<?>> found = LocalazeGenerated.find(loader);
        if (configured != null && !configured.isBlank()) {
            String name = configured.trim();
            for (LocalazeGenerated<?> generated : found) {
                if (generated.type().getName().equals(name)) return new Lookup(generated, null);
            }
            LocalazeGenerated<?> loaded = load(loader, name + "$Registration");
            return loaded != null ? new Lookup(loaded, null)
                    : new Lookup(null, PROPERTY + " is " + name + ", which is not a class the Localaze generator wrote");
        }
        if (found.size() == 1) return new Lookup(found.get(0), null);
        if (found.isEmpty()) {
            return new Lookup(null, "No generated Localaze class is on the classpath. Generate one with the Localaze "
                    + "Maven or Gradle plugin, or name it with " + PROPERTY);
        }
        List<LocalazeGenerated<?>> own = found.stream()
                .filter(generated -> packages.stream().anyMatch(p -> generated.type().getName().startsWith(p + ".")))
                .toList();
        if (own.size() == 1) return new Lookup(own.get(0), null);
        String names = found.stream().map(generated -> generated.type().getName()).sorted().collect(Collectors.joining(", "));
        return new Lookup(null, "The classpath holds several generated Localaze classes (" + names
                + "). Name the one this service uses with " + PROPERTY);
    }

    static Lookup find(ClassLoader loader, String configured, BeanFactory beanFactory) {
        List<String> packages = beanFactory != null && AutoConfigurationPackages.has(beanFactory)
                ? AutoConfigurationPackages.get(beanFactory)
                : List.of();
        return find(loader, configured, packages);
    }

    /** A registration by class name, for an AOT-processed application, which does not look again. */
    static LocalazeGenerated<?> load(ClassLoader loader, String registration) {
        try {
            Class<?> type = Class.forName(registration, true, loader);
            if (!LocalazeGenerated.class.isAssignableFrom(type)) return null;
            return (LocalazeGenerated<?>) type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException notGenerated) {
            return null;
        }
    }

    /** Configures Localaze only when there is a generated class to configure it for. */
    static final class Found extends SpringBootCondition {

        private static final Log log = LogFactory.getLog(LocalazeAutoConfiguration.LOGGER);

        @Override
        public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Lookup lookup = find(context.getClassLoader(), context.getEnvironment().getProperty(PROPERTY),
                    context.getBeanFactory());
            if (lookup.generated() != null) {
                return ConditionOutcome.match("found " + lookup.generated().type().getName());
            }
            log.warn(lookup.problem() + ". Localaze is not configured.");
            return ConditionOutcome.noMatch(lookup.problem());
        }
    }
}
