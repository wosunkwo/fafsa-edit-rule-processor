package io.github.wosunkwo.fafsa.engine;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Applies every configured {@link EditRule} to an application and aggregates the outcome.
 *
 * <p>Spring injects every {@code EditRule} bean on the classpath, which is the whole extensibility
 * story: a new rule is a new {@code @Component} and nothing here changes.
 *
 * <p>Two deliberate properties:
 * <ul>
 *   <li><strong>Collect, never stop early.</strong> An applicant should see every correction in
 *       one response rather than discovering them one resubmission at a time.</li>
 *   <li><strong>Isolate failures.</strong> A rule that throws is recorded as
 *       {@link RuleStatus#SYSTEM_ERROR} and the rest still run — one defective edit must not take
 *       down validation for an entire application.</li>
 * </ul>
 *
 * <p>The engine holds no per-request state, so a single instance serves concurrent requests and
 * batches can be evaluated in parallel.
 */
@Service
public class ValidationEngine {

    private static final Logger log = LoggerFactory.getLogger(ValidationEngine.class);

    private final List<EditRule> rules;
    private final RuleProperties properties;

    public ValidationEngine(List<EditRule> rules, RuleProperties properties) {
        // Sorted by id purely for presentation: results are stable and diffable across runs.
        // Evaluation order carries no meaning — rules cannot observe one another.
        this.rules = rules.stream()
                .sorted(Comparator.comparing(EditRule::id))
                .toList();
        this.properties = properties;
        log.info("Edit rule engine initialised with {} rule(s): {}",
                this.rules.size(), this.rules.stream().map(EditRule::id).toList());
    }

    /** The configured rules, for the catalogue endpoint. */
    public List<EditRule> rules() {
        return rules;
    }

    public ValidationReport validate(FafsaApplication application) {
        long startedAt = System.nanoTime();

        List<RuleResult> results = rules.stream()
                .map(rule -> evaluate(rule, application))
                .toList();

        List<Violation> violations = results.stream()
                .flatMap(result -> result.violations().stream())
                .toList();

        ValidationReport report = new ValidationReport(
                application.applicationId(),
                overallStatusOf(violations),
                summarise(results, violations),
                results,
                violations);

        log.info("Validated application={} status={} violations={} rules={} elapsedMs={}",
                application.applicationId(), report.overallStatus(), violations.size(),
                results.size(), (System.nanoTime() - startedAt) / 1_000_000);

        return report;
    }

    private RuleResult evaluate(EditRule rule, FafsaApplication application) {
        if (!properties.isEnabled(rule.id())) {
            return RuleResult.disabled(rule);
        }
        try {
            if (!rule.appliesTo(application)) {
                return RuleResult.skipped(rule);
            }
            Severity severity = properties.severityFor(rule.id(), rule.defaultSeverity());
            List<Violation> found = rule.evaluate(application).stream()
                    .map(violation -> violation.attributeTo(rule.id(), severity))
                    .toList();

            return found.isEmpty() ? RuleResult.passed(rule) : RuleResult.failed(rule, found);
        } catch (RuntimeException e) {
            // Contained on purpose: a broken rule degrades to one bad result, not a failed request.
            log.error("Rule {} failed on application {}", rule.id(), application.applicationId(), e);
            return RuleResult.systemError(rule);
        }
    }

    private OverallStatus overallStatusOf(List<Violation> violations) {
        if (violations.stream().anyMatch(v -> v.severity() == Severity.ERROR)) {
            return OverallStatus.INVALID;
        }
        if (violations.stream().anyMatch(v -> v.severity() == Severity.WARNING)) {
            return OverallStatus.VALID_WITH_WARNINGS;
        }
        return OverallStatus.VALID;
    }

    private ValidationReport.Summary summarise(List<RuleResult> results, List<Violation> violations) {
        Map<Severity, Long> bySeverity = new EnumMap<>(Severity.class);
        for (Violation violation : violations) {
            bySeverity.merge(violation.severity(), 1L, Long::sum);
        }
        return new ValidationReport.Summary(
                results.size(),
                countWithStatus(results, RuleStatus.PASSED),
                countWithStatus(results, RuleStatus.FAILED),
                countWithStatus(results, RuleStatus.SKIPPED),
                bySeverity);
    }

    private int countWithStatus(List<RuleResult> results, RuleStatus status) {
        return (int) results.stream().filter(result -> result.status() == status).count();
    }
}
