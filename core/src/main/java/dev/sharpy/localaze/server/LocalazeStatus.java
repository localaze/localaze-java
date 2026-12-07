package dev.sharpy.localaze.server;

import java.util.Map;

/**
 * What the runtime is doing, for a health or info endpoint. Informational
 * only: an outage of the translation service means stale strings, never an
 * unhealthy service. See {@code contract/runtime-contract.md} section 14.5.
 *
 * @param generatedFrom the release the code was generated from
 * @param serving each language's version currently rendering
 * @param pending each language's version taken and waiting for {@link LocalazeRuntime#applyPending()}
 * @param latestSeen the live version the server last reported, or null
 * @param lastRefresh the outcome of the last check for updates, across languages
 * @param languages the outcome of the last check, per language
 * @param refreshing whether checks run in the background
 */
public record LocalazeStatus(
        String generatedFrom,
        Map<String, String> serving,
        Map<String, String> pending,
        String latestSeen,
        LocalazeFetchStatus lastRefresh,
        Map<String, LocalazeFetchStatus> languages,
        boolean refreshing) {}
