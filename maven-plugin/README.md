# localaze-maven-plugin

`com.localaze:localaze-maven-plugin`, prefix `localaze`.

<!-- uncompiled -->
```xml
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

| Goal | What it does |
|---|---|
| `generate` | Bound to `generate-sources`. Generates `Localaze` from `src/main/localaze/`, offline, and adds the source and the catalogs to the build |
| `localaze:pull` | Saves a release into `src/main/localaze/` and names what changed since the last one. Needs `LOCALAZE_KEY` |
| `localaze:outdated` | Says when a newer release is live, and fails with `-Dlocalaze.failIfOutdated=true` |

The options are in [Generate](../README.md#generate) in the main README. On the command line the release is `-Dlocalaze.release`, not `-Dlocalaze.version`, which a POM usually uses for the SDK's own version.

This module is built by Maven, through `./mvnw`, because its descriptor and its invoker tests are Maven's. The root Gradle build runs it as `mavenPlugin`. The invoker projects in `src/it/` each run a real Maven, and [`examples/maven-service`](../examples/maven-service/) uses the plugin in a Spring Boot 3 service.
