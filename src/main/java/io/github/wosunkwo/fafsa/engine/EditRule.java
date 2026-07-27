package io.github.wosunkwo.fafsa.engine;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;

import java.util.List;

/**
 * One validation edit.
 *
 * <p>Implementations are discovered by Spring, so adding a rule means adding one
 * {@code @Component} that implements this interface — no registry to update, no engine change.
 *
 * <p><strong>Contract.</strong> An implementation must be:
 * <ul>
 *   <li><em>pure</em> — it reads only the application passed in, never another rule's result.
 *       This is what makes rule order irrelevant and batch evaluation safely parallel.</li>
 *   <li><em>stateless</em> — rules are singletons shared across concurrent requests.</li>
 *   <li><em>null-tolerant</em> — any field may be absent; a missing value is either this rule's
 *       finding to report or another rule's business, never a {@code NullPointerException}.</li>
 * </ul>
 */
public interface EditRule {

    /** Stable identifier used in responses and as the configuration key, e.g. {@code EDIT-001}. */
    String id();

    /** Human-readable statement of what the rule enforces. Surfaced by the rule catalogue API. */
    String description();

    /** Severity applied to violations that do not pin their own. Overridable in configuration. */
    Severity defaultSeverity();

    /**
     * Whether this rule has anything to say about this application. Conditional edits — parent
     * income only matters for dependents, spouse details only for married filers — return
     * {@code false} here and are reported as {@code SKIPPED} rather than silently omitted, so a
     * reviewer can prove the rule was considered.
     */
    default boolean appliesTo(FafsaApplication application) {
        return true;
    }

    /** Evaluates the application. An empty list means the rule passed. */
    List<Violation> evaluate(FafsaApplication application);
}
