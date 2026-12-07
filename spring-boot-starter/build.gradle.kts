// The Spring Boot starter (LZ-116, LZ-117): one jar for Boot 3 and Boot 4.
//
// Everything is compiled against the newest Boot 3 except the one class whose
// package Boot 4 moved, the health indicator, which has a source set of its own
// compiled against Boot 4. Both go into the same jar; each is switched on by
// the class its line has.
//
// Spring is compileOnly: the service brings its own Boot, so the starter adds
// nothing to its dependencies but the runtime, which has none.
//
// The same tests run on both lines: `test` on Boot 3, `testBoot4` on Boot 4.

plugins {
    `java-library`
}

base { archivesName.set("localaze-spring-boot-starter") }
description = "Localaze for Spring Boot 3 and 4: the generated translations as a bean, one language per request shared with Spring MVC, and nothing that can stop the service."

val boot3 = "3.5.16"
val boot4 = "4.2.0"

val boot4Main: SourceSet = sourceSets.create("boot4") {
    compileClasspath += sourceSets.main.get().output
}

val generator: Configuration by configurations.creating

dependencies {
    api(project(":core"))

    compileOnly(platform("org.springframework.boot:spring-boot-dependencies:$boot3"))
    compileOnly("org.springframework.boot:spring-boot-autoconfigure")
    compileOnly("org.springframework.boot:spring-boot-actuator")
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("org.springframework:spring-test")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
    compileOnly("io.micrometer:micrometer-core")
    // Annotations on Spring's own classes. Without them javac warns, and warnings fail the build.
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")
    compileOnly("com.fasterxml.jackson.core:jackson-annotations")
    annotationProcessor(platform("org.springframework.boot:spring-boot-dependencies:$boot3"))
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    "boot4CompileOnly"(platform("org.springframework.boot:spring-boot-dependencies:$boot4"))
    "boot4CompileOnly"("org.springframework.boot:spring-boot-autoconfigure")
    "boot4CompileOnly"("org.springframework.boot:spring-boot-health")
    "boot4CompileOnly"("com.fasterxml.jackson.core:jackson-annotations")
    "boot4CompileOnly"(project(":core"))

    generator(project(":generator"))
}

tasks.named<JavaCompile>("compileJava") {
    // The configuration processor leaves most annotations unclaimed, which -Xlint:processing reports.
    options.compilerArgs.add("-Xlint:-processing")
    // Gradle keeps resources apart from classes, so the processor is told where the extra metadata is.
    val resources = file("src/main/resources")
    inputs.dir(resources)
    options.compilerArgs.add("-Aorg.springframework.boot.configurationprocessor.additionalMetadataLocations=$resources")
}

tasks.named<Jar>("jar") { from(boot4Main.output) }
tasks.named<Jar>("sourcesJar") { from(boot4Main.allSource) }

// The sample service the tests start: the contract's fixture release, generated
// as the Maven and Gradle plugins generate it, registration included.
val generatedTest = layout.buildDirectory.dir("generated/localaze-test")
val generateTestLocalaze by tasks.registering(JavaExec::class) {
    val fixtures = rootProject.file("contract/fixtures")
    val output = generatedTest
    classpath = generator
    mainClass.set("dev.sharpy.localaze.generator.Main")
    inputs.files(fixtures.resolve("manifest.json"), fixtures.resolve("catalogs"))
    outputs.dir(output)
    args(
        "--manifest", fixtures.resolve("manifest.json").absolutePath,
        "--catalogs", fixtures.resolve("catalogs").absolutePath,
        "--package", "com.example.app.localaze",
        "--out", output.get().file("java/com/example/app/localaze/Localaze.java").asFile.absolutePath,
        "--assets", output.get().dir("resources/localaze").asFile.absolutePath,
    )
    doLast {
        val services = output.get().file("resources/META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated").asFile
        services.parentFile.mkdirs()
        services.writeText("com.example.app.localaze.Localaze\$Registration\n")
    }
}

testing {
    suites {
        val test by getting(JvmTestSuite::class) {
            sources {
                java.srcDirs("src/testBoot3/java", generatedTest.map { it.dir("java") })
                resources.srcDir(generatedTest.map { it.dir("resources") })
            }
            dependencies {
                implementation(project())
                implementation(platform("org.springframework.boot:spring-boot-dependencies:$boot3"))
                implementation("org.springframework.boot:spring-boot-starter-web")
                implementation("org.springframework.boot:spring-boot-starter-actuator")
                implementation("org.springframework.boot:spring-boot-starter-test")
            }
        }
        register<JvmTestSuite>("testBoot4") {
            sources {
                java.setSrcDirs(listOf("src/test/java", "src/testBoot4/java", generatedTest.map { it.dir("java") }))
                resources.setSrcDirs(listOf("src/test/resources", generatedTest.map { it.dir("resources") }))
            }
            dependencies {
                implementation(project())
                implementation(platform("org.springframework.boot:spring-boot-dependencies:$boot4"))
                implementation("org.springframework.boot:spring-boot-starter-webmvc")
                implementation("org.springframework.boot:spring-boot-starter-actuator")
                implementation("org.springframework.boot:spring-boot-starter-test")
                implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
                runtimeOnly("org.junit.platform:junit-platform-launcher")
            }
            targets.all { testTask.configure { shouldRunAfter(test) } }
        }
    }
}
listOf("compileTestJava", "compileTestBoot4Java", "processTestResources", "processTestBoot4Resources").forEach {
    tasks.named(it) { dependsOn(generateTestLocalaze) }
}
tasks.named("check") { dependsOn(testing.suites.named("testBoot4")) }

extensions.configure<PublishingExtension> {
    publications.create<MavenPublication>("maven") {
        artifactId = "localaze-spring-boot-starter"
        from(components["java"])
    }
}

// LZ-116: the starter adds nothing beyond the runtime, which has no dependencies.
// No JSON library, no Kotlin, no HTTP client, and not Spring itself, which the
// service already has at the version it chose.
val verifyPom by tasks.registering {
    group = "verification"
    description = "Fails when the published POM depends on anything but the runtime."
    val pom = tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication")
    dependsOn(pom)
    val file = pom.map { it.destination }
    doLast {
        val dependencies = file.get().readText().substringAfter("<dependencies>", "").substringBefore("</dependencies>")
        val artifacts = Regex("<artifactId>([^<]+)</artifactId>").findAll(dependencies).map { it.groupValues[1] }.toList()
        check(artifacts == listOf("localaze-java")) { "The starter's POM depends on $artifacts; it may depend on localaze-java only." }
    }
}
tasks.named("check") { dependsOn(verifyPom) }
