package dev.sharpy.localaze.maven;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/** {@code mvn localaze:outdated}: whether a newer release is live than the one saved. */
@Mojo(name = "outdated", threadSafe = true)
public class OutdatedMojo extends LocalazeMojo {

    /** Creates the goal; Maven configures it. */
    public OutdatedMojo() {
    }

    /** Whether a newer live release fails the build, for a CI gate. */
    @Parameter(property = "localaze.failIfOutdated", defaultValue = "false")
    boolean failIfOutdated;

    @Override
    public void execute() throws MojoFailureException {
        if (skip) return;
        print(BuildActions.outdated(Generator.defaultTransport(), key(), baseUrl, releaseDirectory.toPath(), failIfOutdated));
    }
}
