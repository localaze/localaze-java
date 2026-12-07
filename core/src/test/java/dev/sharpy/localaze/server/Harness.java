package dev.sharpy.localaze.server;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** One runtime under test, with every seam faked and every diagnostic kept. */
final class Harness {

    final FakeTransport transport = new FakeTransport();
    final MemoryStorage storage = MemoryStorage.bundled();
    final FakeScheduler scheduler = new FakeScheduler();
    final List<String> diagnostics = new CopyOnWriteArrayList<>();
    final LocalazeConfig.Builder config = LocalazeConfig.builder("demo-key")
            .transport(transport)
            .storage(storage)
            .onDiagnostic((message, error) -> diagnostics.add(error == null ? message : message + " (" + error + ")"));
    LocalazeRelease release = Fixtures.release();
    double random = 0.5;

    LocalazeRuntime runtime() {
        return new LocalazeRuntime(release, config.build(), scheduler, () -> random);
    }

    boolean reported(String fragment) {
        return diagnostics.stream().anyMatch(d -> d.contains(fragment));
    }

    String cacheKey(String language) {
        return CacheKey.of(LocalazeConfig.DEFAULT_BASE_URL, "demo-key", language);
    }

    /** What the generated class for the fixture project would be. */
    static final class Messages {
        private final LocalazeMessages messages;

        Messages(LocalazeMessages messages) {
            this.messages = messages;
        }

        static Messages of(LocalazeRuntime runtime) {
            return new Messages(LocalazeMessages.of(runtime));
        }

        Messages forLocale(String locale) {
            return messages.forLocale(locale, Messages::new);
        }

        String language() {
            return messages.language();
        }

        String authSignOut() {
            return messages.render("auth.sign_out");
        }

        String authWelcome(String name) {
            return messages.render("auth.welcome", "name", name);
        }

        String billingDue(Instant when) {
            return messages.render("billing.due", "when", when);
        }

        String inboxUnread(Number count) {
            return messages.select("inbox.unread", count, "count", count);
        }

        /** A row of fixtures/expected-renders.json, through the accessor its key generates. */
        String render(String key, Map<String, Object> args) {
            return switch (key) {
                case "auth.sign_out" -> authSignOut();
                case "auth.welcome" -> authWelcome((String) args.get("name"));
                case "billing.due" -> billingDue(Instant.parse((String) args.get("when")));
                case "inbox.unread" -> inboxUnread((Number) args.get("count"));
                default -> throw new AssertionError("no accessor for " + key);
            };
        }
    }
}
