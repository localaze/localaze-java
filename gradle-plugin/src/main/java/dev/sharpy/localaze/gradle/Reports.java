package dev.sharpy.localaze.gradle;

import dev.sharpy.localaze.generator.BuildActions;
import org.gradle.api.GradleException;
import org.gradle.api.logging.Logger;

/** Prints a {@link BuildActions.Report} through Gradle's logger, and fails the task when it failed. */
final class Reports {

    private Reports() {}

    static void print(BuildActions.Report report, Logger logger) {
        for (String line : report.info()) logger.lifecycle(line);
        for (String line : report.warnings()) logger.warn("Localaze: " + line);
        if (report.failed()) {
            throw new GradleException("Localaze:\n  - " + String.join("\n  - ", report.problems()));
        }
    }
}
