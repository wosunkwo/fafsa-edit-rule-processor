package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The clock is fixed at 2026-07-26 so birthday-boundary assertions stay true forever; a rule that
 * reads {@code LocalDate.now()} directly would start failing on the day its fixtures aged out.
 */
class StudentAgeRuleTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-07-26T12:00:00Z"), ZoneOffset.UTC);

    private final StudentAgeRule rule = new StudentAgeRule(FIXED_CLOCK);

    @Test
    @DisplayName("passes a student comfortably over 14")
    void passesTypicalStudent() {
        assertThat(evaluate(LocalDate.of(2003, 5, 15))).isEmpty();
    }

    @Test
    @DisplayName("passes a student who turned 14 today")
    void passesOnFourteenthBirthday() {
        assertThat(evaluate(LocalDate.of(2012, 7, 26))).isEmpty();
    }

    @Test
    @DisplayName("fails a student one day short of 14")
    void failsDayBeforeFourteenthBirthday() {
        List<Violation> violations = evaluate(LocalDate.of(2012, 7, 27));

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.field()).isEqualTo("studentInfo.dateOfBirth");
            assertThat(v.message()).contains("14");
            assertThat(v.remediation()).isNotBlank();
        });
    }

    @Test
    @DisplayName("fails a clearly under-age applicant")
    void failsYoungChild() {
        assertThat(evaluate(LocalDate.of(2015, 1, 1))).hasSize(1);
    }

    @Test
    @DisplayName("flags an implausibly old applicant as a warning, not a rejection")
    void warnsOnImplausibleAge() {
        List<Violation> violations = evaluate(LocalDate.of(1890, 1, 1));

        assertThat(violations).singleElement()
                .extracting(Violation::severity)
                .isEqualTo(Severity.WARNING);
    }

    @Test
    @DisplayName("fails a date of birth in the future")
    void failsFutureDateOfBirth() {
        assertThat(evaluate(LocalDate.of(2030, 1, 1))).hasSize(1);
    }

    @Test
    @DisplayName("reports a missing date of birth rather than throwing")
    void failsMissingDateOfBirth() {
        assertThat(evaluate(null)).hasSize(1);
    }

    @Test
    @DisplayName("reports missing student details rather than throwing")
    void handlesMissingStudentInfo() {
        List<Violation> violations =
                rule.evaluate(anApplication().withStudentInfo(null).build());

        assertThat(violations).hasSize(1);
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-001");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }

    private List<Violation> evaluate(LocalDate dateOfBirth) {
        return rule.evaluate(anApplication().withDateOfBirth(dateOfBirth).build());
    }
}
