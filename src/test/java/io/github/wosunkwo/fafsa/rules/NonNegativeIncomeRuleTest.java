package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class NonNegativeIncomeRuleTest {

    private final NonNegativeIncomeRule rule = new NonNegativeIncomeRule();

    @Test
    @DisplayName("passes positive incomes")
    void passesPositiveIncome() {
        assertThat(rule.evaluate(anApplication().withIncome(5_000L, 65_000L).build())).isEmpty();
    }

    @Test
    @DisplayName("passes zero, which is a legitimate income")
    void passesZeroIncome() {
        assertThat(rule.evaluate(anApplication().withIncome(0L, 0L).build())).isEmpty();
    }

    @Test
    @DisplayName("fails a negative student income")
    void failsNegativeStudentIncome() {
        List<Violation> violations =
                rule.evaluate(anApplication().withIncome(-1_000L, 65_000L).build());

        assertThat(violations).singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("income.studentIncome"));
    }

    @Test
    @DisplayName("fails a negative parent income")
    void failsNegativeParentIncome() {
        assertThat(rule.evaluate(anApplication().withIncome(5_000L, -1L).build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("income.parentIncome"));
    }

    @Test
    @DisplayName("reports both amounts when both are negative, not just the first")
    void reportsEveryNegativeAmount() {
        List<Violation> violations =
                rule.evaluate(anApplication().withIncome(-1L, -2L).build());

        assertThat(violations).extracting(Violation::field)
                .containsExactlyInAnyOrder("income.studentIncome", "income.parentIncome");
    }

    @Test
    @DisplayName("ignores absent amounts, which other rules judge")
    void ignoresMissingAmounts() {
        assertThat(rule.evaluate(anApplication().withIncome(null, null).build())).isEmpty();
    }

    @Test
    @DisplayName("passes when the income block is missing entirely")
    void passesWithoutIncomeBlock() {
        assertThat(rule.evaluate(anApplication().withIncome((Income) null).build())).isEmpty();
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-004");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }
}
