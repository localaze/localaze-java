# Example: a Spring Boot 3 service in Java, built by Maven

One endpoint, `GET /api/v1/home`, which greets the caller, counts their unread messages and labels the sign-out button, in their language:

- **for a guest**, the language comes from `Accept-Language`;
- **for a signed-in user**, from the `language` column of the `app_user` table, stored the service's own way (`AZ`, `RUS`) and mapped by `localaze.aliases` in `application.yml`. `X-User` stands in for authentication;
- **a scheduled job**, which has no request, names each user's language with `forLocale`.

The release it is generated from is the contract's fixture project, saved in `src/main/localaze/`. The Maven plugin generates `com.example.localaze.Localaze` from it on every build, offline.

## Run it against the stub server

```sh
cd ../../contract/stub-server && dart run serve.dart          # in one terminal
cd ../.. && ./gradlew publishAllPublicationsToBuildRepository mavenPlugin
cd examples/maven-service
./mvnw -U package
LOCALAZE_KEY=demo-key LOCALAZE_BASE_URL=http://127.0.0.1:8787 LOCALAZE_REFRESH_INTERVAL=2s java -jar target/maven-service-1.0.0.jar
```

```sh
curl -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home
curl -H 'X-User: ayan' -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home
curl localhost:8787/control/serve/patch                        # release a wording fix
curl -H 'Accept-Language: ru-RU' localhost:8080/api/v1/home    # Выход is now Выйти, with no redeploy
```

`../run-against-stub.sh` does all of this and checks every answer; CI runs it.

## Make it yours

Delete the two `localaze-build` repositories from `pom.xml`, and the SDK resolves from Maven Central. Set `LOCALAZE_KEY` to your project's integration key and run `./mvnw localaze:pull` to save your own release in `src/main/localaze/`.
