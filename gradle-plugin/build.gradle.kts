// The Gradle plugin `com.localaze`: pull a release into the project, generate
// from it on every build, and check whether it is outdated. The work is the
// generator's BuildActions, shared with the Maven plugin, so both behave alike.

plugins {
    `java-gradle-plugin`
}

base { archivesName.set("localaze-gradle-plugin") }
description = "The Localaze Gradle plugin: typed Java translations generated from a saved release on every build."

dependencies {
    "implementation"(project(":generator"))
}

gradlePlugin {
    website.set("https://github.com/localaze/localaze-java")
    vcsUrl.set("https://github.com/localaze/localaze-java")
    plugins {
        create("localaze") {
            id = "com.localaze"
            implementationClass = "dev.sharpy.localaze.gradle.LocalazePlugin"
            displayName = "Localaze"
            description = "Typed Java translations from a Localaze release: pull, generate and outdated."
            tags.set(listOf("localaze", "i18n", "translations", "codegen"))
        }
    }
}

tasks.withType<Test>().configureEach {
    // The sample projects resolve the runtime from the build's own repository.
    dependsOn(":core:publishAllPublicationsToBuildRepository")
    systemProperty("localaze.repository", rootProject.layout.buildDirectory.dir("m2").get().asFile.absolutePath)
    systemProperty("localaze.version", project.version.toString())
}

// java-gradle-plugin publishes under the project's name; the plugin's artifact is
// localaze-gradle-plugin, which the marker com.localaze.gradle.plugin then names.
extensions.configure<PublishingExtension> {
    publications.withType<MavenPublication>().configureEach {
        if (name == "pluginMaven") artifactId = "localaze-gradle-plugin"
    }
}
