package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.Household;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class HouseholdCollegeCountRuleTest {

    private final HouseholdCollegeCountRule rule = new HouseholdCollegeCountRule();

    @Test
    @DisplayName("passes when fewer household members are in college than in the household")
    void passesNormalHousehold() {
        assertThat(rule.evaluate(anApplication().withHousehold(4, 1).build())).isEmpty();
    }

    @Test
    @DisplayName("passes when everyone in the household is in college")
    void passesWhenAllInCollege() {
        assertThat(rule.evaluate(anApplication().withHousehold(2, 2).build())).isEmpty();
    }

    @Test
    @DisplayName("fails when more are in college than live in the household")
    void failsWhenCollegeExceedsHousehold() {
        List<Violation> violations =
                rule.evaluate(anApplication().withHousehold(2, 5).build());

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.field()).isEqualTo("household.numberInCollege");
            assertThat(v.message()).contains("5").contains("2");
        });
    }

    @Test
    @DisplayName("fails a household size below one, since the student is always a member")
    void failsNonPositiveHousehold() {
        assertThat(rule.evaluate(anApplication().withHousehold(0, 0).build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("household.numberInHousehold"));
    }

    @Test
    @DisplayName("fails a negative number in college")
    void failsNegativeCollegeCount() {
        assertThat(rule.evaluate(anApplication().withHousehold(4, -1).build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("household.numberInCollege"));
    }

    @Test
    @DisplayName("reports a missing household count rather than throwing")
    void failsMissingHouseholdCount() {
        assertThat(rule.evaluate(anApplication().withHousehold(null, 1).build())).hasSize(1);
    }

    @Test
    @DisplayName("reports a missing college count rather than throwing")
    void failsMissingCollegeCount() {
        assertThat(rule.evaluate(anApplication().withHousehold(4, null).build())).hasSize(1);
    }

    @Test
    @DisplayName("reports a missing household block rather than throwing")
    void failsMissingHouseholdBlock() {
        assertThat(rule.evaluate(anApplication().withHousehold((Household) null).build()))
                .hasSize(1);
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-005");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }
}
