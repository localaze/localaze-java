package dev.sharpy.localaze.server;

/**
 * One language's content at one moment, immutable. The runtime replaces it
 * whole, so a reader on another thread sees the old state or the new one and
 * never waits for a writer.
 *
 * <p>Lookups go per key from the highest level that has the key: applied,
 * cached, bundled, then compiled-in. A partial or stale catalog therefore
 * degrades key by key rather than wholly. See
 * {@code contract/runtime-contract.md} section 7.
 */
record LanguageState(Catalog applied, Catalog cached, Catalog bundled, Catalog compiledIn, Catalog pending) {

    String version() {
        if (applied != null) return applied.version();
        if (cached != null) return cached.version();
        if (bundled != null) return bundled.version();
        return compiledIn.version();
    }

    /** The version an update is judged against: a held-back catalog counts as held. */
    String heldVersion() {
        return pending != null ? pending.version() : version();
    }

    Catalog.Message lookup(String key) {
        Catalog.Message message;
        if (applied != null && (message = applied.messages().get(key)) != null) return message;
        if (cached != null && (message = cached.messages().get(key)) != null) return message;
        if (bundled != null && (message = bundled.messages().get(key)) != null) return message;
        return compiledIn.messages().get(key);
    }

    LanguageState withApplied(Catalog catalog) {
        return new LanguageState(catalog, cached, bundled, compiledIn, null);
    }

    LanguageState withPending(Catalog catalog) {
        return new LanguageState(applied, cached, bundled, compiledIn, catalog);
    }
}
