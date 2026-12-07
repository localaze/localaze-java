package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** The decisions a check for updates makes that need no state: rollback, refusal wording, combining. */
final class Outcomes {

    private Outcomes() {}

    /** Most serious first: the order in which one language's outcome speaks for the whole check. */
    private static final List<LocalazeFetchOutcome> SERIOUSNESS = List.of(
            LocalazeFetchOutcome.FAILED,
            LocalazeFetchOutcome.REFUSED_BY_SIGNATURE,
            LocalazeFetchOutcome.APPLIED,
            LocalazeFetchOutcome.REFUSED_BY_POLICY,
            LocalazeFetchOutcome.UP_TO_DATE);

    /**
     * Whether a server runtime that is not pinned follows the environment back
     * to {@code live}, lower than the {@code held} version: when {@code live} is
     * not below what the code was generated from, and is that version or one the
     * policy would take as an update of it. See
     * {@code contract/runtime-contract.md} section 14.4.
     */
    static boolean followsRollback(String held, String live, String generatedFrom, LocalazeUpdatePolicy policy) {
        if (!policy.fetches()) return false;
        LocalazeVersion from = LocalazeVersion.parse(held);
        LocalazeVersion to = LocalazeVersion.parse(live);
        LocalazeVersion generated = LocalazeVersion.parse(generatedFrom);
        if (from == null || to == null || generated == null) return false;
        if (to.compareTo(from) >= 0 || to.compareTo(generated) < 0) return false;
        return to.equals(generated) || LocalazeVersion.accepts(generatedFrom, live, policy);
    }

    /** Why {@code offered} was not taken, naming the policy so the log points at the right setting. */
    static String refusal(String held, String offered, LocalazeUpdatePolicy policy) {
        LocalazeVersion from = LocalazeVersion.parse(held);
        LocalazeVersion to = LocalazeVersion.parse(offered);
        if (to == null) return "\"" + offered + "\" is not a version, refused by policy " + policy;
        if (from != null && to.major() != from.major()) {
            return "version " + offered + " is a new major, which no policy takes; regenerate the code to take it";
        }
        if (from != null && to.compareTo(from) < 0) {
            return "version " + offered + " is older, and not a rollback policy " + policy + " follows";
        }
        return "version " + offered + " is refused by policy " + policy;
    }

    static LocalazeFetchStatus combine(Map<String, LocalazeFetchStatus> languages, String version) {
        LocalazeFetchOutcome outcome = LocalazeFetchOutcome.UP_TO_DATE;
        for (LocalazeFetchOutcome candidate : SERIOUSNESS) {
            if (languages.values().stream().anyMatch(s -> s.outcome() == candidate)) {
                outcome = candidate;
                break;
            }
        }
        StringJoiner detail = new StringJoiner("; ");
        languages.forEach((language, status) -> {
            if (status.detail() != null && status.outcome() != LocalazeFetchOutcome.UP_TO_DATE) {
                detail.add(language + ": " + status.detail());
            }
        });
        return new LocalazeFetchStatus(outcome, detail.length() == 0 ? null : detail.toString(), version);
    }
}
