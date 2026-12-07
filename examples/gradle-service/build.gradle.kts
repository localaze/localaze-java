// A Spring Boot 4 service in Kotlin, built by Gradle, using Localaze.

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    // Generates com.example.localaze.Localaze from src/main/localaze on every build, offline.
    id("com.localaze") version "0.4.0-SNAPSHOT"
}

group = "com.example"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

dependencies {
    implementation("com.localaze:localaze-spring-boot-starter:0.4.0-SNAPSHOT")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    runtimeOnly("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

localaze {
    // Where localazePull reads releases. LOCALAZE_BASE_URL points it at the contract's stub server in CI.
    baseUrl = providers.environmentVariable("LOCALAZE_BASE_URL").orElse("https://localaze.com")
}

tasks.test {
    useJUnitPlatform()
}
