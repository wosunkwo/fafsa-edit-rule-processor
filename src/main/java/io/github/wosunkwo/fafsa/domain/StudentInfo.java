package io.github.wosunkwo.fafsa.domain;

import java.time.LocalDate;

public record StudentInfo(
        String firstName,
        String lastName,
        String ssn,
        LocalDate dateOfBirth) {
}
