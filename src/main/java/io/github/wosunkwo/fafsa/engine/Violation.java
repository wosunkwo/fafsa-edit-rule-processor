package io.github.wosunkwo.fafsa.engine;

/**
 * A single problem found by a rule.
 *
 * <p>A rule returns one violation per offending field rather than one per rule, so an application
 * with both a negative student income and a negative parent income reports both — the caller can
 * correct everything in one pass.
 *
 * <p>{@code ruleId} and {@code severity} are stamped by the engine, so a rule never has to repeat
 * its own identity or re-read its configured severity.
 *
 * @param ruleId      the rule that raised this, e.g. {@code EDIT-004}
 * @param field       JSON path of the offending field, e.g. {@code income.parentIncome}
 * @param message     what is wrong, in language an applicant can act on
 * @param remediation how to fix it
 * @param severity    resolved severity (the rule's configured default, unless pinned)
 */
public record Violation(
        String ruleId,
        String field,
        String message,
        String remediation,
        Severity severity) {

    /**
     * A violation that inherits its rule's configured severity. This is the common case, and the
     * one operators can retune from {@code application.yml} without a code change.
     */
    public static Violation of(String field, String message, String remediation) {
        return new Violation(null, field, message, remediation, null);
    }

    /**
     * A violation that pins its own severity, for rules that detect qualitatively different
     * problems — e.g. an age below 14 blocks the application, while an age above 120 is merely
     * implausible and worth a human glance.
     */
    public static Violation of(String field, String message, String remediation, Severity severity) {
        return new Violation(null, field, message, remediation, severity);
    }

    /**
     * Fills in the raising rule's id and configured severity. An explicitly pinned severity is
     * left untouched.
     */
    Violation attributeTo(String rule, Severity ruleSeverity) {
        return new Violation(rule, field, message, remediation,
                severity != null ? severity : ruleSeverity);
    }
}
