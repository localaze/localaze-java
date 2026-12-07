package dev.sharpy.localaze.server;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Asking which version is live, and downloading, checking and caching one
 * language's catalog of a version already accepted.
 *
 * <p>Nothing here throws. The order is fixed by the contract: version, then
 * download pinned to the accepted version, then the version match, then the
 * signature, then persist. Nothing is written before the signature passes.
 * See {@code contract/runtime-contract.md} sections 5, 6 and 8.
 */
final class Updater {

    record Fetched(Catalog catalog, LocalazeFetchStatus status) {}

    private final LocalazeConfig config;
    private final LocalazeSignature signature;
    private final Diagnostics diagnostics;
    private final LocalazeTransport transport;
    private final LocalazeStorage storage;
    private final boolean caching;

    /** Per language. The server's ETag is version-scoped, so a rollback returns the earlier tag. */
    private final Map<String, String> etags = new ConcurrentHashMap<>();

    Updater(LocalazeConfig config, LocalazeSignature signature, Diagnostics diagnostics,
            LocalazeTransport transport, LocalazeStorage storage, boolean caching) {
        this.config = config;
        this.signature = signature;
        this.diagnostics = diagnostics;
        this.transport = transport;
        this.storage = storage;
        this.caching = caching;
    }

    /**
     * What the key serves now, or null. A non-200 is reported with its status:
     * a 401 is a wrong key, and without the status it reads like a quiet network.
     */
    String currentVersion() {
        String path = "/api/v1/read/version";
        LocalazeResponse response = get(path, null);
        if (response == null) return null;
        if (!response.isOk()) {
            diagnostics.report(path + " returned " + response.status());
            return null;
        }
        String version = Json.stringField(response.body(), "version");
        if (version == null) diagnostics.report(path + " carried no version");
        return version;
    }

    /** One language's catalog of {@code accepted}, checked. A null catalog means nothing was taken. */
    Fetched fetch(String language, String accepted) {
        String path = "/api/v1/read/translations/" + language + "?format=resolved&version=" + accepted;
        LocalazeResponse response = get(path, etags.get(language));
        if (response == null) return failed("The " + language + " catalog could not be fetched");
        if (response.isNotModified()) {
            return new Fetched(null, new LocalazeFetchStatus(LocalazeFetchOutcome.UP_TO_DATE, "not modified", accepted));
        }
        if (!response.isOk()) return failed(path + " returned " + response.status());

        Catalog catalog = Catalog.parse(response.body());
        if (catalog == null || catalog.isEmpty()) {
            return failed("The " + language + " catalog had no readable messages");
        }
        // The policy accepted a version, not whatever came back.
        if (!catalog.version().equals(accepted)) {
            String arrived = Json.stringField(response.body(), "version");
            return failed("The " + language + " catalog " + (arrived == null ? "has no version" : "is version " + arrived)
                    + ", not the " + accepted + " the update policy accepted; not applied");
        }
        // Belt and braces: the platform guarantees a minor or patch release is
        // compatible, so a refusal here is a platform bug worth hearing about.
        List<String> problems = signature.incompatibilities(catalog);
        if (!problems.isEmpty()) {
            String detail = "The " + language + " catalog " + catalog.version() + " is not compatible: "
                    + String.join(", ", problems);
            diagnostics.report(detail);
            return new Fetched(null, new LocalazeFetchStatus(LocalazeFetchOutcome.REFUSED_BY_SIGNATURE, detail, catalog.version()));
        }
        if (response.etag() != null) etags.put(language, response.etag());
        boolean persisted = !caching || persist(language, response.body());
        return new Fetched(catalog, new LocalazeFetchStatus(LocalazeFetchOutcome.APPLIED,
                persisted ? null : "applied until restart, not cached", catalog.version()));
    }

    private Fetched failed(String detail) {
        diagnostics.report(detail);
        return new Fetched(null, LocalazeFetchStatus.failed(detail));
    }

    private boolean persist(String language, String body) {
        try {
            boolean written = storage.writeCache(CacheKey.of(config.baseUrl(), config.apiKey(), language), body);
            if (!written) diagnostics.report("Could not cache the " + language + " catalog; it applies until restart");
            return written;
        } catch (RuntimeException failed) {
            diagnostics.report("Could not cache the " + language + " catalog", failed.toString());
            return false;
        }
    }

    private LocalazeResponse get(String path, String etag) {
        String problem = BaseUrl.problem(config.baseUrl());
        if (problem != null) {
            diagnostics.report(problem);
            return null;
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Localaze-Key", config.apiKey());
        headers.put("Accept", "application/json");
        if (etag != null) headers.put("If-None-Match", etag);
        try {
            LocalazeResponse response = transport.get(BaseUrl.trimmed(config.baseUrl()) + path, headers);
            if (response == null) {
                diagnostics.report(path + " returned nothing");
                return null;
            }
            if (response.error() != null) {
                diagnostics.report(path + " failed", response.error());
                return null;
            }
            if (response.isOk() && response.body() == null) {
                diagnostics.report(path + " returned 200 with no body");
                return null;
            }
            return response;
        } catch (RuntimeException thrown) {
            // A transport is told not to throw. One supplied by a service might.
            diagnostics.report(path + " threw", thrown.toString());
            return null;
        }
    }
}
