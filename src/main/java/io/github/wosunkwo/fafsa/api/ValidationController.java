package io.github.wosunkwo.fafsa.api;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.engine.RuleProperties;
import io.github.wosunkwo.fafsa.engine.ValidationEngine;
import io.github.wosunkwo.fafsa.engine.ValidationReport;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HTTP surface for the edit processor.
 *
 * <p><strong>An invalid application is still a successful request.</strong> Validation that finds
 * violations returns {@code 200} with an {@code INVALID} report — the service was asked a question
 * and answered it. {@code 400} is reserved for input the service could not read at all, such as
 * malformed JSON. Conflating the two would force clients to parse error bodies to tell "your data
 * is wrong" from "your request is wrong".
 */
@RestController
@RequestMapping("/api/v1")
@Validated
public class ValidationController {

    /** Bounded so a single request cannot be used to exhaust the service's memory. */
    private static final int MAX_BATCH_SIZE = 1_000;

    private final ValidationEngine engine;
    private final RuleProperties properties;

    public ValidationController(ValidationEngine engine, RuleProperties properties) {
        this.engine = engine;
        this.properties = properties;
    }

    @PostMapping("/applications/validate")
    public ValidationReport validate(@RequestBody @NotNull FafsaApplication application) {
        return engine.validate(application);
    }

    /**
     * Validates many applications in one call.
     *
     * <p>Evaluated in parallel, which is safe only because rules are stateless and never read one
     * another's results — the same property that makes rule ordering irrelevant.
     */
    @PostMapping("/applications/validate/batch")
    public List<ValidationReport> validateBatch(
            @RequestBody @NotEmpty @Size(max = MAX_BATCH_SIZE) List<FafsaApplication> applications) {
        return applications.parallelStream()
                .map(engine::validate)
                .toList();
    }

    /**
     * The active rule catalogue, reflecting configuration overrides.
     *
     * <p>Generated from rule metadata rather than maintained by hand, so it cannot drift from what
     * the service actually enforces.
     */
    @GetMapping("/rules")
    public List<RuleSummary> rules() {
        return engine.rules().stream()
                .map(rule -> RuleSummary.from(rule,
                        properties.severityFor(rule.id(), rule.defaultSeverity()),
                        properties.isEnabled(rule.id())))
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
    }
}
