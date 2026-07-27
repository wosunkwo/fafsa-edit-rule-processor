package io.github.wosunkwo.fafsa.domain;

/** Case-insensitive on the wire; see {@code spring.jackson.mapper} settings in application.yml. */
public enum DependencyStatus {
    DEPENDENT,
    INDEPENDENT
}
