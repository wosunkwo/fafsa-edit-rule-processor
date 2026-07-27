package io.github.wosunkwo.fafsa.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RuleResultTest {

    @Test
    @DisplayName("treats a null violation list as no violations")
    void normalisesNullViolations() {
        RuleResult result = new RuleResult("EDIT-000", "test", RuleStatus.PASSED, null);

        assertThat(result.violations()).isEmpty();
    }

    @Test
    @DisplayName("defends against a caller mutating the list it handed in")
    void copiesSuppliedViolations() {
        List<Violation> mutable = new ArrayList<>();
        mutable.add(Violation.of("field", "message", "fix"));

        RuleResult result = new RuleResult("EDIT-000", "test", RuleStatus.FAILED, mutable);
        mutable.clear();

        assertThat(result.violations()).hasSize(1);
        assertThatThrownBy(() -> result.violations().add(Violation.of("a", "b", "c")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
