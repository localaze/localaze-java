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

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")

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
    // plugin's build and the plugins' sample-project tests resolve from. Maven
    // Central comes with the release (LZ-119).
    extensions.configure<PublishingExtension> {
        repositories {
            maven {
                name = "build"
                url = uri(rootProject.layout.buildDirectory.dir("m2"))
            }
        }
        publications.withType<MavenPublication>().configureEach {
            pom {
                name.set(project.name)
                description.set(provider { project.description })
                url.set("https://github.com/localaze/localaze-java")
                licenses {
                    license {
                        name.set("MIT")
                        url.set("https://opensource.org/license/mit")
                    }
                }
                developers {
                    developer {
                        name.set("Sharabiddin Ahmayev")
                        organizationUrl.set("https://localaze.com")
                    }
                }
                scm {
                    url.set("https://github.com/localaze/localaze-java")
                    connection.set("scm:git:https://github.com/localaze/localaze-java.git")
                }
            }
        }
    }
}

// The Maven plugin is a Maven build of its own (maven-plugin/pom.xml): its
// descriptor and its invoker tests are Maven's. It resolves the runtime and the
// generator from build/m2, so they are published there first, and is deployed
// there itself. Part of `check`, so `./gradlew build` builds and tests every
// artifact.
val mavenPlugin by tasks.registering(Exec::class) {
    group = "verification"
    description = "Builds the Maven plugin and runs its invoker tests against sample projects."
    dependsOn(":core:publishAllPublicationsToBuildRepository", ":generator:publishAllPublicationsToBuildRepository")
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
tasks.named<Delete>("clean") { delete("maven-plugin/target") }
