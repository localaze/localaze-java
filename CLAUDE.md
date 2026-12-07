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
├── contract/                  localaze-contract, a submodule: the specification, fixtures and stub server
├── core/                      com.localaze:localaze-java, the runtime (LZ-113)
│   └── src/
│       ├── main/java/dev/sharpy/localaze/server/
│       └── test/java/dev/sharpy/localaze/server/    one test per conformance case, named by @Conformance
├── generator/                 com.localaze:localaze-java-generator (LZ-114)
│   └── src/
│       ├── main/java/dev/sharpy/localaze/generator/  Plan (every check), JavaEmitter, Generator, Main,
│       │                                             BuildActions + Changes (what both plugins run)
│       ├── main/java/dev/sharpy/localaze/server/     GeneratorSupport only: see below
│       └── test/java/dev/sharpy/localaze/golden/     the golden file, compiled and rendered against core
├── gradle-plugin/             com.localaze:localaze-gradle-plugin, plugin id com.localaze (LZ-115); TestKit tests
├── maven-plugin/              com.localaze:localaze-maven-plugin (LZ-115): a Maven build of its own, see below
│   ├── pom.xml, mvnw          Maven 3.9.16 through the wrapper
│   └── src/it/                invoker sample projects, each run by a real Maven
├── spring-boot-starter/       com.localaze:localaze-spring-boot-starter (LZ-116, LZ-117)
│   └── src/
│       ├── main/java/dev/sharpy/localaze/spring/   everything, compiled against Boot 3
│       ├── boot4/java/…                            the health indicator, whose package Boot 4 moved
│       ├── test/java/com/example/app/              a sample service; run on Boot 3 (test) and Boot 4 (testBoot4)
│       └── testBoot3/, testBoot4/                  the @WebMvcTest slice, whose annotation Boot 4 moved
├── examples/                  (LZ-118) builds of their own, against the SDK in build/m2
│   ├── maven-service/         Java, Spring Boot 3, Maven
│   ├── gradle-service/        Kotlin, Spring Boot 4, Gradle Kotlin DSL
│   └── run-against-stub.sh    pull, build, serve and update both against the contract's stub server
└── scripts/recording/record.py   the README's recording, from a real session with maven-service
```

## The generator

The generator depends on `core/` and reads JSON and checks base URLs through it, so the two read and refuse alike. `core/` keeps `Json` and `BaseUrl` package-private, so a service cannot come to depend on them; `GeneratorSupport` sits in `core`'s package but ships in the generator's jar, the one class that splits the package. That is safe on a classpath, which is where every build tool loads a plugin. Do not add `module-info` to either jar without replacing it.

What the generated file must respect, beyond the contract:

- **Pure ASCII.** Every other character is a `\uXXXX` escape in a literal and an HTML entity in Javadoc, so the file compiles to the same strings whatever encoding a build reads it in. Java 17 on Windows still defaults to cp1252.
- **A class file's limits.** A string constant holds 65,535 bytes (catalogs are cut into 10,000-character literals joined with `String.join`, because `+` on constants folds back into one); a method holds 64 KB (the key table and signature are built in parts); a class holds 65,535 constant-pool entries (accessors pass `Keys.ALL[n]` instead of a literal key). `LargeProjectTest` compiles 20,000 keys in three languages to prove it.
- **No member collisions.** Everything that is not an accessor or a reserved member is a nested type, so no key can generate a method that clashes with one.

## The build plugins

Both plugins are thin: each reads its configuration and calls `BuildActions` (`pull`, `generate`, `outdated`), which is tested once below both. A behaviour belongs in `BuildActions`, never in one plugin, so the two cannot drift. Configuration names are the same in both: `packageName`, `releaseDirectory`, `version`, `baseUrl`, `key`, `allowGaps`, `failIfOutdated`.

The Maven plugin is built by Maven, because its descriptor and its invoker tests are Maven's. It resolves the runtime and the generator from `build/m2`, where every Gradle module publishes first, and the root build's `mavenPlugin` task runs `./mvnw verify` as part of `check`. Its POM's version must equal the Gradle build's; the task refuses to run when they differ.

The golden file is `generator/src/test/java/dev/sharpy/localaze/golden/Localaze.java`. `UPDATE_GOLDEN=1 ./gradlew :generator:test` rewrites it; review the diff like any other change.

## The Spring Boot starter

One jar for Boot 3 and Boot 4. Everything is compiled against the newest Boot 3 except the health indicator, which Boot 4 moved to another package; it has a source set of its own compiled against Boot 4, and each line's copy is switched on by the class only that line has. `test` runs the shared tests on the newest Boot 3, `testBoot4` on the newest Boot 4; both are part of `check`. When a newer Boot line appears, raise `boot3`/`boot4` in `spring-boot-starter/build.gradle.kts` and run both.

- **Spring is `compileOnly`.** The service brings its own Boot, so the published POM lists the runtime and nothing else; `verifyPom` fails the build otherwise. No Jackson (Boot 3 and 4 ship different majors), no Kotlin, no HTTP client.
- **Nothing reaches the network before `ApplicationReadyEvent`.** The runtime is created during start-up from the bundled catalogs; `start()` is called when the application is ready.
- **The generated type's bean is made by a static factory method named in the bean definition**, not an instance supplier, so ahead-of-time processing for a native image can write it as code. `PackagingTest` runs AOT processing to prove it.
- **The language chain is one object, `RequestLanguage`**, which is both the runtime's `LocalazeLocaleContext` and, through `LocalazeLocaleResolver`, Spring MVC's locale resolver when the service has none. Sources are walked with `findLocale`, which matches or says none, so a later source such as a database lookup is never asked needlessly.
- **Under Spring's test support refresh is off** (`LocalazeTestSupport`, registered in `spring.factories`), unless the test's own properties set `localaze.refresh`.
- Endpoint JSON differs in member order between Boot 3 (Jackson 2) and Boot 4 (Jackson 3); tests read it with `Json`, never by position.

## The examples

Each is a service a team could copy: its own build, wrapper and saved release, resolving the SDK from `build/m2` where a real service resolves it from Central (two repository entries, marked, are the only difference). They are not part of `./gradlew build`; `examples/run-against-stub.sh` builds and runs them against the stub server, and CI runs that script. Maven caches snapshots from a file repository for a day, so every Maven call against `build/m2` passes `-U`.

## The README and its recording

Every Java, Kotlin and YAML block in `README.md` is a `#region` of a compiled source: the two examples, or `spring-boot-starter/src/test/java/com/example/app/ReadmeSnippets.java`, which `ReadmeSnippetsTest` runs. `contract/scripts/check-snippets.py` fails when a block and its region differ, and CI runs it. Change the source, then copy the region.

