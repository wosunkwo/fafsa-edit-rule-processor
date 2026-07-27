package io.github.wosunkwo.fafsa.engine;

/** Outcome of evaluating one rule against one application. */
public enum RuleStatus {

    /** The rule ran and found nothing wrong. */
    PASSED,

    /** The rule ran and found at least one violation. */
    FAILED,

    /** The rule does not apply to this application (see {@link EditRule#appliesTo}). */
    SKIPPED,

    /** The rule is switched off in configuration. */
    DISABLED,

    /** The rule threw. Isolated so one defective rule cannot fail an entire application. */
    SYSTEM_ERROR
}
