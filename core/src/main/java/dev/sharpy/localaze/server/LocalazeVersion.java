package dev.sharpy.localaze.server;

/**
 * A semantic version, compared numerically field by field: {@code 1.10.0} is
 * greater than {@code 1.9.0}.
 *
 * <p>See {@code contract/runtime-contract.md} section 5.
 *
 * @param major the major version
 * @param minor the minor version
 * @param patch the patch version
 */
public record LocalazeVersion(int major, int minor, int patch) implements Comparable<LocalazeVersion> {

    /**
     * {@code major.minor.patch}, or null for anything else. A malformed version
     * is refused rather than coerced: guessing what {@code latest} or {@code 2.0}
     * meant is how a major gets applied by accident.
     *
     * @param raw the text to read
     * @return the version, or null
     */
    public static LocalazeVersion parse(String raw) {
        if (raw == null) return null;
        String[] fields = raw.trim().split("\\.", -1);
        if (fields.length != 3) return null;
        int[] numbers = new int[3];
        for (int i = 0; i < 3; i++) {
            if (fields[i].isEmpty() || !fields[i].chars().allMatch(c -> c >= '0' && c <= '9')) return null;
            try {
                numbers[i] = Integer.parseInt(fields[i]);
            } catch (NumberFormatException tooLarge) {
                return null;
            }
        }
        return new LocalazeVersion(numbers[0], numbers[1], numbers[2]);
    }

    /**
     * Whether {@code candidate} may replace {@code current} under {@code policy}:
     * the policy fetches at all, the candidate is newer, the major is the same,
     * and the policy's own rule permits it. The major gate sits outside the
     * policy on purpose, so no policy can override it.
     *
     * @param current the version held
     * @param candidate the version offered
     * @param policy the update policy
     * @return whether to take it
     */
    public static boolean accepts(String current, String candidate, LocalazeUpdatePolicy policy) {
        if (!policy.fetches()) return false;
        LocalazeVersion from = parse(current);
        LocalazeVersion to = parse(candidate);
        if (from == null || to == null) return false;
        if (to.compareTo(from) <= 0) return false;
        if (to.major != from.major) return false;
        return policy.permits(from, to);
    }

    @Override
    public int compareTo(LocalazeVersion other) {
        if (major != other.major) return Integer.compare(major, other.major);
        if (minor != other.minor) return Integer.compare(minor, other.minor);
        return Integer.compare(patch, other.patch);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
