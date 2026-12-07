package dev.sharpy.localaze.server;

import java.util.Map;

/**
 * One GET, with headers. The runtime never reaches for the network itself, so
 * every failure in the contract is reachable in a test with a fake.
 *
 * <p>Implementations must not throw. The runtime catches one that does anyway,
 * and reports it.
 */
@FunctionalInterface
public interface LocalazeTransport {

    /**
     * @param url the full URL
     * @param headers request headers, the integration key among them
     * @return what came back, or {@link LocalazeResponse#failed(String)}
     */
    LocalazeResponse get(String url, Map<String, String> headers);
}
