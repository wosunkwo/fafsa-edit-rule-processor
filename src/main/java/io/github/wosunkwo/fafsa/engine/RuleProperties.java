package io.github.wosunkwo.fafsa.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Per-rule operational policy, keyed by rule id.
 *
 * <p>This is the deliberate split at the heart of the design: rule <em>logic</em> is compiled,
 * type-checked, unit-tested Java, while rule <em>policy</em> — whether an edit is active and how
 * hard it bites — is configuration. Those are the knobs that actually move during an aid year,
 * and turning them needs neither a code review nor a release.
 *
 * <pre>
 * fafsa:
 *   rules:
 *     EDIT-003:
 *       severity: WARNING   # stop blocking on missing parent income
 *     EDIT-006:
 *       enabled: false      # suspend the state-code edit
 * </pre>
 */
@ConfigurationProperties(prefix = "fafsa")
public record RuleProperties(Map<String, RuleOverride> rules) {

    public RuleProperties {
        rules = rules == null ? Map.of() : Map.copyOf(rules);
    }

    /** Both fields are optional; a null means "keep what the rule declares in code". */
    public record RuleOverride(Boolean enabled, Severity severity) {
    }

    public boolean isEnabled(String ruleId) {
        RuleOverride override = rules.get(ruleId);
        return override == null || override.enabled() == null || override.enabled();
    }

    /** The configured severity for a rule, falling back to the rule's own default. */
    public Severity severityFor(String ruleId, Severity ruleDefault) {
        RuleOverride override = rules.get(ruleId);
        return override == null || override.severity() == null ? ruleDefault : override.severity();
    }
}
