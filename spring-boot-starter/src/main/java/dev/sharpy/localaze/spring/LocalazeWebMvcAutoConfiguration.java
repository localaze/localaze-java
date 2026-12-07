package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeDiagnostic;
import dev.sharpy.localaze.server.LocalazeRuntime;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.web.servlet.DispatcherServlet;

/**
 * One language per request in a Spring MVC application, shared with Spring.
 * Runs before Spring Boot's MVC configuration, so its locale resolver takes
 * the place of Boot's default; a resolver the service declares, or
 * {@code spring.web.locale}, stays in place and becomes one of the sources.
 */
@AutoConfiguration(after = LocalazeAutoConfiguration.class, beforeName = {
        "org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration",
        "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {"org.springframework.web.servlet.DispatcherServlet", "jakarta.servlet.http.HttpServletRequest"})
@ConditionalOnBean({LocalazeRuntime.class, LocalazeProperties.class, LocalazeDiagnostic.class})
public class LocalazeWebMvcAutoConfiguration {

    /** For Spring. */
    public LocalazeWebMvcAutoConfiguration() {}

    @Bean
    RequestLanguage localazeRequestLanguage(ObjectProvider<LocalazeRuntime> runtime,
            ObjectProvider<LocalazeLocaleSource> sources, BeanFactory beanFactory, LocalazeProperties properties,
            LocalazeDiagnostic diagnostic) {
        return new RequestLanguage(runtime, sources, beanFactory, properties.getRequest(), diagnostic);
    }

    @Bean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
    @ConditionalOnMissingBean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
    @Conditional(NoSpringLocale.class)
    LocalazeLocaleResolver localeResolver(RequestLanguage localazeRequestLanguage) {
        return new LocalazeLocaleResolver(localazeRequestLanguage);
    }

    /** A service that configured Spring's own locale keeps it. */
    static final class NoSpringLocale extends SpringBootCondition {

        @Override
        public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
            for (String property : new String[] {"spring.web.locale", "spring.web.locale-resolver"}) {
                if (context.getEnvironment().containsProperty(property)) {
                    return ConditionOutcome.noMatch(property + " is set, so the service's own locale resolver stays");
                }
            }
            return ConditionOutcome.match("Spring's locale is not configured");
        }
    }
}
