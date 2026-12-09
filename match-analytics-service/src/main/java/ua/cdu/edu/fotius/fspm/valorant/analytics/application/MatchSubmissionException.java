package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

/** Application-level failure raised while coordinating a match submission. */
public class MatchSubmissionException extends RuntimeException {
    public enum Code {
        ROSTER_NOT_FOUND,
        ROSTER_NOT_LOCKED,
        MATCH_ALREADY_SUBMITTED,
        UNAUTHORIZED,
        FORBIDDEN,
        UPSTREAM_FAILURE,
        UPSTREAM_UNAVAILABLE,
        PERSISTENCE_FAILURE
    }

    private final Code code;

    public MatchSubmissionException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
