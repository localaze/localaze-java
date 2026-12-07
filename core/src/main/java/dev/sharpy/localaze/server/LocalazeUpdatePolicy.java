package dev.sharpy.localaze.server;

/**
 * Which updates a service is willing to take.
 *
 * <p>A major release is refused under every policy, including a range: the
 * platform defines major as signature-breaking, so applying one would leave call
 * sites passing parameters the messages no longer take.
 *
 * <p>See {@code contract/runtime-contract.md} section 5.
 */
public final class LocalazeUpdatePolicy {

    /** Never fetch. The service keeps the text it was built with. */
    public static final LocalazeUpdatePolicy NONE = new LocalazeUpdatePolicy("none", null, null);

    /** Wording fixes only. */
    public static final LocalazeUpdatePolicy PATCH_ONLY = new LocalazeUpdatePolicy("patchOnly", null, null);

    /** Wording fixes and added keys: exactly the set that leaves every call site valid. The default. */
    public static final LocalazeUpdatePolicy MINOR_AND_PATCH = new LocalazeUpdatePolicy("minorAndPatch", null, null);

    private final String label;
    private final String from;
    private final String to;

    private LocalazeUpdatePolicy(String label, String from, String to) {
        this.label = label;
        this.from = from;
        this.to = to;
    }

    /**
     * Same major, and between {@code from} and {@code to} inclusive.
     *
     * @param from the lowest version to take
     * @param to the highest version to take
     * @return the policy
     */
    public static LocalazeUpdatePolicy range(String from, String to) {
        return new LocalazeUpdatePolicy("range(" + from + ".." + to + ")", from, to);
    }

    /**
     * The policy a configuration names: {@code none}, {@code patchOnly},
     * {@code minorAndPatch}, in any case and with or without hyphens. Null for
     * anything else.
     *
     * @param name the configured name
     * @return the policy, or null
     */
    public static LocalazeUpdatePolicy named(String name) {
        if (name == null) return null;
        String key = name.replace("-", "").replace("_", "").trim().toLowerCase(java.util.Locale.ROOT);
        return switch (key) {
            case "none" -> NONE;
            case "patchonly" -> PATCH_ONLY;
            case "minorandpatch" -> MINOR_AND_PATCH;
            default -> null;
        };
    }

    /** @return whether this policy makes any request at all; only {@link #NONE} does not */
    public boolean fetches() {
        return this != NONE;
    }

    /** Decides only the narrower question each policy's name describes. */
    boolean permits(LocalazeVersion current, LocalazeVersion candidate) {
        if (this == NONE) return false;
        if (this == PATCH_ONLY) return current.minor() == candidate.minor();
        if (this == MINOR_AND_PATCH) return true;
        LocalazeVersion lower = LocalazeVersion.parse(from);
        LocalazeVersion upper = LocalazeVersion.parse(to);
        return lower != null && upper != null && candidate.compareTo(lower) >= 0 && candidate.compareTo(upper) <= 0;
    }

    @Override
    public String toString() {
        return label;
    }
}
