package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeGenerated;
import dev.sharpy.localaze.server.LocalazeRuntime;
import org.springframework.beans.factory.BeanClassLoaderAware;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.ResolvableType;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.ClassUtils;

/**
 * The beans for the generated class, whose type the starter learns only at
 * start-up. They are made by these static methods, named in the bean
 * definitions, so ahead-of-time processing for a native image can write them
 * as code. Not for services to call.
 */
public final class LocalazeGeneratedBeans {

    private LocalazeGeneratedBeans() {}

    /**
     * @param registration the generated registration's class name
     * @return the registration
     */
    public static LocalazeGenerated<?> registration(String registration) {
        LocalazeGenerated<?> generated = GeneratedRelease.load(ClassUtils.getDefaultClassLoader(), registration);
        if (generated == null) {
            throw new IllegalStateException(registration + " was found when the application was built but is not on "
                    + "its classpath now. Rebuild it.");
        }
        return generated;
    }

    /**
     * @param registration the generated registration's class name
     * @param runtime the runtime
     * @return the generated type, rendering through {@code runtime}
     */
    public static Object messages(String registration, LocalazeRuntime runtime) {
        return wrap(registration(registration), runtime);
    }

    private static <T> T wrap(LocalazeGenerated<T> generated, LocalazeRuntime runtime) {
        return generated.wrap(runtime);
    }

    /** Registers the registration, and the generated type under its own class, so it injects by type. */
    static final class Registrar implements ImportBeanDefinitionRegistrar, EnvironmentAware, BeanClassLoaderAware,
            BeanFactoryAware {

        static final String REGISTRATION = "localazeGenerated";

        private Environment environment;
        private ClassLoader classLoader;
        private BeanFactory beanFactory;

        @Override
        public void setEnvironment(Environment environment) {
            this.environment = environment;
        }

        @Override
        public void setBeanClassLoader(ClassLoader classLoader) {
            this.classLoader = classLoader;
        }

        @Override
        public void setBeanFactory(BeanFactory beanFactory) {
            this.beanFactory = beanFactory;
        }

        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            GeneratedRelease.Lookup lookup = GeneratedRelease.find(classLoader,
                    environment.getProperty(GeneratedRelease.PROPERTY), beanFactory);
            if (lookup.generated() == null) return;
            Class<?> type = lookup.generated().type();
            String registration = lookup.generated().getClass().getName();

            if (!registry.containsBeanDefinition(REGISTRATION)) {
                RootBeanDefinition definition = new RootBeanDefinition(LocalazeGeneratedBeans.class);
                definition.setFactoryMethodName("registration");
                definition.getConstructorArgumentValues().addIndexedArgumentValue(0, registration);
                definition.setTargetType(ResolvableType.forClassWithGenerics(LocalazeGenerated.class, type));
                registry.registerBeanDefinition(REGISTRATION, definition);
            }

            if (beanFactory instanceof ListableBeanFactory beans && beans.getBeanNamesForType(type, true, false).length > 0) {
                return;
            }
            RootBeanDefinition definition = new RootBeanDefinition(LocalazeGeneratedBeans.class);
            definition.setFactoryMethodName("messages");
            definition.getConstructorArgumentValues().addIndexedArgumentValue(0, registration);
            definition.setAutowireMode(AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR);
            definition.setTargetType(type);
            String name = ClassUtils.getShortNameAsProperty(type);
            registry.registerBeanDefinition(registry.containsBeanDefinition(name) ? type.getName() : name, definition);
        }
    }
}
