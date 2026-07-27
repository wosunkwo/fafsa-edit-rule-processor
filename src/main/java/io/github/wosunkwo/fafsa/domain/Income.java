package io.github.wosunkwo.fafsa.domain;

import java.math.BigDecimal;

/**
 * Monetary amounts use {@link BigDecimal} rather than a floating-point type: money must not
 * accumulate binary rounding error, and null must remain distinguishable from zero because
 * "parent income omitted" and "parent income is $0" are different findings.
 */
public record Income(
        BigDecimal studentIncome,
        BigDecimal parentIncome) {
}
