package io.github.wosunkwo.fafsa.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RulePropertiesTest {

    @Test
    @DisplayName("treats absent configuration as every rule enabled at its own severity")
    void defaultsWhenNothingConfigured() {
        RuleProperties properties = new RuleProperties(null);

        assertThat(properties.rules()).isEmpty();
        assertThat(properties.isEnabled("EDIT-001")).isTrue();
        assertThat(properties.severityFor("EDIT-001", Severity.ERROR)).isEqualTo(Severity.ERROR);
    }

    @Test
    @DisplayName("honours an entry that configures a rule without changing its enablement")
    void severityOnlyOverrideLeavesRuleEnabled() {
        RuleProperties properties = new RuleProperties(
                Map.of("EDIT-001", new RuleProperties.RuleOverride(null, Severity.WARNING)));

        assertThat(properties.isEnabled("EDIT-001")).isTrue();
        assertThat(properties.severityFor("EDIT-001", Severity.ERROR)).isEqualTo(Severity.WARNING);
    }

    @Test
    @DisplayName("honours an entry that enables a rule without changing its severity")
    void explicitlyEnabledRuleKeepsItsDefaultSeverity() {
        RuleProperties properties = new RuleProperties(
                Map.of("EDIT-001", new RuleProperties.RuleOverride(true, null)));

        assertThat(properties.isEnabled("EDIT-001")).isTrue();
        assertThat(properties.severityFor("EDIT-001", Severity.ERROR)).isEqualTo(Severity.ERROR);
    }

    @Test
    @DisplayName("disables only the rule named in configuration")
    void disablesOnlyTheNamedRule() {
        RuleProperties properties = new RuleProperties(
                Map.of("EDIT-006", new RuleProperties.RuleOverride(false, null)));

        assertThat(properties.isEnabled("EDIT-006")).isFalse();
        assertThat(properties.isEnabled("EDIT-001")).isTrue();
    }
}
