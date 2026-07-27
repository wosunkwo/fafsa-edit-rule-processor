package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.DependencyStatus;
import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * EDIT-003 — a dependent student must report parent income.
 *
 * <p>The conditional half of the rule lives in {@link #appliesTo}, so an independent student's
 * result reads {@code SKIPPED} rather than {@code PASSED}. Those mean different things: one says
 * the rule had no opinion, the other says it looked and was satisfied.
 */
@Component
public class DependentParentIncomeRule implements EditRule {

    private static final String FIELD = "income.parentIncome";

    @Override
    public String id() {
        return "EDIT-003";
    }

    @Override
    public String description() {
        return "Parent income is required when the student is dependent";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public boolean appliesTo(FafsaApplication application) {
        // An unstated dependency status is not this rule's problem to report.
        return application.dependencyStatus() == DependencyStatus.DEPENDENT;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        Income income = application.income();
        BigDecimal parentIncome = income == null ? null : income.parentIncome();

        if (parentIncome == null) {
            return List.of(Violation.of(FIELD,
                    "Parent income is required for a dependent student",
                    "Report the parents' total income, entering 0 if they had none"));
        }

        if (parentIncome.signum() == 0) {
            // Legitimate but uncommon, and a frequent sign that the field was skipped.
            return List.of(Violation.of(FIELD,
                    "Parent income is reported as 0 for a dependent student",
                    "Confirm the parents genuinely had no income for the tax year",
                    Severity.WARNING));
        }

        return List.of();
    }
}
