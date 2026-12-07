package dev.sharpy.localaze.gradle;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/**
 * Generates {@code Localaze.java} and the bundled catalogs from the saved
 * release, offline, on every build. Up to date while the release and the
 * configuration are unchanged, and cacheable.
 */
@CacheableTask
public abstract class GenerateLocalaze extends DefaultTask {

    /** Creates the task; the plugin configures it. */
    public GenerateLocalaze() {
    }

    /** @return the saved-release directory */
    @Internal
    public abstract DirectoryProperty getReleaseDirectory();

    /** @return the saved release's files, which are what the output depends on */
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getReleaseFiles();

    /** @return the package of the generated class; absent when none could be derived */
    @Input
    @Optional
    public abstract Property<String> getPackageName();

    /** @return whether a missing translation is a warning */
    @Input
    public abstract Property<Boolean> getAllowGaps();

    /** @return the pinned release, used only when nothing is saved */
    @Input
    @Optional
    public abstract Property<String> getVersion();

    /** @return the platform's URL, used only when nothing is saved */
    @Input
    public abstract Property<String> getBaseUrl();

    /** @return the integration key, used only when nothing is saved; never an input, so never cached */
    @Internal
    public abstract Property<String> getKey();

    /** @return the runtime version the project depends on, compared with the plugin's */
    @Internal
    public abstract Property<String> getRuntimeVersion();

    /** @return the generated-sources root */
    @OutputDirectory
    public abstract DirectoryProperty getSourcesDirectory();

    /** @return the generated-resources root */
    @OutputDirectory
    public abstract DirectoryProperty getResourcesDirectory();

    /** @return whether the release is saved in the project, rather than fetched by an online build */
    boolean hasSavedRelease() {
        return getReleaseDirectory().isPresent() && getReleaseDirectory().file("manifest.json").get().getAsFile().isFile();
    }

    private void warnOnRuntimeMismatch() {
        String runtime;
        try {
            runtime = getRuntimeVersion().getOrNull();
        } catch (RuntimeException unresolvable) {
            // A classpath that cannot be resolved fails compilation with its own message.
            return;
        }
        String mismatch = BuildActions.runtimeMismatch(runtime);
        if (mismatch != null) getLogger().warn("Localaze: " + mismatch);
    }

    /** Generates. */
    @TaskAction
    public void generate() {
        warnOnRuntimeMismatch();
        String packageName = getPackageName().getOrNull();
        if (packageName == null) throw new GradleException("Localaze: " + BuildActions.noPackage());
        BuildActions.Online online = new BuildActions.Online(Generator.defaultTransport(), getKey().getOrNull(),
                getVersion().getOrNull(), getBaseUrl().get());
        Reports.print(BuildActions.generate(getReleaseDirectory().get().getAsFile().toPath(), packageName,
                getAllowGaps().get(), getSourcesDirectory().get().getAsFile().toPath(),
                getResourcesDirectory().get().getAsFile().toPath(), online), getLogger());
    }
}
