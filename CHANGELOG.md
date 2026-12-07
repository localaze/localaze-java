# Changelog

## Unreleased

- The server runtime, `com.localaze:localaze-java` (LZ-113): every language in one runtime, catalogs swapped whole, a per-request scope so one response comes from one release, a background refresh with jitter and backoff that never runs on the start-up or render path, following an environment's rollback, choosing a language from tags, stored values, aliases and `Accept-Language`, and an informational status. No runtime dependencies.
- The generator, `com.localaze:localaze-java-generator` (LZ-114): typed Java source and the bundled catalogs for one release, online or from saved files, with every check of the generator contract made before anything is written. One `Localaze` type renders every language; `forLocale` fixes one. Large projects stay inside a class file's limits: 20,000 keys in three languages compile without a warning. `java -jar localaze-java-generator-<version>-cli.jar` runs it from a shell.
