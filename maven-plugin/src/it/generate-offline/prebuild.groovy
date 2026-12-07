import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

// The contract's fixture release, saved as localaze:pull would save it.
def from = Paths.get(fixtureRelease)
def to = basedir.toPath().resolve("src/main/localaze")
Files.createDirectories(to.resolve("catalogs"))
Files.copy(from.resolve("manifest.json"), to.resolve("manifest.json"), StandardCopyOption.REPLACE_EXISTING)
for (language in ["az", "ru"]) {
    Files.copy(from.resolve("catalogs/" + language + ".json"), to.resolve("catalogs/" + language + ".json"), StandardCopyOption.REPLACE_EXISTING)
}
true
