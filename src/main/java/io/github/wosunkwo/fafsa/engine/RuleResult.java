package io.github.wosunkwo.fafsa.engine;

import java.util.List;

/**
 * What one rule concluded about one application.
 *
 * <p>Every configured rule produces a result — including the ones that passed, were skipped, or
 * were disabled. Reporting the whole set rather than only the failures makes the response an
 * audit record: a reviewer can see that a rule ran, not just infer it from silence.
 */
public record RuleResult(
        String ruleId,
        String description,
        RuleStatus status,
        List<Violation> violations) {

    public RuleResult {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    static RuleResult passed(EditRule rule) {
        return new RuleResult(rule.id(), rule.description(), RuleStatus.PASSED, List.of());
    }

    static RuleResult failed(EditRule rule, List<Violation> violations) {
        return new RuleResult(rule.id(), rule.description(), RuleStatus.FAILED, violations);
    }

    static RuleResult skipped(EditRule rule) {
        return new RuleResult(rule.id(), rule.description(), RuleStatus.SKIPPED, List.of());
    }

    static RuleResult disabled(EditRule rule) {
        return new RuleResult(rule.id(), rule.description(), RuleStatus.DISABLED, List.of());
    }

    static RuleResult systemError(EditRule rule) {
        return new RuleResult(rule.id(), rule.description(), RuleStatus.SYSTEM_ERROR, List.of());
    }
}
