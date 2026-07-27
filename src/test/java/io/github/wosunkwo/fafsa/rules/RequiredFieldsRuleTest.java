package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.DependencyStatus;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.domain.MaritalStatus;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class RequiredFieldsRuleTest {

    private final RequiredFieldsRule rule = new RequiredFieldsRule();

    @Test
    @DisplayName("passes a fully populated application")
    void passesCompleteApplication() {
        assertThat(rule.evaluate(anApplication().build())).isEmpty();
    }

    @Test
    @DisplayName("applies to every application, since these fields are never optional")
    void alwaysApplies() {
        assertThat(rule.appliesTo(anApplication().build())).isTrue();
        assertThat(rule.appliesTo(anApplication()
                .withDependencyStatus(null)
                .withMaritalStatus(null)
                .build())).isTrue();
    }

    @Nested
    @DisplayName("gate fields")
    class GateFields {

        @Test
        @DisplayName("reports an absent dependency status, which would otherwise skip EDIT-003")
        void reportsMissingDependencyStatus() {
            assertThat(evaluate(anApplication().withDependencyStatus(null)))
                    .singleElement()
                    .satisfies(v -> {
                        assertThat(v.field()).isEqualTo("dependencyStatus");
                        assertThat(v.remediation()).isNotBlank();
                    });
        }

        @Test
        @DisplayName("reports an absent marital status, which would otherwise skip EDIT-007")
        void reportsMissingMaritalStatus() {
            assertThat(evaluate(anApplication().withMaritalStatus(null)))
                    .singleElement()
                    .satisfies(v -> assertThat(v.field()).isEqualTo("maritalStatus"));
        }

        @Test
        @DisplayName("accepts either dependency status")
        void acceptsEitherDependencyStatus() {
            for (DependencyStatus status : DependencyStatus.values()) {
                assertThat(evaluate(anApplication().withDependencyStatus(status))).isEmpty();
            }
        }

        @Test
        @DisplayName("accepts every marital status")
        void acceptsEveryMaritalStatus() {
            for (MaritalStatus status : MaritalStatus.values()) {
                assertThat(evaluate(anApplication().withMaritalStatus(status))).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("student name")
    class StudentName {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("reports an absent or blank first name")
        void reportsMissingFirstName(String firstName) {
            assertThat(evaluate(anApplication().withStudentName(firstName, "Smith")))
                    .singleElement()
                    .satisfies(v -> assertThat(v.field()).isEqualTo("studentInfo.firstName"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("reports an absent or blank last name")
        void reportsMissingLastName(String lastName) {
            assertThat(evaluate(anApplication().withStudentName("Jane", lastName)))
                    .singleElement()
                    .satisfies(v -> assertThat(v.field()).isEqualTo("studentInfo.lastName"));
        }

        @Test
        @DisplayName("names the missing leaf fields when student info is absent entirely")
        void namesLeafFieldsWhenStudentInfoAbsent() {
            assertThat(evaluate(anApplication().withStudentInfo(null)))
                    .extracting(Violation::field)
                    .containsExactly("studentInfo.firstName", "studentInfo.lastName");
        }
    }

    @Nested
    @DisplayName("student income")
    class StudentIncome {

        @Test
        @DisplayName("reports an absent student income, which no other rule owned")
        void reportsMissingStudentIncome() {
            assertThat(evaluate(anApplication().withIncome(null, 65_000L)))
                    .singleElement()
                    .satisfies(v -> assertThat(v.field()).isEqualTo("income.studentIncome"));
        }

        @Test
        @DisplayName("names the leaf field when the income object is absent entirely")
        void namesLeafFieldWhenIncomeAbsent() {
            assertThat(evaluate(anApplication().withIncome((Income) null)))
                    .extracting(Violation::field)
                    .containsExactly("income.studentIncome");
        }

        @Test
        @DisplayName("accepts a reported income of zero, which is an answer rather than a gap")
        void acceptsZeroIncome() {
            assertThat(evaluate(anApplication()
                    .withIncome(new Income(BigDecimal.ZERO, BigDecimal.valueOf(65_000)))))
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("reports every missing field at once so one pass can fix them all")
    void reportsAllMissingFieldsTogether() {
        List<Violation> violations = evaluate(anApplication()
                .withStudentInfo(null)
                .withDependencyStatus(null)
                .withMaritalStatus(null)
                .withIncome((Income) null));

        assertThat(violations).extracting(Violation::field).containsExactlyInAnyOrder(
                "studentInfo.firstName", "studentInfo.lastName",
                "dependencyStatus", "maritalStatus", "income.studentIncome");
        assertThat(violations).allSatisfy(v -> {
            assertThat(v.message()).isNotBlank();
            assertThat(v.remediation()).isNotBlank();
            // Severity is left unpinned so operators can retune the whole rule from configuration.
            assertThat(v.severity()).isNull();
        });
    }

    @Test
    @DisplayName("leaves spouse details to EDIT-007 rather than duplicating them")
    void doesNotDuplicateSpouseChecks() {
        assertThat(evaluate(anApplication()
                .withMaritalStatus(MaritalStatus.MARRIED)
                .withSpouse(null)))
                .isEmpty();
    }

    @Test
    @DisplayName("does not require an application id, which the submitting system assigns")
    void doesNotRequireApplicationId() {
        assertThat(evaluate(anApplication().withApplicationId(null))).isEmpty();
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-008");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }

    private List<Violation> evaluate(io.github.wosunkwo.fafsa.support.ApplicationBuilder builder) {
        return rule.evaluate(builder.build());
    }
}
