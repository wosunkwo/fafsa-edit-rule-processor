package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * EDIT-004 — reported income cannot be negative.
 *
 * <p>Every amount is checked, not just the first offending one: an applicant who typed a minus
 * sign into two fields should be told about both rather than resubmitting twice. Absent amounts
 * are ignored here — whether a missing income is a problem is {@link DependentParentIncomeRule}'s
 * question, and duplicating it would make two rules disagree the moment one of them changed.
 */
@Component
public class NonNegativeIncomeRule implements EditRule {

    @Override
    public String id() {
        return "EDIT-004";
    }

    @Override
    public String description() {
        return "Income amounts cannot be negative";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        Income income = application.income();
        if (income == null) {
            return List.of();
        }

        List<Violation> violations = new ArrayList<>();
        check(violations, "income.studentIncome", "Student", income.studentIncome());
        check(violations, "income.parentIncome", "Parent", income.parentIncome());
        return violations;
    }

    private void check(List<Violation> violations, String field, String owner, BigDecimal amount) {
        if (amount != null && amount.signum() < 0) {
            violations.add(Violation.of(field,
                    "%s income cannot be negative (reported %s)".formatted(owner, amount.toPlainString()),
                    "Enter 0 if there was no income; report losses separately"));
        }
    }
}
