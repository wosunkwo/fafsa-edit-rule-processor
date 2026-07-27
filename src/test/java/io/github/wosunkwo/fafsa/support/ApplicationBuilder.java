package io.github.wosunkwo.fafsa.support;

import io.github.wosunkwo.fafsa.domain.DependencyStatus;
import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Household;
import io.github.wosunkwo.fafsa.domain.Income;
import io.github.wosunkwo.fafsa.domain.MaritalStatus;
import io.github.wosunkwo.fafsa.domain.SpouseInfo;
import io.github.wosunkwo.fafsa.domain.StudentInfo;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Test-only fixture builder.
 *
 * <p>Rule tests differ from a valid baseline by exactly one field, and saying so directly —
 * {@code anApplication().withSsn("abc")} — keeps each test about its rule instead of about
 * object construction. This lives in {@code src/test} deliberately: production code uses plain
 * record constructors and needs no builder.
 */
public final class ApplicationBuilder {

    private String applicationId = "APP-TEST-001";
    private StudentInfo studentInfo =
            new StudentInfo("Jane", "Smith", "123456789", LocalDate.of(2003, 5, 15));
    private DependencyStatus dependencyStatus = DependencyStatus.DEPENDENT;
    private MaritalStatus maritalStatus = MaritalStatus.SINGLE;
    private SpouseInfo spouseInfo;
    private Household household = new Household(4, 1);
    private Income income = new Income(BigDecimal.valueOf(5_000), BigDecimal.valueOf(65_000));
    private String stateOfResidence = "CA";

    private ApplicationBuilder() {
    }

    /** A baseline application that violates no rule; each test perturbs one field. */
    public static ApplicationBuilder anApplication() {
        return new ApplicationBuilder();
    }

    public ApplicationBuilder withApplicationId(String value) {
        this.applicationId = value;
        return this;
    }

    public ApplicationBuilder withStudentInfo(StudentInfo value) {
        this.studentInfo = value;
        return this;
    }

    public ApplicationBuilder withStudentName(String firstName, String lastName) {
        this.studentInfo = new StudentInfo(firstName, lastName,
                studentInfo.ssn(), studentInfo.dateOfBirth());
        return this;
    }

    public ApplicationBuilder withSsn(String value) {
        this.studentInfo = new StudentInfo(studentInfo.firstName(), studentInfo.lastName(),
                value, studentInfo.dateOfBirth());
        return this;
    }

    public ApplicationBuilder withDateOfBirth(LocalDate value) {
        this.studentInfo = new StudentInfo(studentInfo.firstName(), studentInfo.lastName(),
                studentInfo.ssn(), value);
        return this;
    }

    public ApplicationBuilder withDependencyStatus(DependencyStatus value) {
        this.dependencyStatus = value;
        return this;
    }

    public ApplicationBuilder withMaritalStatus(MaritalStatus value) {
        this.maritalStatus = value;
        return this;
    }

    public ApplicationBuilder withSpouse(SpouseInfo value) {
        this.spouseInfo = value;
        return this;
    }

    public ApplicationBuilder withHousehold(Integer inHousehold, Integer inCollege) {
        this.household = new Household(inHousehold, inCollege);
        return this;
    }

    public ApplicationBuilder withHousehold(Household value) {
        this.household = value;
        return this;
    }

    public ApplicationBuilder withIncome(Income value) {
        this.income = value;
        return this;
    }

    public ApplicationBuilder withIncome(Long studentIncome, Long parentIncome) {
        this.income = new Income(
                studentIncome == null ? null : BigDecimal.valueOf(studentIncome),
                parentIncome == null ? null : BigDecimal.valueOf(parentIncome));
        return this;
    }

    public ApplicationBuilder withState(String value) {
        this.stateOfResidence = value;
        return this;
    }

    public FafsaApplication build() {
        return new FafsaApplication(applicationId, studentInfo, dependencyStatus, maritalStatus,
                spouseInfo, household, income, stateOfResidence);
    }
}
