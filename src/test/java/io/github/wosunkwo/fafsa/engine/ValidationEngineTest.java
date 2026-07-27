package io.github.wosunkwo.fafsa.engine;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The engine is exercised with purpose-built fake rules rather than the real seven. That keeps
 * these tests about orchestration — aggregation, configuration, isolation — and means adding or
 * changing a business rule later cannot break them.
 */
class ValidationEngineTest {

    private static final FafsaApplication ANY_APPLICATION =
            new FafsaApplication("APP-1", null, null, null, null, null, null, null);

    private static ValidationEngine engineWith(List<EditRule> rules) {
        return new ValidationEngine(rules, new RuleProperties(Map.of()));
    }

    @Nested
    @DisplayName("collecting results")
    class Collecting {

        @Test
        @DisplayName("evaluates every rule instead of stopping at the first failure")
        void collectsAllViolations() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.ERROR, violation("a")),
                    new FakeRule("R2", Severity.ERROR, violation("b")),
                    new FakeRule("R3", Severity.ERROR, violation("c"))));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(report.violations()).hasSize(3);
            assertThat(report.violations()).extracting(Violation::field)
                    .containsExactlyInAnyOrder("a", "b", "c");
        }

        @Test
        @DisplayName("reports a result for passing rules, not only failing ones")
        void reportsPassingRules() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.ERROR),
                    new FakeRule("R2", Severity.ERROR, violation("b"))));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(report.ruleResults()).hasSize(2);
            assertThat(statusOf(report, "R1")).isEqualTo(RuleStatus.PASSED);
            assertThat(statusOf(report, "R2")).isEqualTo(RuleStatus.FAILED);
        }

        @Test
        @DisplayName("marks inapplicable rules SKIPPED rather than omitting them")
        void reportsSkippedRules() {
            ValidationEngine engine = engineWith(List.of(FakeRule.notApplicable("R1")));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(statusOf(report, "R1")).isEqualTo(RuleStatus.SKIPPED);
            assertThat(report.violations()).isEmpty();
        }

        @Test
        @DisplayName("carries the application id onto the report")
        void carriesApplicationId() {
            ValidationReport report = engineWith(List.of()).validate(ANY_APPLICATION);

            assertThat(report.applicationId()).isEqualTo("APP-1");
        }
    }

    @Nested
    @DisplayName("overall status")
    class Overall {

        @Test
        @DisplayName("is VALID when nothing is wrong")
        void validWhenNoViolations() {
            ValidationEngine engine = engineWith(List.of(new FakeRule("R1", Severity.ERROR)));

            assertThat(engine.validate(ANY_APPLICATION).overallStatus())
                    .isEqualTo(OverallStatus.VALID);
        }

        @Test
        @DisplayName("is VALID when no rules are configured at all")
        void validWhenNoRules() {
            assertThat(engineWith(List.of()).validate(ANY_APPLICATION).overallStatus())
                    .isEqualTo(OverallStatus.VALID);
        }

        @Test
        @DisplayName("is INVALID when any violation is an ERROR")
        void invalidOnError() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.WARNING, violation("a")),
                    new FakeRule("R2", Severity.ERROR, violation("b"))));

            assertThat(engine.validate(ANY_APPLICATION).overallStatus())
                    .isEqualTo(OverallStatus.INVALID);
        }

        @Test
        @DisplayName("is VALID_WITH_WARNINGS when warnings exist but no errors")
        void warningsOnly() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.WARNING, violation("a"))));

            assertThat(engine.validate(ANY_APPLICATION).overallStatus())
                    .isEqualTo(OverallStatus.VALID_WITH_WARNINGS);
        }

        @Test
        @DisplayName("stays VALID when only informational findings exist")
        void infoDoesNotDowngrade() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.INFO, violation("a"))));

            assertThat(engine.validate(ANY_APPLICATION).overallStatus())
                    .isEqualTo(OverallStatus.VALID);
        }
    }

    @Nested
    @DisplayName("severity resolution")
    class Severities {

        @Test
        @DisplayName("stamps the rule's default severity onto its violations")
        void appliesRuleDefault() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.WARNING, violation("a"))));

            assertThat(engine.validate(ANY_APPLICATION).violations())
                    .singleElement()
                    .extracting(Violation::severity)
                    .isEqualTo(Severity.WARNING);
        }

        @Test
        @DisplayName("lets configuration downgrade a rule without touching its code")
        void configurationOverridesDefault() {
            ValidationEngine engine = new ValidationEngine(
                    List.of(new FakeRule("R1", Severity.ERROR, violation("a"))),
                    new RuleProperties(Map.of("R1",
                            new RuleProperties.RuleOverride(null, Severity.WARNING))));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(report.violations()).singleElement()
                    .extracting(Violation::severity).isEqualTo(Severity.WARNING);
            assertThat(report.overallStatus()).isEqualTo(OverallStatus.VALID_WITH_WARNINGS);
        }

        @Test
        @DisplayName("leaves a violation that pinned its own severity alone")
        void pinnedSeverityWins() {
            Violation pinned = Violation.of("a", "m", "r", Severity.INFO);
            ValidationEngine engine = new ValidationEngine(
                    List.of(new FakeRule("R1", Severity.ERROR, pinned)),
                    new RuleProperties(Map.of("R1",
                            new RuleProperties.RuleOverride(null, Severity.WARNING))));

            assertThat(engine.validate(ANY_APPLICATION).violations())
                    .singleElement()
                    .extracting(Violation::severity).isEqualTo(Severity.INFO);
        }
    }

    @Nested
    @DisplayName("configuration and resilience")
    class Resilience {

        @Test
        @DisplayName("skips a rule switched off in configuration")
        void disabledRuleDoesNotRun() {
            ValidationEngine engine = new ValidationEngine(
                    List.of(new FakeRule("R1", Severity.ERROR, violation("a"))),
                    new RuleProperties(Map.of("R1",
                            new RuleProperties.RuleOverride(false, null))));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(statusOf(report, "R1")).isEqualTo(RuleStatus.DISABLED);
            assertThat(report.violations()).isEmpty();
            assertThat(report.overallStatus()).isEqualTo(OverallStatus.VALID);
        }

        @Test
        @DisplayName("isolates a throwing rule so the other rules still report")
        void throwingRuleIsIsolated() {
            ValidationEngine engine = engineWith(List.of(
                    FakeRule.throwing("BAD"),
                    new FakeRule("R2", Severity.ERROR, violation("b"))));

            ValidationReport report = engine.validate(ANY_APPLICATION);

            assertThat(statusOf(report, "BAD")).isEqualTo(RuleStatus.SYSTEM_ERROR);
            assertThat(statusOf(report, "R2")).isEqualTo(RuleStatus.FAILED);
            assertThat(report.violations()).hasSize(1);
        }

        @Test
        @DisplayName("reports rules in id order however they were discovered")
        void resultsAreOrderedById() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R3", Severity.ERROR),
                    new FakeRule("R1", Severity.ERROR),
                    new FakeRule("R2", Severity.ERROR)));

            assertThat(engine.validate(ANY_APPLICATION).ruleResults())
                    .extracting(RuleResult::ruleId)
                    .containsExactly("R1", "R2", "R3");
        }

        @Test
        @DisplayName("produces the same verdict regardless of the order rules are registered in")
        void orderDoesNotMatter() {
            FakeRule a = new FakeRule("R1", Severity.ERROR, violation("a"));
            FakeRule b = new FakeRule("R2", Severity.WARNING, violation("b"));

            ValidationReport forwards = engineWith(List.of(a, b)).validate(ANY_APPLICATION);
            ValidationReport backwards = engineWith(List.of(b, a)).validate(ANY_APPLICATION);

            assertThat(forwards.overallStatus()).isEqualTo(backwards.overallStatus());
            assertThat(forwards.violations())
                    .containsExactlyInAnyOrderElementsOf(backwards.violations());
        }
    }

    @Nested
    @DisplayName("summary")
    class SummaryCounts {

        @Test
        @DisplayName("counts rules by outcome and violations by severity")
        void summarises() {
            ValidationEngine engine = engineWith(List.of(
                    new FakeRule("R1", Severity.ERROR, violation("a"), violation("b")),
                    new FakeRule("R2", Severity.WARNING, violation("c")),
                    new FakeRule("R3", Severity.ERROR),
                    FakeRule.notApplicable("R4")));

            ValidationReport.Summary summary = engine.validate(ANY_APPLICATION).summary();

            assertThat(summary.rulesEvaluated()).isEqualTo(4);
            assertThat(summary.rulesPassed()).isEqualTo(1);
            assertThat(summary.rulesFailed()).isEqualTo(2);
            assertThat(summary.rulesSkipped()).isEqualTo(1);
            assertThat(summary.violationsBySeverity())
                    .containsEntry(Severity.ERROR, 2L)
                    .containsEntry(Severity.WARNING, 1L);
        }
    }

    private static Violation violation(String field) {
        return Violation.of(field, "message for " + field, "fix " + field);
    }

    private static RuleStatus statusOf(ValidationReport report, String ruleId) {
        return report.ruleResults().stream()
                .filter(r -> r.ruleId().equals(ruleId))
                .findFirst()
                .orElseThrow()
                .status();
    }

    /** A rule that reports exactly what the test told it to. */
    private record FakeRule(String id, Severity defaultSeverity, List<Violation> findings,
                            boolean applicable, boolean explode) implements EditRule {

        FakeRule(String id, Severity severity, Violation... findings) {
            this(id, severity, List.of(findings), true, false);
        }

        static FakeRule notApplicable(String id) {
            return new FakeRule(id, Severity.ERROR, List.of(), false, false);
        }

        static FakeRule throwing(String id) {
            return new FakeRule(id, Severity.ERROR, List.of(), true, true);
        }

        @Override
        public String description() {
            return "fake rule " + id;
        }

        @Override
        public boolean appliesTo(FafsaApplication application) {
            return applicable;
        }

        @Override
        public List<Violation> evaluate(FafsaApplication application) {
            if (explode) {
                throw new IllegalStateException("rule blew up");
            }
            return findings;
        }
    }
}
