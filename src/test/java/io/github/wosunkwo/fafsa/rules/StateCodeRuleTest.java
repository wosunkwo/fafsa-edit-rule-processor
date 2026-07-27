package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class StateCodeRuleTest {

    private final StateCodeRule rule = new StateCodeRule();

    @ParameterizedTest
    @ValueSource(strings = {"CA", "NY", "TX", "AK", "HI", "DC"})
    @DisplayName("accepts the fifty states and the District of Columbia")
    void acceptsStates(String state) {
        assertThat(evaluate(state)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PR", "GU", "VI", "AS", "MP"})
    @DisplayName("accepts US territories, whose residents are eligible for federal aid")
    void acceptsTerritories(String state) {
        assertThat(evaluate(state)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ca", "Ca", " ca "})
    @DisplayName("accepts lower case and surrounding whitespace, which are not business errors")
    void normalisesInput(String state) {
        assertThat(evaluate(state)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"XX", "ZZ", "California", "C", "12"})
    @DisplayName("rejects anything that is not a US state or territory code")
    void rejectsInvalidCodes(String state) {
        assertThat(evaluate(state)).singleElement().satisfies(v -> {
            assertThat(v.field()).isEqualTo("stateOfResidence");
            assertThat(v.remediation()).isNotBlank();
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("reports an absent state of residence")
    void rejectsMissing(String state) {
        assertThat(evaluate(state)).hasSize(1);
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-006");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }

    private List<Violation> evaluate(String state) {
        return rule.evaluate(anApplication().withState(state).build());
    }
}
