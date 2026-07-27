package io.github.wosunkwo.fafsa.domain;

/** Boxed integers so "not supplied" stays distinguishable from a supplied zero. */
public record Household(
        Integer numberInHousehold,
        Integer numberInCollege) {
}
