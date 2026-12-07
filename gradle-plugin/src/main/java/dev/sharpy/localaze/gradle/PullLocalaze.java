package dev.sharpy.localaze.gradle;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * Fetches a release and saves it into the project, naming what changed
 * against the release saved before. Asks the server every time.
 */
@DisableCachingByDefault(because = "It asks the server what is published")
public abstract class PullLocalaze extends DefaultTask {

    /** Creates the task; the plugin configures it. */
    public PullLocalaze() {
    }

    /** @return where the release is saved */
    @Internal
    public abstract DirectoryProperty getReleaseDirectory();

    /** @return the release to fetch, or absent for the live one */
    @Internal
    public abstract Property<String> getVersion();

    /** @return the platform's URL */
    @Internal
    public abstract Property<String> getBaseUrl();

    /** @return the integration key; never written anywhere */
    @Internal
    public abstract Property<String> getKey();

    /** @return whether a missing translation is a warning */
    @Internal
    public abstract Property<Boolean> getAllowGaps();

    /** Pulls. */
    @TaskAction
    public void pull() {
        Reports.print(BuildActions.pull(Generator.defaultTransport(), getKey().getOrNull(), getVersion().getOrNull(),
                getBaseUrl().get(), getAllowGaps().get(), getReleaseDirectory().get().getAsFile().toPath()), getLogger());
    }
}
