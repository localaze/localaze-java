rootProject.name = "localaze-java"

// The runtime, the generator and the Gradle plugin. The Maven plugin is a
// Maven build of its own in maven-plugin/; the Spring Boot starter follows
// (LZ-116, LZ-117).
include("core")
include("generator")
include("gradle-plugin")
