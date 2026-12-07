package dev.sharpy.localaze.server;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Which base URLs the integration key may be sent to: {@code https}, or plain
 * {@code http} only to a host that never leaves the machine. The key travels in
 * a header on every request, so a cleartext URL would hand it, and the
 * catalogs, to anyone on the path.
 *
 * <p>See {@code contract/runtime-contract.md} section 6.
 */
final class BaseUrl {

    private BaseUrl() {}

    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "::1", "10.0.2.2");

    /** Null when {@code baseUrl} may be used; otherwise why not. */
    static String problem(String baseUrl) {
        URI uri;
        try {
            uri = new URI(baseUrl);
        } catch (Exception notAUrl) {
            return "baseUrl \"" + baseUrl + "\" is not a URL";
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        if (host.isEmpty() || !("https".equals(scheme) || "http".equals(scheme))) {
            return "baseUrl \"" + baseUrl + "\" is not an http or https URL";
        }
        if ("http".equals(scheme) && !LOOPBACK.contains(host)) {
            return "baseUrl \"" + baseUrl + "\" must use https; plain http is allowed only for "
                    + "localhost, 127.0.0.1, ::1 and 10.0.2.2";
        }
        return null;
    }

    /** Every trailing slash removed, and nothing else normalised. */
    static String trimmed(String baseUrl) {
        String url = baseUrl;
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }
}
