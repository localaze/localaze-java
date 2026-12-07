import java.util.jar.JarFile

def log = new File(basedir, "build.log").getText("UTF-8")
assert log.contains("Generated com.example.localaze.Localaze from 1.0.0 (production): 4 keys, 2 languages.")
assert !log.contains("The Localaze plugin is"): "the runtime is the plugin's version"
assert new File(basedir, "target/generated-sources/localaze/com/example/localaze/Localaze.java").isFile()

def jar = new JarFile(new File(basedir, "target/sample-1.0.jar"))
try {
    for (entry in ["localaze/az.json", "localaze/ru.json", "com/example/localaze/Localaze.class", "com/example/App.class"]) {
        assert jar.getEntry(entry) != null: entry
    }
    def services = jar.getInputStream(jar.getEntry("META-INF/services/dev.sharpy.localaze.server.LocalazeGenerated")).getText("UTF-8")
    assert services == 'com.example.localaze.Localaze$Registration\n'
} finally {
    jar.close()
}

// Run it: the typed accessors render from the bundled catalogs, and the registration is found.
def runtimeJar = new File(localRepositoryPath, "com/localaze/localaze-java").listFiles().collectMany { version ->
    version.listFiles().findAll { it.name.endsWith(".jar") && !it.name.contains("-sources") && !it.name.contains("-javadoc") }
}.first()
def java = new File(System.getProperty("java.home"), "bin/java").path
def process = [java, "-cp", new File(basedir, "target/sample-1.0.jar").path + File.pathSeparator + runtimeJar.path, "com.example.App"].execute()
def output = process.inputStream.getText("UTF-8")
assert process.waitFor() == 0: process.errorStream.text
assert output.contains("Xos geldiniz, Ayan"): output
assert output.contains("ru-ok=true"): output
assert output.contains("registrations=1"): output
assert !output.contains("diagnostic="): output
true
