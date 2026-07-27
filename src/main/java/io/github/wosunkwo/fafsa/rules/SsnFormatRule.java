package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.SpouseInfo;
import io.github.wosunkwo.fafsa.domain.StudentInfo;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * EDIT-002 — every supplied SSN must be nine digits.
 *
 * <p>Two tiers, because "not an SSN" and "not a plausible SSN" call for different responses. A
 * value that is not nine digits cannot be processed at all and is an ERROR. A value that is nine
 * digits but one the Social Security Administration never issues — area {@code 000}, {@code 666},
 * or {@code 900+}, or a single repeated digit — is usually a placeholder someone typed to get past
 * a form, so it is flagged for review rather than rejected outright.
 */
@Component
public class SsnFormatRule implements EditRule {

    private static final Pattern NINE_DIGITS = Pattern.compile("\\d{9}");
    private static final Pattern REPEATED_DIGIT = Pattern.compile("(\\d)\\1{8}");

    @Override
    public String id() {
        return "EDIT-002";
    }

    @Override
    public String description() {
        return "SSN must be exactly 9 digits";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        List<Violation> violations = new ArrayList<>();

        StudentInfo student = application.studentInfo();
        check(violations, "studentInfo.ssn", "student", student == null ? null : student.ssn(), true);

        // An absent spouse is EDIT-007's business; this rule only judges an SSN that was supplied.
        SpouseInfo spouse = application.spouseInfo();
        if (spouse != null) {
            check(violations, "spouseInfo.ssn", "spouse", spouse.ssn(), false);
        }

        return violations;
    }

    private void check(List<Violation> violations, String field, String owner,
                       String ssn, boolean required) {
        if (ssn == null || ssn.isBlank()) {
            if (required) {
                violations.add(Violation.of(field,
                        "The %s SSN is required".formatted(owner),
                        "Supply the 9-digit %s SSN without dashes or spaces".formatted(owner)));
            }
            return;
        }

        if (!NINE_DIGITS.matcher(ssn).matches()) {
            violations.add(Violation.of(field,
                    "The %s SSN must be exactly 9 digits".formatted(owner),
                    "Enter the 9-digit %s SSN without dashes or spaces".formatted(owner)));
            return;
        }

        if (isNeverIssued(ssn)) {
            violations.add(Violation.of(field,
                    "The %s SSN is a valid length but is not a number the SSA issues"
                            .formatted(owner),
                    "Confirm the %s SSN against the Social Security card".formatted(owner),
                    Severity.WARNING));
        }
    }

    private boolean isNeverIssued(String ssn) {
        String area = ssn.substring(0, 3);
        return area.equals("000")
                || area.equals("666")
                || area.charAt(0) == '9'
                || REPEATED_DIGIT.matcher(ssn).matches();
    }
}
