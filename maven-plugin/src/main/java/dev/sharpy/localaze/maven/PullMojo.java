package dev.sharpy.localaze.maven;

import dev.sharpy.localaze.generator.BuildActions;
import dev.sharpy.localaze.generator.Generator;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code mvn localaze:pull}: fetches a release, saves it into the project, and
 * names what changed against the release saved before. Review the diff, then
 * commit it; builds generate from it offline.
 */
@Mojo(name = "pull", threadSafe = true)
public class PullMojo extends LocalazeMojo {

    /** Creates the goal; Maven configures it. */
    public PullMojo() {
    }

    @Override
    public void execute() throws MojoFailureException {
        if (skip) return;
        print(BuildActions.pull(Generator.defaultTransport(), key(), version, baseUrl, allowGaps, releaseDirectory.toPath()));
    }
}
