package dev.sharpy.localaze.server;

/**
 * Resolves a number to a CLDR plural category in one language. Generated from
 * the rules the server compiled into the manifest, so no CLDR data ships and no
 * MF2 is parsed at runtime.
 */
@FunctionalInterface
public interface LocalazePluralRules {

    /**
     * @param language a language the release carries
     * @param value the selector's value
     * @return the category, or null for none, in which case the catch-all renders
     */
    String category(String language, double value);
}
