package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.StudentInfo;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;

/** EDIT-001 — the student must be at least 14 years old. */
@Component
public class StudentAgeRule implements EditRule {

    static final int MINIMUM_AGE = 14;
    static final int IMPLAUSIBLE_AGE = 120;

    private static final String FIELD = "studentInfo.dateOfBirth";

    /**
     * Injected rather than read from {@code LocalDate.now()} so that birthday boundaries are
     * testable and the service's notion of "today" is controllable in any environment.
     */
    private final Clock clock;

    public StudentAgeRule(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String id() {
        return "EDIT-001";
    }

    @Override
    public String description() {
        return "Student must be at least " + MINIMUM_AGE + " years old";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        StudentInfo student = application.studentInfo();
        LocalDate dateOfBirth = student == null ? null : student.dateOfBirth();

        if (dateOfBirth == null) {
            return List.of(Violation.of(FIELD,
                    "Date of birth is required to determine eligibility",
                    "Supply the student's date of birth as YYYY-MM-DD"));
        }

        LocalDate today = LocalDate.now(clock);
        if (dateOfBirth.isAfter(today)) {
            return List.of(Violation.of(FIELD,
                    "Date of birth is in the future",
                    "Correct the date of birth; it cannot be later than today"));
        }

        int age = Period.between(dateOfBirth, today).getYears();

        if (age < MINIMUM_AGE) {
            return List.of(Violation.of(FIELD,
                    "Student is %d years old; must be at least %d".formatted(age, MINIMUM_AGE),
                    "Verify the date of birth. Applicants under %d cannot apply independently"
                            .formatted(MINIMUM_AGE)));
        }

        if (age > IMPLAUSIBLE_AGE) {
            // Legal but almost certainly a typo, so flag for a human instead of rejecting outright.
            return List.of(Violation.of(FIELD,
                    "Student is %d years old, which is implausible".formatted(age),
                    "Confirm the date of birth is correct",
                    Severity.WARNING));
        }

        return List.of();
    }
}
