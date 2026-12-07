# localaze-java-generator

`com.localaze:localaze-java-generator` writes a service's typed `Localaze` class, and copies the catalogs it bundles, from one Localaze release.

The [Maven](../maven-plugin/) and [Gradle](../gradle-plugin/) plugins run it on every build, from the release saved in `src/main/localaze/`. Use one of them. A service never links the generator.

For a build that is neither, the `cli` jar runs it from a shell:

```text
LOCALAZE_KEY=<integration key> java -jar localaze-java-generator-0.4.0-cli.jar --version <x.y.z> --package <name>
java -jar localaze-java-generator-0.4.0-cli.jar --manifest <file> --catalogs <dir> --package <name>
```

`--help` lists every option. Generation checks everything before writing anything. If a translation is missing, a catalog is from another release, or a key cannot become a Java name, it exits non-zero and lists every problem.

What the generated file guarantees, and how it stays within a class file's limits on large projects, is in [`../CLAUDE.md`](../CLAUDE.md#the-generator). The golden file is `src/test/java/dev/sharpy/localaze/golden/Localaze.java`.
