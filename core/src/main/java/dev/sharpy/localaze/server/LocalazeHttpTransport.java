package dev.sharpy.localaze.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The default transport: one bounded GET over the JDK's
 * {@link HttpURLConnection}, which honours the JVM's proxy settings
 * ({@code https.proxyHost} and the rest), as a server behind an outbound proxy
 * needs.
 *
 * <p>Three bounds, each against a hostile or intercepted server:
 *
 * <ul>
 *   <li><b>Redirects stay on one origin.</b> The JDK would follow a redirect to
 *       another host and resend every header, the key included. Here one is
 *       followed only to the same scheme, host and port, at most five times.
 *   <li><b>The body is capped</b> at 5 MiB, refused by {@code Content-Length}
 *       before reading, and abandoned the moment a read crosses the cap.
 *   <li><b>The timeout covers the whole request</b>, body included. A read
 *       timeout alone is per read, and a server trickling a byte a second
 *       would never trip it.
 * </ul>
 *
 * <p>Never throws. See {@code contract/runtime-contract.md} section 6.
 */
public final class LocalazeHttpTransport implements LocalazeTransport {

    static final int MAX_BODY_BYTES = 5 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;

    private static final ExecutorService WORKERS = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "localaze-http");
        thread.setDaemon(true);
        return thread;
    });

    private final long timeoutMillis;
    private final int maxBytes;

    /** @param timeout covers connecting, the headers and the whole body */
    public LocalazeHttpTransport(Duration timeout) {
        this(timeout, MAX_BODY_BYTES);
    }

    LocalazeHttpTransport(Duration timeout, int maxBytes) {
        this.timeoutMillis = Math.max(1, timeout.toMillis());
        this.maxBytes = maxBytes;
    }

    @Override
    public LocalazeResponse get(String url, Map<String, String> headers) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        String timedOut = "timed out after " + timeoutMillis + "ms";
        Future<LocalazeResponse> request;
        try {
            request = WORKERS.submit(() -> fetch(url, headers, deadline, timedOut));
        } catch (RuntimeException refused) {
            return LocalazeResponse.failed(refused.toString());
        }
        try {
            return request.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            request.cancel(true);
            return LocalazeResponse.failed(timedOut);
        } catch (InterruptedException interrupted) {
            request.cancel(true);
            Thread.currentThread().interrupt();
            return LocalazeResponse.failed("interrupted");
        } catch (Exception failed) {
            request.cancel(true);
            Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
            return LocalazeResponse.failed(cause.toString());
        }
    }

    private static long remaining(long deadline) {
        return TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
    }

    private LocalazeResponse fetch(String url, Map<String, String> headers, long deadline, String timedOut) {
        URL target;
        try {
            target = new URL(url);
        } catch (IOException | RuntimeException notAUrl) {
            return LocalazeResponse.failed("not a URL: " + url);
        }
        int redirects = 0;
        while (true) {
            long remaining = remaining(deadline);
            if (remaining <= 0) return LocalazeResponse.failed(timedOut);
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) target.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("GET");
                int bound = (int) Math.min(Integer.MAX_VALUE, remaining);
                connection.setConnectTimeout(bound);
                connection.setReadTimeout(bound);
                for (Map.Entry<String, String> header : headers.entrySet()) {
                    connection.setRequestProperty(header.getKey(), header.getValue());
                }

                int status = connection.getResponseCode();
                String etag = connection.getHeaderField("ETag");

                if (status >= 300 && status <= 399 && status != HttpURLConnection.HTTP_NOT_MODIFIED) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) return new LocalazeResponse(status, null, etag, null);
                    URL next = new URL(target, location);
                    if (!origin(next).equals(origin(target))) {
                        return LocalazeResponse.failed("refused a redirect from " + origin(target)
                                + " to another origin, " + origin(next));
                    }
                    if (++redirects > MAX_REDIRECTS) {
                        return LocalazeResponse.failed("more than " + MAX_REDIRECTS + " redirects");
                    }
                    target = next;
                    continue;
                }
                // A 304 has no body, and reading one would wait for the timeout
                // instead of returning the cheap answer the ETag bought.
                if (status == HttpURLConnection.HTTP_NOT_MODIFIED) return new LocalazeResponse(status, null, etag, null);
                if (connection.getContentLengthLong() > maxBytes) return LocalazeResponse.failed(tooLarge());

                InputStream stream = status >= 200 && status <= 299
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                if (stream == null) return new LocalazeResponse(status, null, etag, null);
                try (InputStream in = stream) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[16 * 1024];
                    int count;
                    while ((count = in.read(buffer)) >= 0) {
                        if (out.size() + count > maxBytes) return LocalazeResponse.failed(tooLarge());
                        if (remaining(deadline) <= 0 || Thread.currentThread().isInterrupted()) {
                            return LocalazeResponse.failed(timedOut);
                        }
                        out.write(buffer, 0, count);
                    }
                    return new LocalazeResponse(status, out.toString(StandardCharsets.UTF_8), etag, null);
                }
            } catch (IOException | RuntimeException failed) {
                return LocalazeResponse.failed(remaining(deadline) <= 0 ? timedOut : failed.toString());
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
    }

    private String tooLarge() {
        return "the response body is larger than " + maxBytes / (1024 * 1024) + " MiB";
    }

    /** Scheme, host and effective port: what decides whether a redirect may be followed. */
    static String origin(URL url) {
        int port = url.getPort() == -1 ? url.getDefaultPort() : url.getPort();
        return url.getProtocol().toLowerCase(Locale.ROOT) + "://" + url.getHost().toLowerCase(Locale.ROOT) + ":" + port;
    }

    @Override
    public String toString() {
        return "LocalazeHttpTransport(timeout=" + timeoutMillis + "ms)";
    }
}
