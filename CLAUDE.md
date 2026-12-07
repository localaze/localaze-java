# localaze-java

The Java SDK for backend services: a server runtime, its generator, Maven and Gradle plugins, and a Spring Boot starter.

Read `contract/CLAUDE.md` for the rules that govern every SDK package, and `contract/runtime-contract.md` for the behaviour this one implements, sections 13 and 14 above all. This file records only what is specific to Java.

## Baselines

Decided by the owner on 7 December 2026 (decision D14), not guessed.

| | | Why |
|---|---|---|
| Java | **17 minimum**, compiled with `--release 17` | The oldest LTS Spring Boot 3 runs on. `--release` makes a newer JDK refuse any API 17 lacks |
| Spring Boot | **3.x and 4.x**, from one starter | Services are on both lines; the starter is tested on the newest of each |
| Web stack | **Spring MVC only** in the first release | WebFlux has no request thread to hang a scope on and needs its own design |
| Core runtime dependencies | **None** | A dependency here is one every service carries. Boot 3 and 4 ship different Jackson majors, so any JSON library would conflict with someone's |
| Distribution | Maven Central, group `com.localaze` | The namespace is already verified for the Kotlin SDK |
| Gradle plugin id | `com.localaze` | |
| Build | Gradle 8.14 wrapper, which runs on JDK 17 to 24; verified on 21 | The release flag, not the JDK running the build, decides the bytecode |

## Not the Kotlin core

The Kotlin SDK runs on the JVM, and reusing it was ruled out (D14). It holds one locale per runtime, its catalog store is mutable and unsynchronised, its API is Kotlin `suspend` functions, and it brings the Kotlin standard library. A server renders every language from many threads, so this is a second implementation of the contract, tested against the same fixtures.

Behaviour is ported from the Kotlin sources where the contract is the same — the JSON reader, the catalog model, rendering, the signature check, the policy, the base-URL rule, the HTTP transport's three bounds — and written anew where a server differs: every language in one runtime, catalogs swapped atomically, a per-request scope, the background refresh and following a rollback.

## Package

`dev.sharpy.localaze.server`. Not `dev.sharpy.localaze`, which the Kotlin artifact uses: a service that has both on its classpath must not see one package split across two jars.

One public entry point, `LocalazeRuntime`, plus the types it takes and returns. `LocalazeMessages` is public only because generated code lives in the service's package; it is documented as not for services to call.

## Layout

```
localaze-java/
├── CLAUDE.md
├── build.gradle.kts           every module: --release 17, -Xlint:all -Werror, doclint
├── settings.gradle.kts
├── contract -> ../../../frontend/sdks/contract    a submodule once this has its own repository
└── core/                      com.localaze:localaze-java, the runtime (LZ-113)
    └── src/
        ├── main/java/dev/sharpy/localaze/server/
        └── test/java/dev/sharpy/localaze/server/    one test per conformance case, named by @Conformance
```

To come: `generator/` (LZ-114), `maven-plugin/` and `gradle-plugin/` (LZ-115), `spring-boot-starter/` (LZ-116, LZ-117), `examples/` (LZ-118).

## Building

```
./gradlew build
```

Gradle 8.14 runs on JDK 17 to 24 (verified on 21). Tests read the fixtures through `contract/`. `ConformanceCoverageTest` fails when a runtime case in `contract/conformance.json` has no test claiming it, or a test claims a case the contract does not have. Cases marked `"applies": "device"` are not this runtime's; cases in the `generator` group are the generator's.

## Never do

Everything in `contract/CLAUDE.md`, and:

- Never add a runtime dependency to `core/`
- Never call a Java API newer than 17 (the build refuses, so do not work around it)
- Never let a public method throw, block on the network, or take a lock a render waits for
- Never put Spring types in `core/`; they belong in the starter
