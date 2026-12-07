// The runtime: what generated code and the Spring Boot starter sit on.
// No dependencies, on purpose — see CLAUDE.md.

base { archivesName.set("localaze-java") }
description = "The Localaze runtime for Java services: typed translations that update without a redeploy and never throw."

extensions.configure<PublishingExtension> {
    publications.create<MavenPublication>("maven") {
        artifactId = "localaze-java"
        from(components["java"])
    }
}
