package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * EDIT-006 — the state of legal residence must be a US state, DC, or a territory.
 *
 * <p>Territories are included because their residents are eligible for federal student aid;
 * omitting them would wrongly reject real applicants from Puerto Rico and Guam.
 *
 * <p>Case and surrounding whitespace are normalised rather than rejected. {@code "ca"} is not a
 * mistake an applicant needs told about — it is the same answer as {@code "CA"}, and treating
 * presentation as a business error generates noise that hides genuine problems.
 */
@Component
public class StateCodeRule implements EditRule {

    /** A {@link Set} for O(1) membership, since this runs on every application. */
    private static final Set<String> VALID_CODES = Set.of(
            "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "FL", "GA",
            "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME", "MD",
            "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ",
            "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC",
            "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI", "WY",
            "DC",                                 // District of Columbia
            "AS", "GU", "MP", "PR", "VI",         // territories
            "FM", "MH", "PW");                    // freely associated states

    private static final String FIELD = "stateOfResidence";

    @Override
    public String id() {
        return "EDIT-006";
    }

    @Override
    public String description() {
        return "State of legal residence must be a valid US state or territory code";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        String state = application.stateOfResidence();

        if (state == null || state.isBlank()) {
            return List.of(Violation.of(FIELD,
                    "State of legal residence is required",
                    "Supply the two-letter state or territory code, for example CA"));
        }

        if (!VALID_CODES.contains(state.strip().toUpperCase(Locale.US))) {
            return List.of(Violation.of(FIELD,
                    "'%s' is not a valid US state or territory code".formatted(state),
                    "Use the two-letter postal abbreviation, for example CA for California"));
        }

        return List.of();
    }
}
