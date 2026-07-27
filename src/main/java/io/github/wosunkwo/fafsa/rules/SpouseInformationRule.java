package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.MaritalStatus;
import io.github.wosunkwo.fafsa.domain.SpouseInfo;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * EDIT-007 — a married student must identify their spouse.
 *
 * <p>This rule establishes that the spouse's details are <em>present</em>. Whether the spouse SSN
 * is well-formed belongs to {@link SsnFormatRule}; keeping the two apart means each fact is
 * asserted in exactly one place and the pair can never disagree.
 */
@Component
public class SpouseInformationRule implements EditRule {

    @Override
    public String id() {
        return "EDIT-007";
    }

    @Override
    public String description() {
        return "Spouse information is required when the student is married";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public boolean appliesTo(FafsaApplication application) {
        return application.maritalStatus() == MaritalStatus.MARRIED;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        SpouseInfo spouse = application.spouseInfo();

        if (spouse == null) {
            return List.of(Violation.of("spouseInfo",
                    "Spouse information is required for a married student",
                    "Supply the spouse's first name, last name, and SSN"));
        }

        List<Violation> violations = new ArrayList<>();
        require(violations, "spouseInfo.firstName", "first name", spouse.firstName());
        require(violations, "spouseInfo.lastName", "last name", spouse.lastName());
        require(violations, "spouseInfo.ssn", "SSN", spouse.ssn());
        return violations;
    }

    private void require(List<Violation> violations, String field, String label, String value) {
        if (value == null || value.isBlank()) {
            violations.add(Violation.of(field,
                    "Spouse %s is required for a married student".formatted(label),
                    "Supply the spouse's %s".formatted(label)));
        }
    }
}
