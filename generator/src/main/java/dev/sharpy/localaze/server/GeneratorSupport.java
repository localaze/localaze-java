package dev.sharpy.localaze.server;

/**
 * Not API. The runtime's JSON reader and base-URL rule, reached by the
 * generator so the two read and refuse exactly alike.
 *
 * <p>The runtime keeps both package-private, so a service cannot come to depend
 * on them. This class sits in the runtime's package but ships in the
 * generator's jar, which only a build ever loads, always beside the runtime it
 * was built with.
 */
public final class GeneratorSupport {

    private GeneratorSupport() {}

    /**
     * @param text JSON text
     * @return the value, maps and lists all the way down, or null when the text is not one JSON value
     */
    public static Object parseJson(String text) {
        return Json.parse(text);
    }

    /**
     * @param baseUrl a base URL
     * @return null when the integration key may be sent to it, otherwise why not
     */
    public static String baseUrlProblem(String baseUrl) {
        return BaseUrl.problem(baseUrl);
    }

    /**
     * @param baseUrl a base URL
     * @return it without trailing slashes
     */
    public static String trimmedBaseUrl(String baseUrl) {
        return BaseUrl.trimmed(baseUrl);
    }
}
