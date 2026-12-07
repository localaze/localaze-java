package dev.sharpy.localaze.maven;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import java.io.File;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/** What every goal takes. The names are the Gradle plugin's. */
abstract class LocalazeMojo extends AbstractMojo {

    /** The project being built. */
    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    MavenProject project;

    /** Where the pulled release is saved and generated from. */
    @Parameter(property = "localaze.releaseDirectory", defaultValue = "${project.basedir}/" + BuildActions.RELEASE_DIRECTORY)
    File releaseDirectory;

    /**
     * The release pull fetches, and generation online uses. Omitted means the environment's live release.
     * On the command line it is {@code -Dlocalaze.release}: {@code localaze.version} is what a project
     * names the SDK's own version, and would be read as a release.
     */
    @Parameter(property = "localaze.release")
    String version;

    /** The platform's URL. */
    @Parameter(property = "localaze.baseUrl", defaultValue = Generator.DEFAULT_BASE_URL)
    String baseUrl;

    /**
     * The integration key. Prefer the {@code LOCALAZE_KEY} environment variable:
     * a key in a POM is a key in the repository, and one on the command line
     * shows in the process list.
     */
    @Parameter(property = "localaze.key")
    String key;

    /** Whether a missing translation is a warning rather than a failure. For early development only. */
    @Parameter(property = "localaze.allowGaps", defaultValue = "false")
    boolean allowGaps;

    /** Skips the goal. */
    @Parameter(property = "localaze.skip", defaultValue = "false")
    boolean skip;

    /** @return the key from the configuration, or else {@code LOCALAZE_KEY} */
    String key() {
        return Generator.resolveKey(key, System.getenv("LOCALAZE_KEY"));
    }

    /** Prints a report through Maven's log, and fails the build when it failed. */
    void print(BuildActions.Report report) throws MojoFailureException {
        for (String line : report.info()) getLog().info(line);
        for (String line : report.warnings()) getLog().warn(line);
        if (report.failed()) {
            for (String problem : report.problems()) getLog().error(problem);
            throw new MojoFailureException("Localaze:\n  - " + String.join("\n  - ", report.problems()));
        }
    }
}
