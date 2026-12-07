// One build for every artifact of the Java SDK. Baselines are in CLAUDE.md:
// compiled for Java 17 whatever JDK runs Gradle, so nothing newer than 17's
// API can slip in unnoticed.

plugins {
    base
}

allprojects {
    group = "com.localaze"
    version = "0.4.0-SNAPSHOT"
}

// Where the release publishes every artifact before upload, the Maven plugin included.
val stagingDir: File = System.getenv("LOCALAZE_STAGING_DIR")?.let(::File)
    ?: layout.buildDirectory.dir("staging-deploy").get().asFile

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    apply(plugin = "signing")

    repositories { mavenCentral() }

    extensions.configure<JavaPluginExtension> {
        withSourcesJar()
        withJavadocJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release.set(17)
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    }

    tasks.withType<Javadoc>().configureEach {
        (options as StandardJavadocDocletOptions).apply {
            encoding = "UTF-8"
            addBooleanOption("Xdoclint:all,-missing", true)
        }
    }

    dependencies {
        "testImplementation"(platform("org.junit:junit-bom:5.13.4"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // The contract's fixtures, shared with every other SDK. A symlink here,
        // a submodule once this SDK has a repository of its own.
        systemProperty("localaze.contract", rootProject.file("contract").absolutePath)
        testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }

    // Every artifact is published to build/m2 first, the repository the Maven
    // plugin's build and the plugins' sample-project tests resolve from. The
    // release publishes them to the staging folder instead, signed, and uploads
    // that folder to Maven Central as one deployment (scripts/central-upload.sh).
    val publishing = extensions.getByType<PublishingExtension>()
    publishing.apply {
        repositories {
            maven {
                name = "build"
                url = uri(rootProject.layout.buildDirectory.dir("m2"))
            }
            maven {
                name = "staging"
                url = uri(stagingDir)
            }
        }
        publications.withType<MavenPublication>().configureEach {
            val publication = this
            pom {
                name.set(provider { publication.artifactId })
                description.set(provider { project.description })
                url.set("https://github.com/localaze/localaze-java")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set("sharabiddin")
                        name.set("Sharabiddin Ahmayev")
                        url.set("https://github.com/sharabiddin")
                    }
                }
                scm {
                    url.set("https://github.com/localaze/localaze-java")
                    connection.set("scm:git:https://github.com/localaze/localaze-java.git")
                    developerConnection.set("scm:git:https://github.com/localaze/localaze-java.git")
                }
                issueManagement {
                    system.set("GitHub")
                    url.set("https://github.com/localaze/localaze-java/issues")
                }
            }
        }
    }

    // Signs every publication when a key is in the environment, as in the release
    // job, and not otherwise. The key is ASCII-armoured and never written to disk.
    // Not required without one: plugin-publish asks to sign the Gradle plugin's
    // publications whenever this plugin is applied, and a local publish has no key.
    val signingKey: String? = System.getenv("LOCALAZE_SIGNING_KEY")
    extensions.configure<SigningExtension> {
        isRequired = signingKey != null
        if (signingKey != null) {
            useInMemoryPgpKeys(signingKey, System.getenv("LOCALAZE_SIGNING_PASSWORD") ?: "")
            sign(publishing.publications)
        }
    }
}

// The Maven plugin is a Maven build of its own (maven-plugin/pom.xml): its
// descriptor and its invoker tests are Maven's. It resolves the runtime and the
// generator from build/m2, so they are published there first, and is deployed
// there itself. Part of `check`, so `./gradlew build` builds and tests every
// artifact.
// Maven copies what it resolves from build/m2 into a local repository, and never
// looks again for a release version it holds: -U rechecks snapshots only. Between
// a release and the next, the build's version is a release, so the Maven plugin's
// build, its invoker tests and the Maven example would keep the runtime and the
// generator from their first build. Deleting those copies first makes Maven take
// this build's. They are only ever this build's artifacts at its version.
val forgetMavenCopies by tasks.registering(Delete::class) {
    description = "Deletes Maven's local copies of this build's artifacts at its version, so Maven resolves them from build/m2 again."
    val version = project.version.toString()
    val artifacts = listOf("localaze-java", "localaze-java-generator", "localaze-spring-boot-starter",
        "localaze-gradle-plugin", "com.localaze.gradle.plugin", "localaze-maven-plugin")
    val repositories = listOf(File(System.getProperty("user.home"), ".m2/repository"), file("maven-plugin/target/local-repo"))
    delete(repositories.flatMap { repository -> artifacts.map { repository.resolve("com/localaze/$it/$version") } })
}

val mavenPlugin by tasks.registering(Exec::class) {
    group = "verification"
    description = "Builds the Maven plugin and runs its invoker tests against sample projects."
    dependsOn(":core:publishAllPublicationsToBuildRepository", ":generator:publishAllPublicationsToBuildRepository", forgetMavenCopies)
    val pom = file("maven-plugin/pom.xml")
    val expected = project.version.toString()
    inputs.files(fileTree("maven-plugin/src"), pom)
    inputs.files(project(":core").tasks.named("jar"), project(":generator").tasks.named("jar"))
    outputs.file("maven-plugin/target/localaze-maven-plugin-$expected.jar")
    // Deployed beside the Gradle modules, so the examples resolve it as a service resolves it from Central.
    val repository = layout.buildDirectory.dir("m2").get().asFile
    outputs.dir(repository.resolve("com/localaze/localaze-maven-plugin"))
    workingDir = file("maven-plugin")
    environment("JAVA_HOME", System.getProperty("java.home"))
    val windows = System.getProperty("os.name").startsWith("Windows")
    // -U: the runtime and the generator are snapshots, which Maven otherwise rechecks once a day.
    commandLine(if (windows) "mvnw.cmd" else "./mvnw", "-B", "-ntp", "-q", "-U", "deploy",
        "-DaltDeploymentRepository=build::${repository.toURI()}")
    doFirst {
        val version = Regex("<artifactId>localaze-maven-plugin</artifactId>(?:\\s|<!--.*?-->)*<version>([^<]+)</version>",
            RegexOption.DOT_MATCHES_ALL).find(pom.readText())?.groupValues?.get(1)
        check(version == expected) { "maven-plugin/pom.xml is version $version but the build is $expected. Make them the same." }
    }
}
tasks.named("check") { dependsOn(mavenPlugin) }

// The release's path for the Maven plugin: deployed into the staging folder beside
// the Gradle modules, signed when LOCALAZE_SIGNING_KEY is set (maven-plugin/pom.xml's
// sign profile). The invoker tests already ran in mavenPlugin.
val stageMavenPlugin by tasks.registering(Exec::class) {
    group = "publishing"
    description = "Deploys the Maven plugin, signed, into the staging folder for Maven Central."
    dependsOn(mavenPlugin)
    workingDir = file("maven-plugin")
    environment("JAVA_HOME", System.getProperty("java.home"))
    val windows = System.getProperty("os.name").startsWith("Windows")
    commandLine(if (windows) "mvnw.cmd" else "./mvnw", "-B", "-ntp", "-q", "-U", "deploy", "-Dinvoker.skip=true",
        "-DaltDeploymentRepository=staging::${stagingDir.toURI()}")
}
tasks.named<Delete>("clean") { delete("maven-plugin/target") }
