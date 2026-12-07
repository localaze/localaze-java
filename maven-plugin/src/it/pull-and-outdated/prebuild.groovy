import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

// A stand-in for the read API, serving the contract's fixture release to good-key only.
def fixtures = new File(fixtureRelease)
def server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
server.createContext("/") { exchange ->
    def path = exchange.requestURI.path
    def pinned = (exchange.requestURI.query ?: "").split("&").find { it.startsWith("version=") }
    int status = 200
    String body
    if (exchange.requestHeaders.getFirst("X-Localaze-Key") != "good-key") {
        status = 401
        body = '{"detail":"A valid key is required."}'
    } else if (pinned != null && pinned != "version=1.0.0") {
        // As the real server answers a release it does not have.
        status = 404
        body = '{"detail":"No release ' + pinned.substring(8) + '."}'
    } else if (path.endsWith("/manifest")) {
        body = new File(fixtures, "manifest.json").getText("UTF-8")
    } else {
        body = new File(fixtures, "catalogs/" + path.substring(path.lastIndexOf('/') + 1) + ".json").getText("UTF-8")
    }
    byte[] bytes = body.getBytes("UTF-8")
    exchange.sendResponseHeaders(status, bytes.length)
    exchange.responseBody.withStream { it.write(bytes) }
}
server.start()
context.put("server", server)

// The build reads its base URL from .mvn/maven.config, the one place a port chosen now can reach it.
new File(basedir, ".mvn").mkdirs()
new File(basedir, ".mvn/maven.config").text = "-Dlocalaze.baseUrl=http://127.0.0.1:" + server.address.port + "\n"
true
