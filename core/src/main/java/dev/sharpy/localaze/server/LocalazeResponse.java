package dev.sharpy.localaze.server;

/**
 * What one GET returned. Never an exception: a transport that cannot reach the
 * server returns {@link #failed(String)} instead.
 *
 * @param status the HTTP status, or 0 when the request never completed
 * @param body the body, or null
 * @param etag the {@code ETag} header, or null
 * @param error why the request did not complete, or null when it did
 */
public record LocalazeResponse(int status, String body, String etag, String error) {

    /**
     * A request that never completed. Status 0 is not a real HTTP status, so it
     * cannot collide with one a server sends.
     *
     * @param error why it failed
     * @return the response
     */
    public static LocalazeResponse failed(String error) {
        return new LocalazeResponse(0, null, null, error);
    }

    boolean isOk() {
        return status == 200;
    }

    /** Nothing newer. A success: the cheap path the version-scoped ETag exists for. */
    boolean isNotModified() {
        return status == 304;
    }
}
