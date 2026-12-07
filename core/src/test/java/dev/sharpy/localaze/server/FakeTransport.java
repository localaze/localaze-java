package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The read API, in memory, recording every request. */
final class FakeTransport implements LocalazeTransport {

    record Request(String url, Map<String, String> headers) {}

    private static final Pattern TRANSLATIONS = Pattern.compile("/api/v1/read/translations/([^?]+)\\?.*version=([^&]+)");

    final List<Request> requests = new CopyOnWriteArrayList<>();
    final Map<String, LocalazeResponse> catalogs = new ConcurrentHashMap<>();
    volatile LocalazeResponse version = ok("{\"version\":\"1.0.0\"}");
    volatile RuntimeException thrown;

    static LocalazeResponse ok(String body) {
        return new LocalazeResponse(200, body, null, null);
    }

    FakeTransport live(String live) {
        version = ok("{\"version\":\"" + live + "\"}");
        return this;
    }

    FakeTransport serve(String language, String body) {
        catalogs.put(language, new LocalazeResponse(200, body, "\"" + language + "-" + body.hashCode() + "\"", null));
        return this;
    }

    /** Every language at {@code version}: ru from {@code ru}, az re-versioned from its fixture. */
    FakeTransport release(String version, String ru) {
        live(version);
        serve("ru", ru);
        serve("az", Fixtures.catalog("catalogs/az.json", version));
        return this;
    }

    @Override
    public LocalazeResponse get(String url, Map<String, String> headers) {
        requests.add(new Request(url, Map.copyOf(headers)));
        if (thrown != null) throw thrown;
        if (url.endsWith("/api/v1/read/version")) return version;
        Matcher matcher = TRANSLATIONS.matcher(url);
        if (!matcher.find()) return new LocalazeResponse(404, "{}", null, null);
        LocalazeResponse response = catalogs.get(matcher.group(1));
        return response != null ? response : new LocalazeResponse(404, "{}", null, null);
    }

    List<String> urls() {
        return requests.stream().map(Request::url).toList();
    }

    long catalogRequests() {
        return requests.stream().filter(r -> r.url().contains("/translations/")).count();
    }
}
