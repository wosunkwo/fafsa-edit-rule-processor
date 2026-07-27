package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.DependencyStatus;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class DependentParentIncomeRuleTest {

    private final DependentParentIncomeRule rule = new DependentParentIncomeRule();

    @Test
    @DisplayName("applies to a dependent student")
    void appliesToDependents() {
        assertThat(rule.appliesTo(anApplication()
                .withDependencyStatus(DependencyStatus.DEPENDENT).build())).isTrue();
    }

    @Test
    @DisplayName("does not apply to an independent student")
    void skipsIndependents() {
        assertThat(rule.appliesTo(anApplication()
                .withDependencyStatus(DependencyStatus.INDEPENDENT).build())).isFalse();
    }

    @Test
    @DisplayName("does not apply when dependency status was never supplied")
    void skipsUnknownDependencyStatus() {
        assertThat(rule.appliesTo(anApplication()
                .withDependencyStatus(null).build())).isFalse();
    }

    @Test
    @DisplayName("passes when a dependent reports parent income")
    void passesWithParentIncome() {
        assertThat(rule.evaluate(anApplication().withIncome(5_000L, 65_000L).build())).isEmpty();
    }

    @Test
    @DisplayName("fails when a dependent omits parent income")
    void failsWithoutParentIncome() {
        List<Violation> violations =
                rule.evaluate(anApplication().withIncome(5_000L, null).build());

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.field()).isEqualTo("income.parentIncome");
            assertThat(v.remediation()).isNotBlank();
        });
    }

    @Test
    @DisplayName("fails when the income block is missing entirely")
    void failsWithoutIncomeBlock() {
        assertThat(rule.evaluate(anApplication().withIncome((Income) null).build())).hasSize(1);
    }

    @Test
    @DisplayName("warns rather than blocks when a dependent reports zero parent income")
    void warnsOnZeroParentIncome() {
        List<Violation> violations =
                rule.evaluate(anApplication().withIncome(5_000L, 0L).build());

        assertThat(violations).singleElement()
                .extracting(Violation::severity)
                .isEqualTo(Severity.WARNING);
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-003");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }
}
