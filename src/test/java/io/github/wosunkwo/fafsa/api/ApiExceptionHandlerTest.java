package io.github.wosunkwo.fafsa.api;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The catch-all handler is exercised directly. Provoking it through MockMvc would mean breaking a
 * bean on purpose, which tests the sabotage rather than the handler.
 */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    @DisplayName("maps an unexpected failure to 500 without leaking internals")
    void mapsUnexpectedFailure() {
        ProblemDetail problem =
                handler.handleUnexpected(new IllegalStateException("connection pool exhausted"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(problem.getTitle()).isEqualTo("Internal error");
        assertThat(problem.getDetail())
                .isNotNull()
                .doesNotContain("connection pool exhausted")
                .doesNotContain("IllegalStateException");
    }

    @Test
    @DisplayName("maps a constraint violation to 400")
    void mapsConstraintViolation() {
        ProblemDetail problem =
                handler.handleConstraintViolation(new ConstraintViolationException(Set.of()));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getTitle()).isEqualTo("Invalid request");
    }
}
