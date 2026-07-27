package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.MaritalStatus;
import io.github.wosunkwo.fafsa.domain.SpouseInfo;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class SsnFormatRuleTest {

    private final SsnFormatRule rule = new SsnFormatRule();

    @ParameterizedTest
    @ValueSource(strings = {"123456789", "234567891", "555112233"})
    @DisplayName("accepts any nine digits")
    void acceptsNineDigits(String ssn) {
        assertThat(evaluate(ssn)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "12345678",      // too short
            "1234567890",    // too long
            "invalid",       // not numeric
            "12345678a",     // partially numeric
            "123-45-6789",   // punctuation not accepted
            "",              // empty
            "   "            // whitespace only
    })
    @DisplayName("rejects anything that is not exactly nine digits")
    void rejectsMalformed(String ssn) {
        assertThat(evaluate(ssn)).singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("studentInfo.ssn"));
    }

    @Test
    @DisplayName("rejects a missing SSN")
    void rejectsMissing() {
        assertThat(evaluate(null)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "000000000",   // all zeroes, and an impossible area number
            "111111111",   // repeated digit, a classic filler value
            "666123456",   // area 666 is never issued
            "900123456"    // area 900+ is reserved for taxpayer IDs
    })
    @DisplayName("warns on nine digits the SSA would never issue, rather than rejecting outright")
    void warnsOnImpossibleSsn(String ssn) {
        assertThat(evaluate(ssn)).singleElement()
                .extracting(Violation::severity)
                .isEqualTo(Severity.WARNING);
    }

    @Test
    @DisplayName("also checks the spouse SSN when one is supplied")
    void checksSpouseSsn() {
        List<Violation> violations = rule.evaluate(anApplication()
                .withMaritalStatus(MaritalStatus.MARRIED)
                .withSpouse(new SpouseInfo("Alex", "Smith", "not-a-ssn"))
                .build());

        assertThat(violations).singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("spouseInfo.ssn"));
    }

    @Test
    @DisplayName("reports both SSNs when both are malformed")
    void reportsBothSsns() {
        List<Violation> violations = rule.evaluate(anApplication()
                .withSsn("bad")
                .withMaritalStatus(MaritalStatus.MARRIED)
                .withSpouse(new SpouseInfo("Alex", "Smith", "also-bad"))
                .build());

        assertThat(violations).extracting(Violation::field)
                .containsExactlyInAnyOrder("studentInfo.ssn", "spouseInfo.ssn");
    }

    @Test
    @DisplayName("leaves an absent spouse to the marital-status rule")
    void ignoresAbsentSpouse() {
        assertThat(rule.evaluate(anApplication()
                .withMaritalStatus(MaritalStatus.MARRIED)
                .withSpouse(null)
                .build())).isEmpty();
    }

    @Test
    @DisplayName("leaves a spouse with no SSN to the marital-status rule")
    void ignoresSpouseWithoutSsn() {
        assertThat(rule.evaluate(anApplication()
                .withMaritalStatus(MaritalStatus.MARRIED)
                .withSpouse(new SpouseInfo("Alex", "Smith", null))
                .build())).isEmpty();
    }

    @Test
    @DisplayName("reports missing student details rather than throwing")
    void handlesMissingStudentInfo() {
        assertThat(rule.evaluate(anApplication().withStudentInfo(null).build())).hasSize(1);
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-002");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }

    private List<Violation> evaluate(String ssn) {
        return rule.evaluate(anApplication().withSsn(ssn).build());
    }
}
