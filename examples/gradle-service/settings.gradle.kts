// The SDK as this repository builds it (../../gradlew publishAllPublicationsToBuildRepository).
// A service resolves it from the Gradle Plugin Portal and Maven Central and leaves both local repositories out.
pluginManagement {
    repositories {
        maven { url = uri("../../build/m2") }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven { url = uri("../../build/m2") }
        mavenCentral()
    }
}

rootProject.name = "gradle-service"
