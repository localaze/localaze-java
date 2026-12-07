# localaze-spring-boot-starter

`com.localaze:localaze-spring-boot-starter` is one jar for Spring Boot 3.x and 4.x, on Spring MVC. Add it with the [Maven](../maven-plugin/) or [Gradle](../gradle-plugin/) plugin, set `localaze.api-key`, and inject the generated `Localaze` class.

The [main README](../README.md) documents it: [choosing the language](../README.md#choosing-the-language), [updates](../README.md#updates-while-the-service-runs), [production behaviour](../README.md#production-behaviour), [observability](../README.md#observability), [configuration](../README.md#configuration) and [testing](../README.md#testing).

What it registers:

| Bean | When |
|---|---|
| `localazeRuntime` | Always, unless the service declares its own `LocalazeRuntime` |
| `localaze`, of the generated type | When exactly one generated class is found, or `localaze.generated-class` names one |
| `localazeRequestLanguage` | In a servlet web application |
| `localeResolver` | When the service has none, and sets neither `spring.web.locale` nor `spring.web.locale-resolver` |
| health component `localaze`, info `localaze`, metric `localaze.refresh` | When Actuator and Micrometer are present |

Spring is `compileOnly`, so the published POM lists the runtime and nothing else. The tests in `src/test/java` run on Spring Boot 3.5.16 (`test`) and 4.2.0 (`testBoot4`).
