package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.domain.StudentInfo;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * EDIT-008 — every unconditionally required field must be present.
 *
 * <p><strong>Why this rule exists.</strong> The other edits each report their own missing field, so
 * absence was largely covered — but two fields had no owner: {@code dependencyStatus} and
 * {@code maritalStatus}. Those are precisely the fields that gate the conditional edits through
 * {@code appliesTo}, so omitting one silently switched off the rule it gates. An application with
 * no {@code dependencyStatus} and no parent income was reported {@code VALID}, because EDIT-003
 * declined to run rather than fire. That is a fail-open, and the wrong direction to fail when the
 * output decides eligibility for federal aid. A gate field is now a finding in its own right, so a
 * skipped conditional edit can only ever mean "the gate was answered, and this edit does not
 * apply".
 *
 * <p>{@code studentInfo.firstName}, {@code studentInfo.lastName}, and
 * {@code income.studentIncome} were unowned for the same reason and are claimed here too.
 *
 * <p><strong>Why one rule rather than a "missing" severity.</strong> Severity says how much a
 * finding matters; it is not a category. A missing required field is already an {@code ERROR}, and
 * a missing advisory one a {@code WARNING} — a third value would leave the overall-status
 * calculation undefined and make the {@code application.yml} severity dial meaningless. Ownership,
 * not a new severity, was the thing missing.
 *
 * <p><strong>Deliberately not required:</strong> {@code applicationId}, which the submitting system
 * assigns for correlation rather than the applicant supplying — the brief's own sample payloads
 * omit it, so requiring it would reject them. Fields already owned elsewhere are not re-checked
 * here: duplicating a check is how two rules come to disagree. Spouse details stay with EDIT-007,
 * which already requires the spouse's first name, last name, and SSN of a married student.
 */
@Component
public class RequiredFieldsRule implements EditRule {

    @Override
    public String id() {
        return "EDIT-008";
    }

    @Override
    public String description() {
        return "Required application fields must be present";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        List<Violation> violations = new ArrayList<>();

        // The leaf field is named even when its parent object is absent, matching EDIT-001 to
        // EDIT-003: the applicant needs to know which answer is missing, not which JSON object is.
        StudentInfo student = application.studentInfo();
        requireText(violations, "studentInfo.firstName",
                student == null ? null : student.firstName(),
                "The student's first name is required",
                "Supply the student's first name as it appears on their Social Security card");
        requireText(violations, "studentInfo.lastName",
                student == null ? null : student.lastName(),
                "The student's last name is required",
                "Supply the student's last name as it appears on their Social Security card");

        if (application.dependencyStatus() == null) {
            violations.add(Violation.of("dependencyStatus",
                    "Dependency status is required",
                    "Answer whether the student is DEPENDENT or INDEPENDENT; "
                            + "it determines whether parent income must be reported"));
        }

        if (application.maritalStatus() == null) {
            violations.add(Violation.of("maritalStatus",
                    "Marital status is required",
                    "Answer the student's marital status; "
                            + "it determines whether spouse details must be reported"));
        }

        Income income = application.income();
        BigDecimal studentIncome = income == null ? null : income.studentIncome();
        if (studentIncome == null) {
            // Absent is a finding; zero is a legitimate answer, which is why the domain keeps null
            // and zero distinguishable.
            violations.add(Violation.of("income.studentIncome",
                    "Student income is required",
                    "Report the student's total income, entering 0 if they had none"));
        }

        return violations;
    }

    private void requireText(List<Violation> violations, String field, String value,
                             String message, String remediation) {
        if (value == null || value.isBlank()) {
            violations.add(Violation.of(field, message, remediation));
        }
    }
}
