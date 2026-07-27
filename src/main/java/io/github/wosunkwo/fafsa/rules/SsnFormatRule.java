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
 * <p>Three tiers, because "not an SSN", "an SSN that cannot exist", and "an SSN that looks typed
 * to get past a form" are different claims and deserve different messages.
 *
 * <ol>
 *   <li><strong>ERROR</strong> — not nine digits. Cannot be processed at all.</li>
 *   <li><strong>WARNING, never assigned</strong> — nine digits in a range the Social Security
 *       Administration excludes from assignment.</li>
 *   <li><strong>WARNING, suspicious pattern</strong> — a structurally assignable number that is a
 *       well-known filler value, such as a single repeated digit.</li>
 * </ol>
 *
 * <p>The exclusions in tier 2 are quoted from SSA's number randomization guidance: area numbers
 * {@code 000}, {@code 666}, and {@code 900-999} are excluded from assignment, and randomization
 * assigns neither group number {@code 00} nor serial number {@code 0000}.
 * See <a href="https://www.ssa.gov/employer/randomization.html">SSA — SSN Randomization</a>.
 *
 * <p>Tier 3 is a heuristic, not a fact about issuance: {@code 111111111} decomposes into area
 * {@code 111}, group {@code 11}, serial {@code 1111}, none of which are excluded, so it is a
 * number SSA could legitimately have issued. It is flagged because it is overwhelmingly likely to
 * be filler — which is why its message says "commonly used as a placeholder" and does not claim
 * the number is unissuable.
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

        if (isNeverAssigned(ssn)) {
            violations.add(Violation.of(field,
                    "The %s SSN is nine digits but falls in a range the SSA does not assign"
                            .formatted(owner),
                    "Confirm the %s SSN against the Social Security card".formatted(owner),
                    Severity.WARNING));
        } else if (REPEATED_DIGIT.matcher(ssn).matches()) {
            violations.add(Violation.of(field,
                    "The %s SSN is a single repeated digit, commonly used as a placeholder"
                            .formatted(owner),
                    "Confirm the %s SSN against the Social Security card".formatted(owner),
                    Severity.WARNING));
        }
    }

    /**
     * Ranges the SSA excludes from assignment, so a number matching any of them cannot be a real
     * SSN regardless of how plausible it looks.
     */
    private boolean isNeverAssigned(String ssn) {
        String area = ssn.substring(0, 3);
        String group = ssn.substring(3, 5);
        String serial = ssn.substring(5);

        return area.equals("000")
                || area.equals("666")
                || area.charAt(0) == '9'   // 900-999
                || group.equals("00")
                || serial.equals("0000");
    }
}
