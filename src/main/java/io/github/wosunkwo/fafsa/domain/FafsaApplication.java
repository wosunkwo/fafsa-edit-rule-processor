package io.github.wosunkwo.fafsa.domain;

/**
 * A submitted FAFSA application.
 *
 * <p>Every field is deliberately nullable. Missing or malformed <em>business</em> data is a
 * finding for the rule engine to report, not a deserialization failure — an applicant who omits
 * their income should receive an actionable edit message, not an opaque HTTP 400. Only
 * structurally unparseable input (bad JSON, unknown enum constant) is rejected at the API edge.
 */
public record FafsaApplication(
        String applicationId,
        StudentInfo studentInfo,
        DependencyStatus dependencyStatus,
        MaritalStatus maritalStatus,
        SpouseInfo spouseInfo,
        Household household,
        Income income,
        String stateOfResidence) {
}
