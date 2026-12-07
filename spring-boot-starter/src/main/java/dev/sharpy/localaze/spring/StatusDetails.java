package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeFetchStatus;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.server.LocalazeStatus;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** What the health and info endpoints show. Never the key. */
final class StatusDetails {

    private StatusDetails() {}

    /** The versions and the last refresh, for the health details. */
    static Map<String, Object> health(LocalazeRuntime runtime) {
        LocalazeStatus status = runtime.status();
        Map<String, Object> details = versions(status);
        if (!status.pending().isEmpty()) details.put("pending", status.pending());
        details.put("refreshing", status.refreshing());
        details.put("lastRefresh", refresh(status.lastRefresh()));
        return details;
    }

    /** The version built from, the version serving and the latest version seen. */
    static Map<String, Object> info(LocalazeRuntime runtime) {
        return versions(runtime.status());
    }

    private static Map<String, Object> versions(LocalazeStatus status) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("generatedFrom", status.generatedFrom());
        details.put("serving", status.serving());
        if (status.latestSeen() != null) details.put("latestSeen", status.latestSeen());
        return details;
    }

    private static Map<String, Object> refresh(LocalazeFetchStatus refresh) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("outcome", refresh.outcome().name().toLowerCase(Locale.ROOT));
        if (refresh.version() != null) details.put("version", refresh.version());
        if (refresh.detail() != null) details.put("detail", refresh.detail());
        return details;
    }
}
