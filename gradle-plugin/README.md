# Gradle plugin `com.localaze`

Published as `com.localaze:localaze-gradle-plugin`, with the marker `com.localaze.gradle.plugin`.

<!-- uncompiled -->
```kotlin
plugins {
    id("com.localaze") version "0.4.0"
}
```

| Task | What it does |
|---|---|
| `generateLocalaze` | Generates `Localaze` from `src/main/localaze/`, offline. Its output joins the main source set, so `compileJava`, and `compileKotlin` in a Kotlin project, run after it. Up to date when nothing changed, and cacheable |
| `localazePull` | Saves a release into `src/main/localaze/` and names what changed since the last one. Needs `LOCALAZE_KEY` |
| `localazeOutdated` | Says when a newer release is live, and fails with `failIfOutdated = true` |

The options are in [Generate](../README.md#generate) in the main README. [`examples/gradle-service`](../examples/gradle-service/) applies the plugin to a Kotlin service on Spring Boot 4. The tests run the plugin on sample projects through Gradle TestKit, with the configuration cache and the build cache.
