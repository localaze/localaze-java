# localaze-java

Type-safe translations for Java backend services, from [Localaze](https://localaze.com).

**In development, not yet released.** The runtime is in `core/`, the generator in `generator/`, and the build plugins in `gradle-plugin/` and `maven-plugin/`; the Spring Boot starter follows. The documentation, examples and showcase arrive with them (LZ-118).

- Java 17 or later; Spring Boot 3.x and 4.x; Spring MVC
- No runtime dependencies in the core
- Never throws: a translation outage means yesterday's strings, never a failed request

The behaviour is specified in [`contract/runtime-contract.md`](contract/runtime-contract.md) and shared with the Dart, Swift, Kotlin and JavaScript SDKs.

## License

MIT. See [LICENSE](LICENSE).
