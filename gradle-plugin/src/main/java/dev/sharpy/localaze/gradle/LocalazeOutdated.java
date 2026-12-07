package dev.sharpy.localaze.gradle;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** Compares the saved release with the environment's live one; fails only when configured to. */
@DisableCachingByDefault(because = "It asks the server what is live")
public abstract class LocalazeOutdated extends DefaultTask {

    /** Creates the task; the plugin configures it. */
    public LocalazeOutdated() {
    }

    /** @return the saved-release directory */
    @Internal
    public abstract DirectoryProperty getReleaseDirectory();

    /** @return the platform's URL */
    @Internal
    public abstract Property<String> getBaseUrl();

    /** @return the integration key */
    @Internal
    public abstract Property<String> getKey();

    /** @return whether a newer live release fails the build */
    @Internal
    public abstract Property<Boolean> getFailIfOutdated();

    /** Checks. */
    @TaskAction
    public void check() {
        Reports.print(BuildActions.outdated(Generator.defaultTransport(), getKey().getOrNull(), getBaseUrl().get(),
                getReleaseDirectory().get().getAsFile().toPath(), getFailIfOutdated().get()), getLogger());
    }
}
