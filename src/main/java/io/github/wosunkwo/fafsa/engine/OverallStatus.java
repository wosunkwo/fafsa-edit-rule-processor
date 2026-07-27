package io.github.wosunkwo.fafsa.engine;

/**
 * The verdict on an application as a whole.
 *
 * <p>Three states rather than a boolean, because "accepted but somebody should look at this" is a
 * real and common outcome in aid processing, and collapsing it into either pass or fail loses the
 * information a caseworker needs.
 */
public enum OverallStatus {

    /** No violations, or informational ones only. Ready to process. */
    VALID,

    /** No blocking violations, but something merits human review. */
    VALID_WITH_WARNINGS,

    /** At least one blocking violation. Cannot be processed until corrected. */
    INVALID
}
