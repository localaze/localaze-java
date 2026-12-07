import groovy.io.FileType

context.get("server")?.stop(0)
def log = new File(basedir, "build.log").getText("UTF-8")
assert log.contains("First pull: 1.0.0 (production), 4 keys in az, ru.")
assert log.contains("Up to date: the saved release is the live 1.0.0.")
assert log.contains("Generated com.example.localaze.Localaze from 1.0.0")
assert new File(basedir, "src/main/localaze/manifest.json").getText("UTF-8") == new File(fixtureRelease, "manifest.json").getText("UTF-8")

// The key is never written, into the project or the build output. The
// harness's own files name it, and are the only ones allowed to.
def harness = ["invoker.properties", "prebuild.groovy", "verify.groovy"] as Set
basedir.eachFileRecurse(FileType.FILES) { file ->
    if (!harness.contains(file.name)) assert !file.getText("ISO-8859-1").contains("good-key"): file.path
}
true
