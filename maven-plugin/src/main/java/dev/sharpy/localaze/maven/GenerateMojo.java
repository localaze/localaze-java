package dev.sharpy.localaze.maven;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import java.io.File;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.model.Resource;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;

/**
 * Generates {@code Localaze.java} and the bundled catalogs from the saved
 * release, offline, before compilation, and adds both to the build.
 */
@Mojo(name = "generate", defaultPhase = LifecyclePhase.GENERATE_SOURCES, threadSafe = true,
        requiresDependencyResolution = ResolutionScope.COMPILE)
public class GenerateMojo extends LocalazeMojo {

    /** Creates the goal; Maven configures it. */
    public GenerateMojo() {
    }

    /** The package of the generated class. By default the project's groupId plus {@code .localaze}. */
    @Parameter(property = "localaze.packageName")
    String packageName;

    /** Where the source is written; added to the compile source roots. */
    @Parameter(defaultValue = "${project.build.directory}/generated-sources/localaze", readonly = true)
    File sourcesDirectory;

    /** Where the catalogs and the registration are written; added to the resources. */
    @Parameter(defaultValue = "${project.build.directory}/generated-resources/localaze", readonly = true)
    File resourcesDirectory;

    @Override
    public void execute() throws MojoFailureException {
        if (skip) {
            getLog().info("Localaze generation skipped.");
            return;
        }
        warnOnRuntimeMismatch();
        String name = packageName != null && !packageName.isEmpty() ? packageName : BuildActions.defaultPackage(project.getGroupId());
        if (name == null) throw new MojoFailureException("Localaze: " + BuildActions.noPackage());
        BuildActions.Online online = new BuildActions.Online(Generator.defaultTransport(), key(), version, baseUrl);
        print(BuildActions.generate(releaseDirectory.toPath(), name, allowGaps, sourcesDirectory.toPath(),
                resourcesDirectory.toPath(), online));

        project.addCompileSourceRoot(sourcesDirectory.getAbsolutePath());
        boolean registered = project.getResources().stream()
                .anyMatch(resource -> resourcesDirectory.getAbsolutePath().equals(new File(resource.getDirectory()).getAbsolutePath()));
        if (!registered) {
            Resource resource = new Resource();
            resource.setDirectory(resourcesDirectory.getAbsolutePath());
            project.addResource(resource);
        }
    }

    private void warnOnRuntimeMismatch() {
        for (Artifact artifact : project.getArtifacts()) {
            if ("com.localaze".equals(artifact.getGroupId()) && "localaze-java".equals(artifact.getArtifactId())) {
                String mismatch = BuildActions.runtimeMismatch(artifact.getBaseVersion());
                if (mismatch != null) getLog().warn(mismatch);
            }
        }
    }
}
