# Changelog

## Unreleased

- The server runtime, `com.localaze:localaze-java` (LZ-113): every language in one runtime, catalogs swapped whole, a per-request scope so one response comes from one release, a background refresh with jitter and backoff that never runs on the start-up or render path, following an environment's rollback, choosing a language from tags, stored values, aliases and `Accept-Language`, and an informational status. No runtime dependencies.
