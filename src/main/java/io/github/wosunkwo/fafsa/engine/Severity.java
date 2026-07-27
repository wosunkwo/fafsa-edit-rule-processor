package io.github.wosunkwo.fafsa.engine;

/**
 * How much a violation matters.
 *
 * <p>Declared most-severe-first so {@link Comparable} ordering sorts findings the way a caseworker
 * wants to read them.
 */
public enum Severity {

    /** Blocks processing. The application cannot be accepted until it is corrected. */
    ERROR,

    /** Accepted, but flagged: the value is legal yet unusual enough to warrant human review. */
    WARNING,

    /** Informational only. Never affects the overall outcome. */
    INFO
}
