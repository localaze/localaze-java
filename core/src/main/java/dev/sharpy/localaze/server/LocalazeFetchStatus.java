package dev.sharpy.localaze.server;

/**
 * The outcome of a check for updates, and why.
 *
 * @param outcome what happened
 * @param detail the same text the diagnostic callback received, or null
 * @param version the version involved, or null
 */
public record LocalazeFetchStatus(LocalazeFetchOutcome outcome, String detail, String version) {

    /** No check yet. */
    public static final LocalazeFetchStatus IDLE = new LocalazeFetchStatus(LocalazeFetchOutcome.NONE, null, null);

    /** @return whether a catalog was taken */
    public boolean isApplied() {
        return outcome == LocalazeFetchOutcome.APPLIED;
    }

    static LocalazeFetchStatus failed(String detail) {
        return new LocalazeFetchStatus(LocalazeFetchOutcome.FAILED, detail, null);
    }
}
