package io.github.wosunkwo.fafsa.api;

import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;

/** A rule's public description, for the catalogue endpoint. */
public record RuleSummary(String id, String description, Severity severity, boolean enabled) {

    static RuleSummary from(EditRule rule, Severity effectiveSeverity, boolean enabled) {
        return new RuleSummary(rule.id(), rule.description(), effectiveSeverity, enabled);
    }
}