The recording, `java-service.gif`, is in the contract's `assets/` with the other SDKs' recordings. `scripts/recording/record.py` makes it: it runs the session it draws against the stub server, so every line in it is real output. Run it again when the examples, the plugin's output or the endpoints it shows change, and replace the file in the contract.

## Building

```
git clone --recurse-submodules https://github.com/localaze/localaze-java.git
./gradlew build
```

That builds and tests every artifact, the Maven plugin included (it needs network access the first time, for the Maven wrapper and the invoker's plugins). Gradle 8.14 runs on JDK 17 to 24 (verified on 21). Tests read the fixtures through `contract/`. `ConformanceCoverageTest` fails when a runtime case in `contract/conformance.json` has no test claiming it, or a test claims a case the contract does not have. Cases marked `"applies": "device"` are not this runtime's; cases in the `generator` group are the generator's.

## Releasing

One version for every Localaze SDK, released together by the platform's release command (`contract/RELEASING.md`), which sets the version in `build.gradle.kts`, `maven-plugin/pom.xml` and the examples, then tags. A tag runs `release.yml`:

1. **Maven Central**, from the `maven-central` environment: build and test, stage every artifact signed (`publishAllPublicationsToStagingRepository stageMavenPlugin`), then `scripts/central-upload.sh` checks the folder and uploads all six artifacts as one deployment.
2. **Gradle Plugin Portal**, from `gradle-plugin-portal`, after Central so the plugin's dependencies resolve: `publishPlugins`.

CI's `release-rehearsal` job runs step 1 short of the upload, signed with a key made for the run, so a POM, javadoc or signing problem fails on the pull request. The Portal cannot be rehearsed: it takes no snapshot and validates only with a publishing key. `DRY_RUN=1 scripts/central-upload.sh` checks a staged folder locally.

## Never do

Everything in `contract/CLAUDE.md`, and:

- Never add a runtime dependency to `core/`
- Never call a Java API newer than 17 (the build refuses, so do not work around it)
- Never let a public method throw, block on the network, or take a lock a render waits for
- Never put Spring types in `core/`; they belong in the starter
- Never add an `implementation` or `api` dependency to the starter besides `core/`
