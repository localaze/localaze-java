package dev.sharpy.localaze.gradle;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.ModuleVersionIdentifier;
import org.gradle.api.artifacts.result.DependencyResult;
import org.gradle.api.artifacts.result.ResolvedComponentResult;
import org.gradle.api.artifacts.result.ResolvedDependencyResult;
import org.gradle.api.file.Directory;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;

/**
 * {@code plugins { id("com.localaze") }}: typed Java translations generated
 * from a release saved in the project.
 *
 * <ul>
 *   <li>{@code localazePull} fetches a release into {@code src/main/localaze}
 *       and names what changed. Run it, review the diff, commit it.
 *   <li>{@code generateLocalaze} runs before {@code compileJava}, offline, and
 *       registers its source and catalogs with the main source set.
 *   <li>{@code localazeOutdated} says whether a newer release is live.
 * </ul>
 */
public final class LocalazePlugin implements Plugin<Project> {

    static final String GROUP = "localaze";

    /** Creates the plugin; Gradle applies it. */
    public LocalazePlugin() {
    }

    @Override
    public void apply(Project project) {
        LocalazeExtension extension = project.getExtensions().create("localaze", LocalazeExtension.class);
        extension.getReleaseDirectory().convention(project.getLayout().getProjectDirectory().dir(BuildActions.RELEASE_DIRECTORY));
        extension.getBaseUrl().convention(Generator.DEFAULT_BASE_URL);
        extension.getAllowGaps().convention(false);
        extension.getFailIfOutdated().convention(false);
        extension.getKey().convention(project.getProviders().environmentVariable("LOCALAZE_KEY"));
        extension.getPackageName().convention(project.provider(() -> BuildActions.defaultPackage(String.valueOf(project.getGroup()))));

        Provider<Directory> build = project.getLayout().getBuildDirectory();
        TaskProvider<GenerateLocalaze> generate = project.getTasks().register("generateLocalaze", GenerateLocalaze.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Generates typed translations from the saved Localaze release.");
            task.getReleaseDirectory().set(extension.getReleaseDirectory());
            task.getReleaseFiles().from(extension.getReleaseDirectory());
            task.getPackageName().set(extension.getPackageName());
            task.getAllowGaps().set(extension.getAllowGaps());
            task.getVersion().set(extension.getVersion());
            task.getBaseUrl().set(extension.getBaseUrl());
            task.getKey().set(extension.getKey());
            task.getSourcesDirectory().set(build.map(dir -> dir.dir("generated/sources/localaze/java/main")));
            task.getResourcesDirectory().set(build.map(dir -> dir.dir("generated/resources/localaze/main")));
            // Online generation has inputs no file records, so it is never up to date and never cached.
            task.getOutputs().upToDateWhen(self -> ((GenerateLocalaze) self).hasSavedRelease());
            task.getOutputs().cacheIf("the release is saved in the project", self -> ((GenerateLocalaze) self).hasSavedRelease());
        });

        project.getTasks().register("localazePull", PullLocalaze.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Fetches a Localaze release into the project and names what changed.");
            task.getReleaseDirectory().set(extension.getReleaseDirectory());
            task.getVersion().set(extension.getVersion());
            task.getBaseUrl().set(extension.getBaseUrl());
            task.getKey().set(extension.getKey());
            task.getAllowGaps().set(extension.getAllowGaps());
            task.doNotTrackState("It asks the server what is published");
        });

        project.getTasks().register("localazeOutdated", LocalazeOutdated.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Says whether a newer Localaze release is live than the one saved.");
            task.getReleaseDirectory().set(extension.getReleaseDirectory());
            task.getBaseUrl().set(extension.getBaseUrl());
            task.getKey().set(extension.getKey());
            task.getFailIfOutdated().set(extension.getFailIfOutdated());
            task.doNotTrackState("It asks the server what is live");
        });

        project.getPluginManager().withPlugin("java", applied -> {
            SourceSet main = project.getExtensions().getByType(SourceSetContainer.class).getByName(SourceSet.MAIN_SOURCE_SET_NAME);
            // Registered as outputs of the task, so compileJava and processResources depend on it.
            main.getJava().srcDir(generate.flatMap(GenerateLocalaze::getSourcesDirectory));
            main.getResources().srcDir(generate.flatMap(GenerateLocalaze::getResourcesDirectory));
            generate.configure(task -> task.getRuntimeVersion().set(project.getConfigurations()
                    .named(main.getRuntimeClasspathConfigurationName())
                    .flatMap(classpath -> classpath.getIncoming().getResolutionResult().getRootComponent())
                    .map(LocalazePlugin::runtimeVersion)));
        });
    }

    /** The {@code com.localaze:localaze-java} version in a resolved graph, or null. */
    static String runtimeVersion(ResolvedComponentResult root) {
        Deque<ResolvedComponentResult> pending = new ArrayDeque<>();
        Set<ResolvedComponentResult> seen = new HashSet<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            ResolvedComponentResult component = pending.poll();
            if (!seen.add(component)) continue;
            ModuleVersionIdentifier id = component.getModuleVersion();
            if (id != null && "com.localaze".equals(id.getGroup()) && "localaze-java".equals(id.getName())) {
                return id.getVersion();
            }
            for (DependencyResult dependency : component.getDependencies()) {
                if (dependency instanceof ResolvedDependencyResult resolved) pending.add(resolved.getSelected());
            }
        }
        return null;
    }
}
