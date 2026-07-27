package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.MaritalStatus;
import io.github.wosunkwo.fafsa.domain.SpouseInfo;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class SpouseInformationRuleTest {

    private final SpouseInformationRule rule = new SpouseInformationRule();

    @Test
    @DisplayName("applies to a married student")
    void appliesToMarried() {
        assertThat(rule.appliesTo(married().build())).isTrue();
    }

    @Test
    @DisplayName("does not apply to a single student")
    void skipsSingle() {
        assertThat(rule.appliesTo(anApplication()
                .withMaritalStatus(MaritalStatus.SINGLE).build())).isFalse();
    }

    @Test
    @DisplayName("does not apply when marital status was never supplied")
    void skipsUnknownMaritalStatus() {
        assertThat(rule.appliesTo(anApplication()
                .withMaritalStatus(null).build())).isFalse();
    }

    @Test
    @DisplayName("passes when the spouse is fully identified")
    void passesWithCompleteSpouse() {
        assertThat(rule.evaluate(married()
                .withSpouse(new SpouseInfo("Alex", "Smith", "234567891"))
                .build())).isEmpty();
    }

    @Test
    @DisplayName("fails when the spouse block is missing entirely")
    void failsWithoutSpouse() {
        assertThat(rule.evaluate(married().withSpouse(null).build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("spouseInfo"));
    }

    @Test
    @DisplayName("fails when the spouse last name is missing")
    void failsWithoutSpouseLastName() {
        assertThat(rule.evaluate(married()
                .withSpouse(new SpouseInfo("Alex", null, "234567891"))
                .build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("spouseInfo.lastName"));
    }

    @Test
    @DisplayName("fails when the spouse first name is missing")
    void failsWithoutSpouseFirstName() {
        assertThat(rule.evaluate(married()
                .withSpouse(new SpouseInfo("", "Smith", "234567891"))
                .build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("spouseInfo.firstName"));
    }

    @Test
    @DisplayName("fails when the spouse SSN is missing")
    void failsWithoutSpouseSsn() {
        assertThat(rule.evaluate(married()
                .withSpouse(new SpouseInfo("Alex", "Smith", "  "))
                .build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("spouseInfo.ssn"));
    }

    @Test
    @DisplayName("reports every missing spouse detail at once")
    void reportsAllMissingDetails() {
        List<Violation> violations = rule.evaluate(married()
                .withSpouse(new SpouseInfo(null, null, null))
                .build());

        assertThat(violations).extracting(Violation::field)
                .containsExactlyInAnyOrder("spouseInfo.firstName", "spouseInfo.lastName",
                        "spouseInfo.ssn");
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-007");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }

    private static io.github.wosunkwo.fafsa.support.ApplicationBuilder married() {
        return anApplication().withMaritalStatus(MaritalStatus.MARRIED);
    }
}
