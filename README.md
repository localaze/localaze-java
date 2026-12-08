<p align="center">
  <a href="https://localaze.com"><img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/localaze.png" alt="Localaze" width="72" height="72"></a>
</p>

<h1 align="center">Localaze for Java and Spring Boot</h1>

Typed translations for Java and Kotlin backend services. They are generated from a [Localaze](https://localaze.com) release when the service builds, and updated while it runs.

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Java 17+](https://img.shields.io/badge/java-17%2B-E76F00)
![Spring Boot 3 and 4](https://img.shields.io/badge/spring%20boot-3.x%20%7C%204.x-6DB33F)
![Maven and Gradle](https://img.shields.io/badge/build-maven%20%7C%20gradle-555)

<p align="center">
  <img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/java-service.gif" alt="A Spring Boot service built with Localaze. The Maven build refuses a saved release that lacks a Russian translation, then succeeds after pulling the complete one. The running service answers in Russian for Accept-Language ru-RU, and in Azerbaijani for a user whose stored language is AZ. A wording fix is released, and the same request returns the new text with no redeploy" width="880">
</p>

<p align="center"><a href="https://localaze.com"><b>localaze.com</b></a> · <a href="https://localaze.com/guide">Guide</a> · <a href="https://localaze.com/docs/api">REST API</a> · <a href="https://github.com/localaze">All SDKs</a></p>

| Artifact | What it is |
|---|---|
| `com.localaze:localaze-spring-boot-starter` | The Spring Boot 3 and 4 integration. Depends on the runtime and nothing else |
| `com.localaze:localaze-java` | The runtime. Java 17, no dependencies |
| `com.localaze:localaze-maven-plugin`, Gradle plugin `com.localaze` | Generate the typed class from a saved release on every build, offline |
| `com.localaze:localaze-java-generator` | What both plugins run. Also a command-line jar |

## See it work

The recording above is [`examples/maven-service`](examples/maven-service/), running against the contract's [stub read API](contract/stub-server/). [`examples/gradle-service`](examples/gradle-service/) is the same service in Kotlin on Spring Boot 4. [`examples/run-against-stub.sh`](examples/run-against-stub.sh) builds both, runs them and checks every answer.

**A breaking change can't break a running service.** A wording fix reaches the service with no redeploy. A release that gives a message another parameter is a major: the running service refuses it and keeps answering, and pulling it makes the compiler point at every call site to change. Recorded with the published 0.4.0 starter and Maven plugin against a local copy of a real project's releases.

<p align="center">
  <img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/java-update.gif" alt="A Spring Boot service built with Localaze 0.4.0. Release 1.0.1 rewords checkout.cta, and the running service answers with the new text, with no redeploy. Release 2.0.0 gives order.ready a third parameter, counter: the platform marks it major, and the service refuses it and keeps answering. Pulling 2.0.0 makes the call site a javac error until the third argument is passed, and the rebuilt service answers: Sam, your flat white is ready at counter 3" width="880">
</p>

**Let your AI assistant set it up.** Localaze is an MCP server. Connect Claude Code, Claude, Cursor, VS Code or ChatGPT with your own sign-in and ask it to localise your service. It creates the project and the keys, writes every plural form each language needs, releases, and hands you a key for this SDK. Your link is in Localaze under *Workspace → Connect your AI*.

```sh
claude mcp add --transport http localaze <your link>
```

<p align="center">
  <img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/ai-setup.gif" alt="An AI assistant connected over MCP creates a project, adds German and Spanish, creates six keys, translates and confirms them, and releases, while the Localaze web app fills up beside it" width="880">
</p>

**Fix a word in Localaze, and every app and service updates.** Edit it, confirm it and release: services and installed apps take the new wording on their next check. The recording shows the web app beside a page built with the web SDK.

<p align="center">
  <img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/over-the-air.gif" alt="A wording fix in the Localaze web app: edited, confirmed and released, and an installed app built with the SDK shows the new text moments later" width="880">
</p>

**Your compiler checks translations.** Generation fails while a translation is missing, and a mistake in a call site is a compile error, not a wrong response. The recording shows TypeScript; Java and Kotlin refuse the same mistakes.

<p align="center">
  <img src="https://raw.githubusercontent.com/localaze/localaze-contract/main/assets/type-safety.gif" alt="The generator refuses a release with two missing translations, then succeeds; calling a plural accessor without its count, and misspelling an accessor, are compile errors" width="880">
</p>

## Why

**A plural cannot be called without its count.** Every message becomes a method, so the compiler checks each call site:

<!-- snippet: spring-boot-starter/src/test/java/com/example/app/ReadmeSnippets.java#why -->
```java
Localaze ru = localaze.forLocale("ru");
return List.of(
        ru.authSignOut(),           // "Выход"
        ru.authWelcome("Аян"),      // "Добро пожаловать, Аян"
        ru.inboxUnread(1),          // "У вас 1 сообщение"
        ru.inboxUnread(11));        // "У вас 11 сообщений"
// Neither of these compiles:
// ru.inboxUnread()             a plural needs its count
// ru.inboxUnread("eleven")     the count is a number
```

A plural's count takes any `Number`, a date takes an `Instant`, and every other parameter takes a `String`.

**A missing translation fails the build, not the response.** Generation refuses a release in which any language lacks a message, and names every gap at once.

**A wording fix reaches the running service without a redeploy.** The service is built with every catalog bundled in, so it serves text the moment it starts. In the background it takes newer wording, but only when every method it was built with still fits.

**A translation outage never fails a request.** Nothing here throws. With Localaze unreachable, or the key wrong or missing, the service starts and serves the text it already has.

## Install

Both build tools need the same two things: the starter, and the plugin that generates the class.

**Maven**

<!-- uncompiled -->
```xml
<dependency>
    <groupId>com.localaze</groupId>
    <artifactId>localaze-spring-boot-starter</artifactId>
    <version>0.4.0</version>
</dependency>

<plugin>
    <groupId>com.localaze</groupId>
    <artifactId>localaze-maven-plugin</artifactId>
    <version>0.4.0</version>
    <executions>
        <execution>
            <goals><goal>generate</goal></goals>
        </execution>
    </executions>
</plugin>
```

**Gradle**

<!-- uncompiled -->
```kotlin
plugins {
    id("com.localaze") version "0.4.0"
}

dependencies {
    implementation("com.localaze:localaze-spring-boot-starter:0.4.0")
}
```

Then add your integration key, from the project's settings in Localaze, to `application.yml`:

<!-- snippet: examples/maven-service/src/main/resources/application.yml#config -->
```yaml
localaze:
  # From the project's settings in Localaze. Without it, refresh is off.
  api-key: ${LOCALAZE_KEY:}
  base-url: ${LOCALAZE_BASE_URL:https://localaze.com}
  refresh-interval: ${LOCALAZE_REFRESH_INTERVAL:60s}
  # How this service stores languages, mapped to the release's.
  aliases:
    RUS: ru
    AZE: az
```

That is all the starter needs. The generated class is a bean, and is injected wherever it is asked for.

## Generate

The release a service is built from is saved in the project and committed like any other source. Pull it once, and again whenever keys change:

```sh
LOCALAZE_KEY=… ./mvnw localaze:pull      # Maven
LOCALAZE_KEY=… ./gradlew localazePull    # Gradle
```

```text
First pull: 1.0.0 (production), 4 keys in az, ru.
Saved 1.0.0 to src/main/localaze. Commit it: builds generate from it offline.
```

Every build then generates `Localaze` from `src/main/localaze/`, with no key and no network. The class lands in the project's group plus `.localaze`, so `com.example` gets `com.example.localaze.Localaze`. Generation fails while a translation is missing, a catalog is from another release, or a key cannot become a Java name, and it lists every problem at once.

**Find out when a newer release is live.** Run `./mvnw localaze:outdated` or `./gradlew localazeOutdated`. Set `failIfOutdated` to fail a CI job on it. A newer major is reported plainly, because a service built from 1.x takes none of 2.x until it is pulled and rebuilt:

```text
The live release 2.0.0 is a newer major than the saved 1.0.0. A service built from 1.x refuses every 2.x update, including later wording fixes, until it is pulled and rebuilt.
```

The two plugins take the same options. In Maven they go in the plugin's `<configuration>`, or on the command line as `-Dlocalaze.<option>`. In Gradle they go in a `localaze { }` block.

| Option | Default | What it does |
|---|---|---|
| `packageName` | the group plus `.localaze` | The generated class's package |
| `releaseDirectory` | `src/main/localaze` | Where pull saves the release and generation reads it |
| `version` | the live release | The release pull fetches. On the Maven command line it is `-Dlocalaze.release`, because `localaze.version` is what a POM usually calls the SDK's own version |
| `baseUrl` | `https://localaze.com` | Your Localaze server, if you run your own |
| `key` | `LOCALAZE_KEY` | Use the environment variable. A key in a build file is a key in the repository |
| `allowGaps` | `false` | Report a missing translation as a warning, not a failure. For early development only |
| `failIfOutdated` | `false` | Make `outdated` fail when a newer release is live |

The key is never written into the project, the build output or the generated class.

## Use

Inject the generated class. Each call renders in the language of the request being served:

<!-- snippet: examples/maven-service/src/main/java/com/example/service/HomeController.java#controller -->
```java
@RestController
public class HomeController {

    private final Localaze localaze;
    private final UserRepository users;

    public HomeController(Localaze localaze, UserRepository users) {
        this.localaze = localaze;
        this.users = users;
    }

    @GetMapping("/api/v1/home")
    public String home(@RequestHeader(name = "X-User", required = false) String userId) {
        User user = users.find(userId);
        return String.join("\n",
                localaze.authWelcome(user.name()),   // "Добро пожаловать, Ivan"
                localaze.inboxUnread(user.unread()), // "У вас 21 сообщение"
                localaze.authSignOut());             // "Выход"
    }
}
```

Kotlin calls the same class:

<!-- snippet: examples/gradle-service/src/main/kotlin/com/example/service/HomeController.kt#controller -->
```kotlin
@RestController
class HomeController(private val localaze: Localaze, private val users: UserRepository) {

    @GetMapping("/api/v1/home")
    fun home(@RequestHeader("X-User", required = false) userId: String?): String {
        val user = users.find(userId)
        return listOf(
            localaze.authWelcome(user.name),   // "Добро пожаловать, Ivan"
            localaze.inboxUnread(user.unread), // "У вас 21 сообщение"
            localaze.authSignOut(),            // "Выход"
        ).joinToString("\n")
    }
}
```

**Outside a request** (a scheduled job, a queue consumer, an email sent later) there is no request to take a language from. Name the language with `forLocale`. It takes what the service stores, aliases included, and `null` means the default:

<!-- snippet: examples/maven-service/src/main/java/com/example/service/InboxDigest.java#job -->
```java
List<String> lines() {
    return users.all().stream()
            .map(user -> user.id() + ": " + localaze.forLocale(user.language()).inboxUnread(user.unread()))
            .toList();
}
```

<!-- snippet: examples/gradle-service/src/main/kotlin/com/example/service/InboxDigest.kt#job -->
```kotlin
fun lines(): List<String> = users.all().map { user ->
    "${user.id}: ${localaze.forLocale(user.language).inboxUnread(user.unread)}"
}
```

Text rendered outside a request without `forLocale` comes out in the default language. The `localaze` logger says so the first time it happens.

## Choosing the language

Each request's language is decided once, the first time it renders text. A request that renders nothing costs nothing. The first source with an answer wins:

1. **Your `LocalazeLocaleSource` beans**, in their `@Order`. This is where a language stored in your database goes.
2. **Your own `LocaleResolver`**, if the service has one.
3. **A query parameter** (`localaze.request.query-parameter`) and **a cookie** (`localaze.request.cookie`). Both are off until named.
4. **`Accept-Language`**, in the client's order of preference.
5. **`localaze.default-locale`**, or else the release's source language.

Every answer is matched against the release's languages: `ru-RU` and `ru_RU` match `ru`, matching ignores case, and `localaze.aliases` maps the values your service stores. A source whose answer matches nothing is passed over, so a user with no stored language falls through to `Accept-Language`.

**A language stored with the user.** Read it in a source. It is asked only for requests that render text, and at most once per request:

<!-- snippet: examples/maven-service/src/main/java/com/example/service/LanguageConfiguration.java#source -->
```java
@Bean
LocalazeLocaleSource storedLanguage(UserRepository users) {
    // X-User stands in for authentication: use the signed-in user's id.
    return request -> users.language(request.getHeader("X-User"));
}
```

<!-- snippet: examples/gradle-service/src/main/kotlin/com/example/service/LanguageConfiguration.kt#source -->
```kotlin
@Bean
fun storedLanguage(users: UserRepository) = LocalazeLocaleSource { request ->
    // X-User stands in for authentication: use the signed-in user's id.
    users.language(request.getHeader("X-User"))
}
```

Store languages however you like (`AZ`, `RUS`, `en_GB`) and map them in `localaze.aliases`. A source that throws is reported and skipped, so a database outage costs the stored preference, never the response.

**Spring agrees.** When the service has no locale resolver of its own and leaves `spring.web.locale` and `spring.web.locale-resolver` unset, this chain becomes Spring MVC's `LocaleResolver`. Then `LocaleContextHolder`, `MessageSource` and validation messages pick the same language Localaze does. Its `setLocale` remembers a choice in the cookie, when one is named. `localaze.request.content-language` sets `Content-Language` and `Vary: Accept-Language` on responses that render text. It is off by default, because both headers change how a cache in front treats responses.

## Updates while the service runs

The service checks for a newer release in the background, every `refresh-interval` with jitter, and backs off after failures. Whether it takes what it finds depends on the release:

| The newer release is | With the default policy, `minor-and-patch` |
|---|---|
| a **patch** (a wording fix) | Taken |
| a **minor** (new keys) | Taken. The new keys wait for a rebuild, because no method calls them yet |
| a **major** (keys removed or retyped) | **Refused, whatever the policy.** Its messages no longer fit the methods the service was built with. Pull and rebuild |
| a **rollback** of the environment | Followed. The service serves the earlier release again |

- **`localaze.policy`** is `minor-and-patch`, `patch-only` or `none`. **`localaze.pinned-version`** serves one release and never moves.
- **The signature check** takes a catalog only if every key the service knows is present, with the same parameter names and types. A patch that retypes a parameter is refused whole.
- **One response, one release.** An update that lands while a request is rendering does not reach that request, so no response mixes two releases.
- **`localaze.cache-directory`** keeps updates across restarts. Without it, a restarted service serves the bundled text until its first check.
- **`localaze.apply-immediately: false`** holds an update until the service calls `applyPending()` on the runtime.

Adding, removing or retyping a key is a code change, and a new build. Changing wording is not.

## Production behaviour

- **Starts without Localaze.** Unreachable, wrong key, no key: the service starts and serves the release it was built with. With no key, refresh stays off and the `localaze` logger says so once.
- **Nothing reaches the network while starting.** The runtime is built from the bundled catalogs. The first check waits until the application is ready, and then an interval more.
- **Health is always UP.** The `localaze` health component reports the last check, but never takes the service down, and is in neither the liveness nor the readiness group. A translation outage is not a reason to restart a pod or drain it.
- **Every network call is bounded** by `localaze.timeout`, which is also the most a check can delay shutdown. The refresh thread stops with the application context.
- **Never throws.** A failed check, a malformed payload and a refused update each leave the service on the text it had.

## Observability

- **Logs.** Every failure the runtime swallows goes to the `localaze` logger, with what failed and why. Each distinct message is logged at most once an hour.
- **Metrics.** `localaze.refresh` counts checks, tagged `outcome`: `applied`, `up_to_date`, `refused_by_policy`, `refused_by_signature` or `failed`. A rising `refused_by_signature` means a release no longer fits this build.
- **Health and info.** `/actuator/health` shows the last check under `localaze`. `/actuator/info` shows which release each language is on:

```json
"localaze": {
  "generatedFrom": "1.0.0",
  "serving": { "az": "1.0.1", "ru": "1.0.1" },
  "latestSeen": "1.0.1"
}
```

The key appears in none of them.

To act on outcomes yourself, declare a `LocalazeConfigCustomizer`. An `onRefresh` or `onDiagnostic` set there is called alongside the starter's logger and metric, not in place of them:

<!-- snippet: spring-boot-starter/src/test/java/com/example/app/ReadmeSnippets.java#customizer -->
```java
@Bean
LocalazeConfigCustomizer alertWhenAReleaseNoLongerFits(Alerts alerts) {
    // Called besides the starter's own metric and logger, never instead of them.
    return config -> config.onRefresh(status -> {
        if (status.outcome() == LocalazeFetchOutcome.REFUSED_BY_SIGNATURE) {
            alerts.raise("Localaze " + status.version() + " does not fit this build: " + status.detail());
        }
    });
}
```

A customizer can also supply a `LocalazeTransport`, for example one that goes through your proxy, a `LocalazeStorage` or a date format.

## Configuration

Every property has a default except the key:

| Property | Default | What it does |
|---|---|---|
| `localaze.api-key` | none | An integration key. It carries the project and the environment, so a staging service cannot read production. Without it the service serves the text it was built with |
| `localaze.base-url` | `https://localaze.com` | Your Localaze server, if you run your own |
| `localaze.policy` | `minor-and-patch` | Which newer releases a running service takes: `minor-and-patch`, `patch-only` or `none` |
| `localaze.pinned-version` | none | Serve this release and stay on it |
| `localaze.refresh` | `true` | Check for updates in the background. Off under Spring's test support |
| `localaze.refresh-interval` | `60s` | How often to check |
| `localaze.timeout` | `10s` | How long one request to Localaze may take |
| `localaze.apply-immediately` | `true` | Apply an update as it arrives, rather than on `applyPending()` |
| `localaze.cache-directory` | none | Keep updates across restarts |
| `localaze.default-locale` | the source language | The language when nothing else decides |
| `localaze.aliases.*` | none | Values the service stores, mapped to the languages they mean |
| `localaze.request.query-parameter` | none | A query parameter naming the language, such as `lang` |
| `localaze.request.cookie` | none | A cookie naming the language |
| `localaze.request.content-language` | `false` | Set `Content-Language` and `Vary` on responses that render text |
| `localaze.asset-path` | `localaze` | The classpath folder of the bundled catalogs, as the plugins write it |
| `localaze.generated-class` | found | The generated class, when the classpath holds more than one |
| `localaze.enabled` | `true` | Configure Localaze at all |
| `management.health.localaze.enabled` | `true` | Contribute the `localaze` health component |

Your IDE completes and documents all of them.

## Testing

Under Spring's test support (`@SpringBootTest`, `@WebMvcTest` and the other slices), refresh is off unless the test sets `localaze.refresh`. Tests never reach the network, and they render the release the service was built with, so they can assert exact text:

<!-- snippet: examples/maven-service/src/test/java/com/example/service/ServiceApplicationTest.java#test -->
```java
@Test
void aStoredLanguageComesBeforeAcceptLanguage() throws Exception {
    mvc.perform(get("/api/v1/home").header("X-User", "ayan").header("Accept-Language", "ru-RU"))
            .andExpect(content().string("Xos geldiniz, Ayan\n3 mesaj\nCixis"));
    mvc.perform(get("/api/v1/home").header("X-User", "ivan"))
            .andExpect(content().string("Добро пожаловать, Ivan\nУ вас 21 сообщение\nВыход"));
}
```

A `@WebMvcTest` slice includes Localaze, so a controller under test gets the generated class and the same language chain.

## Without Spring

The runtime works on its own, in any Java 17 service:

<!-- snippet: spring-boot-starter/src/test/java/com/example/app/ReadmeSnippets.java#plain -->
```java
LocalazeConfig config = LocalazeConfig.builder(key)    // from the environment, never the source
        .baseUrl(baseUrl)
        .onDiagnostic((message, error) -> System.err.println("Localaze: " + message + " " + error))
        .build();
try (LocalazeRuntime runtime = LocalazeRuntime.start(Localaze.RELEASE, config)) {
    Localaze localaze = Localaze.of(runtime);
    return localaze.forLocale("az").authSignOut();     // "Cixis"
}
```

`start` begins the background refresh, and `close` stops it. To give each request its own language, as the starter does, pass a `LocalazeLocaleContext` to the configuration. See [`contract/runtime-contract.md`](contract/runtime-contract.md), sections 13 and 14.

## Compatibility

| | |
|---|---|
| Java | 17 or later. The artifacts are compiled with `--release 17` |
| Spring Boot | 3.x and 4.x, from one starter. Tested on 3.5.16 and 4.2.0 |
| Web stack | Spring MVC. WebFlux is not supported yet |
| Maven | 3.6.3 or later. Tested on 3.9.16 |
| Gradle | Tested on 8.14. Works with the configuration cache and the build cache |
| Native images | Runtime hints and AOT-friendly bean definitions are included. Ahead-of-time processing is tested |
| Localaze server | Any that serves `/api/v1/read/manifest` and `format=resolved` catalogs, which every release of Localaze does |

**One version across every SDK.** Java, Dart, Swift, Kotlin and JavaScript implement one [contract](https://github.com/localaze/localaze-contract) and are released together, so `0.4.0` behaves the same everywhere. Versions are semantic, and a change to what the generator writes counts as API. See [`RELEASING.md`](https://github.com/localaze/localaze-contract/blob/main/RELEASING.md).

## Troubleshooting

| You see | Because | Do |
|---|---|---|
| `No saved release at src/main/localaze` | Nothing has been pulled | Run `localaze:pull` or `localazePull` with `LOCALAZE_KEY` set, and commit the result |
| `auth.sign_out is missing in ru.` | The release lacks a translation | Translate it in Localaze, release, pull again. `allowGaps` defers it during early development |
| `No generated Localaze class is on the classpath` | The plugin did not run | Add the plugin's `generate` goal (Maven) or apply `com.localaze` (Gradle) |
| `The classpath holds several generated Localaze classes` | Two modules each generate one | Set `localaze.generated-class` |
| `localaze.api-key is not set, so refresh is off` | No key | Set `LOCALAZE_KEY` in the service's environment |
| `/api/v1/read/version returned 401` | The key is wrong, or for another environment | Copy it again from the project's settings |
| Every response is in the default language | Nothing in the chain matched | Check `Accept-Language` reaches the service through your proxy, and that stored values have aliases |
| `Text rendered outside a request, in the default language` | A job or a thread with no request | Use `forLocale` |

## Links

- **Examples:** [`examples/maven-service`](examples/maven-service/) (Java, Spring Boot 3, Maven) · [`examples/gradle-service`](examples/gradle-service/) (Kotlin, Spring Boot 4, Gradle)
- **Other platforms:** [Dart and Flutter](https://github.com/localaze/localaze-dart) · [Swift](https://github.com/localaze/localaze-swift) · [Kotlin and Android](https://github.com/localaze/localaze-kotlin) · [JavaScript](https://github.com/localaze/localaze-js)
- **The contract** every SDK implements: [localaze-contract](https://github.com/localaze/localaze-contract)
- **Changes:** [`CHANGELOG.md`](CHANGELOG.md)

MIT licensed. See [`LICENSE`](LICENSE).
