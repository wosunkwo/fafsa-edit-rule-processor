package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Household;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * EDIT-005 — the number in college cannot exceed the number in the household.
 *
 * <p>The comparison is only meaningful once both counts are individually sane, so the rule
 * validates each count first and compares only when both survived. Comparing first would produce
 * nonsense like "-1 in college exceeds 0 in household" alongside the real problem.
 */
@Component
public class HouseholdCollegeCountRule implements EditRule {

    private static final String HOUSEHOLD_FIELD = "household.numberInHousehold";
    private static final String COLLEGE_FIELD = "household.numberInCollege";

    @Override
    public String id() {
        return "EDIT-005";
    }

    @Override
    public String description() {
        return "Number in college cannot exceed number in household";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        Household household = application.household();
        if (household == null) {
            return List.of(Violation.of(HOUSEHOLD_FIELD,
                    "Household details are required",
                    "Supply the number in the household and the number in college"));
        }

        List<Violation> violations = new ArrayList<>();
        Integer inHousehold = household.numberInHousehold();
        Integer inCollege = household.numberInCollege();

        // The student is always a household member, so the count can never be below one.
        if (inHousehold == null || inHousehold < 1) {
            violations.add(Violation.of(HOUSEHOLD_FIELD,
                    "Number in household must be at least 1",
                    "Count the student plus everyone they support or are supported by"));
        }
        if (inCollege == null || inCollege < 0) {
            violations.add(Violation.of(COLLEGE_FIELD,
                    "Number in college cannot be negative",
                    "Enter how many household members will attend college, or 0"));
        }

        if (violations.isEmpty() && inCollege > inHousehold) {
            violations.add(Violation.of(COLLEGE_FIELD,
                    "Number in college (%d) cannot exceed number in household (%d)"
                            .formatted(inCollege, inHousehold),
                    "Everyone counted in college must also be counted in the household"));
        }

        return violations;
    }
}
