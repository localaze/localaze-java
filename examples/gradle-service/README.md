# Example: a Spring Boot 4 service in Kotlin, built by Gradle

The same service as [`../maven-service`](../maven-service), in Kotlin with the Gradle Kotlin DSL. One endpoint, `GET /api/v1/home`, answers in the caller's language:

- **for a guest**, from `Accept-Language`;
- **for a signed-in user**, from the `language` column of the `app_user` table, stored as `AZ` or `RUS` and mapped by `localaze.aliases`. `X-User` stands in for authentication;
- **a scheduled job** names each user's language with `forLocale`.

The release is the contract's fixture project, saved in `src/main/localaze/`; the Gradle plugin `com.localaze` generates `com.example.localaze.Localaze` from it on every build, offline, and Kotlin calls it like any Java class.

## Run it against the stub server

```sh
cd ../../contract/stub-server && dart run serve.dart          # in one terminal
cd ../.. && ./gradlew publishAllPublicationsToBuildRepository
cd examples/gradle-service
./gradlew bootJar
LOCALAZE_KEY=demo-key LOCALAZE_BASE_URL=http://127.0.0.1:8787 LOCALAZE_REFRESH_INTERVAL=2s java -jar build/libs/gradle-service-1.0.0.jar
```

```sh
curl -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home
curl -H 'X-User: ayan' -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home
curl localhost:8787/control/serve/patch                        # release a wording fix
curl -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home    # Выход is now Выйти, with no redeploy
```

`../run-against-stub.sh` does all of this and checks every answer; CI runs it.

## Make it yours

Delete the two `../../build/m2` repositories from `settings.gradle.kts`, and the plugin and the starter resolve from the Gradle Plugin Portal and Maven Central. Set `LOCALAZE_KEY` to your project's integration key and run `./gradlew localazePull` to save your own release in `src/main/localaze/`.
