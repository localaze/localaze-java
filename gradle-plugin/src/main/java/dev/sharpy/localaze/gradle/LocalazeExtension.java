package dev.sharpy.localaze.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;

/**
 * {@code localaze { }} in a build script. The names are the Maven plugin's.
 *
 * <pre>
 * localaze {
 *     packageName = "com.example.i18n"   // default: the project's group plus .localaze
 *     version = "1.4.0"                  // the release pull fetches; omitted means the live one
 * }
 * </pre>
 */
public abstract class LocalazeExtension {

    /** @return the package of the generated {@code Localaze} class; by default the project's group plus {@code .localaze} */
    public abstract Property<String> getPackageName();

    /** @return where the pulled release is saved and generated from; by default {@code src/main/localaze} */
    public abstract DirectoryProperty getReleaseDirectory();

    /** @return the release {@code localazePull} fetches, and generation online uses; omitted means the live release */
    public abstract Property<String> getVersion();

    /** @return the platform's URL; by default {@code https://localaze.com} */
    public abstract Property<String> getBaseUrl();

    /**
     * @return the integration key. Prefer the {@code LOCALAZE_KEY} environment
     *     variable: a key in a build script is a key in the repository
     */
    public abstract Property<String> getKey();

    /** @return whether a missing translation is a warning rather than a failure; for early development only */
    public abstract Property<Boolean> getAllowGaps();

    /** @return whether {@code localazeOutdated} fails the build when a newer release is live, for a CI gate */
    public abstract Property<Boolean> getFailIfOutdated();
}
