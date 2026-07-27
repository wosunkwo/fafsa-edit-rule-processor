package io.github.wosunkwo.fafsa.engine;

import java.util.List;
import java.util.Map;

/**
 * The full outcome of validating one application: the verdict, a per-rule audit trail, and the
 * flattened violation list a UI would render.
 */
public record ValidationReport(
        String applicationId,
        OverallStatus overallStatus,
        Summary summary,
        List<RuleResult> ruleResults,
        List<Violation> violations) {

    /** Counts a caller can act on without walking the rule results. */
    public record Summary(
            int rulesEvaluated,
            int rulesPassed,
            int rulesFailed,
            int rulesSkipped,
            Map<Severity, Long> violationsBySeverity) {
    }
}
