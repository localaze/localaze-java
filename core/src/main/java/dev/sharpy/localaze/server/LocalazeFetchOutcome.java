package dev.sharpy.localaze.server;

/** What a check for updates did. */
public enum LocalazeFetchOutcome {
    /** Nothing has been attempted yet. */
    NONE,
    /** A catalog passed every check and was taken, as an update or by following a rollback. */
    APPLIED,
    /** The server and the service already agree, or the server answered 304. */
    UP_TO_DATE,
    /** A different version exists, and the policy does not take it. */
    REFUSED_BY_POLICY,
    /**
     * The catalog no longer fits the generated code. On a minor or patch
     * release this is a platform bug worth hearing about.
     */
    REFUSED_BY_SIGNATURE,
    /** The network, the server or the payload let us down. */
    FAILED
}
