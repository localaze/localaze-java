package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Everything generated code knows about the release it was generated from:
 * its languages, its signature, its plural rules and its compiled-in catalogs.
 * Generated code builds one; a service never needs to.
 */
public final class LocalazeRelease {

    private final List<String> supportedLocales;
    private final String sourceLocale;
    private final String generatedFrom;
    private final String contentHash;
    private final LocalazeSignature signature;
    private final LocalazePluralRules pluralRules;
    private final Function<String, String> compiledIn;
    private final ClassLoader classLoader;

    private LocalazeRelease(Builder b) {
        this.supportedLocales = b.supportedLocales == null ? List.of() : List.copyOf(b.supportedLocales);
        this.sourceLocale = Objects.requireNonNullElse(b.sourceLocale,
                supportedLocales.isEmpty() ? "" : supportedLocales.get(0));
        this.generatedFrom = Objects.requireNonNullElse(b.generatedFrom, "0.0.0");
        this.contentHash = b.contentHash == null ? "" : b.contentHash;
        this.signature = b.signature != null ? b.signature : LocalazeSignature.builder().build();
        this.pluralRules = b.pluralRules == null ? (language, value) -> null : b.pluralRules;
        this.compiledIn = b.compiledIn == null ? language -> null : b.compiledIn;
        this.classLoader = b.classLoader;
    }

    /** @return a builder, for generated code */
    public static Builder builder() {
        return new Builder();
    }

    /** Builds a {@link LocalazeRelease}. */
    public static final class Builder {
        private List<String> supportedLocales = List.of();
        private String sourceLocale;
        private String generatedFrom;
        private String contentHash;
        private LocalazeSignature signature;
        private LocalazePluralRules pluralRules;
        private Function<String, String> compiledIn;
        private ClassLoader classLoader;

        private Builder() {}

        /** @param locales the release's languages, in the manifest's order @return this */
        public Builder supportedLocales(List<String> locales) {
            this.supportedLocales = locales;
            return this;
        }

        /** @param locale the source language @return this */
        public Builder sourceLocale(String locale) {
            this.sourceLocale = locale;
            return this;
        }

        /** @param version the release the code was generated from @return this */
        public Builder generatedFrom(String version) {
            this.generatedFrom = version;
            return this;
        }

        /** @param hash the release's content hash @return this */
        public Builder contentHash(String hash) {
            this.contentHash = hash;
            return this;
        }

        /** @param signature what the accessors promise @return this */
        public Builder signature(LocalazeSignature signature) {
            this.signature = signature;
            return this;
        }

        /** @param rules each language's plural rules @return this */
        public Builder pluralRules(LocalazePluralRules rules) {
            this.pluralRules = rules;
            return this;
        }

        /** @param catalogs each language's compiled-in catalog, by language @return this */
        public Builder compiledIn(Function<String, String> catalogs) {
            this.compiledIn = catalogs;
            return this;
        }

        /** @param loader the generated code's class loader, which finds its bundled catalogs @return this */
        public Builder classLoader(ClassLoader loader) {
            this.classLoader = loader;
            return this;
        }

        /** @return the release */
        public LocalazeRelease build() {
            return new LocalazeRelease(this);
        }
    }

    /** @return the release's languages, in the manifest's order */
    public List<String> supportedLocales() {
        return supportedLocales;
    }

    /** @return the source language */
    public String sourceLocale() {
        return sourceLocale;
    }

    /** @return the release the code was generated from */
    public String generatedFrom() {
        return generatedFrom;
    }

    /** @return the release's content hash */
    public String contentHash() {
        return contentHash;
    }

    LocalazeSignature signature() {
        return signature;
    }

    LocalazePluralRules pluralRules() {
        return pluralRules;
    }

    String compiledIn(String language) {
        return compiledIn.apply(language);
    }

    ClassLoader classLoader() {
        return classLoader;
    }
}
