package io.github.wosunkwo.fafsa.api;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonParseException;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;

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

    @Test
    @DisplayName("reports the position a parse failed at, so the caller can find their bug")
    void reportsParsePosition() {
        ProblemDetail problem = handler.handleUnreadable(unreadable(
                new JsonParseException(null, "unexpected character",
                        new JsonLocation(null, -1L, 15, 24))));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getProperties())
                .containsEntry("line", 15)
                .containsEntry("column", 24);
        assertThat(problem.getDetail()).contains("line 15", "column 24");
    }

    /**
     * The reason position is safe to return and the parser's own message is not: Jackson quotes the
     * text it choked on, which in this service is applicant data.
     */
    @Test
    @DisplayName("never echoes the parser message or the body content it quotes")
    void neverEchoesBodyContent() {
        ProblemDetail problem = handler.handleUnreadable(unreadable(
                new JsonParseException(null, "Unexpected character in \"ssn\": \"123456789\"",
                        new JsonLocation(null, -1L, 3, 7))));

        assertThat(problem.getDetail())
                .isNotNull()
                .doesNotContain("123456789")
                .doesNotContain("Unexpected character")
                .doesNotContain("JsonParseException");
        assertThat(problem.getProperties()).containsOnlyKeys("line", "column");
    }

    @Test
    @DisplayName("omits position when the failure carries none, rather than reporting a bogus one")
    void omitsUnknownPosition() {
        ProblemDetail problem = handler.handleUnreadable(
                new HttpMessageNotReadableException("required body is missing",
                        new MockHttpInputMessage(new byte[0])));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getDetail()).isNotNull().doesNotContain("line");
        assertThat(problem.getProperties()).isNull();
    }

    @Test
    @DisplayName("omits position when Jackson reports an unknown line")
    void omitsUnknownLine() {
        ProblemDetail problem = handler.handleUnreadable(unreadable(
                new JsonParseException(null, "no position",
                        new JsonLocation(null, -1L, -1, -1))));

        assertThat(problem.getDetail()).isNotNull().doesNotContain("line");
        assertThat(problem.getProperties()).isNull();
    }

    @Test
    @DisplayName("reports a known line even when the column is unknown")
    void reportsLineWithoutColumn() {
        ProblemDetail problem = handler.handleUnreadable(unreadable(
                new JsonParseException(null, "line only",
                        new JsonLocation(null, -1L, 7, -1))));

        assertThat(problem.getProperties()).containsOnlyKeys("line").containsEntry("line", 7);
        assertThat(problem.getDetail()).contains("line 7").doesNotContain("column");
    }

    @Test
    @DisplayName("finds the position through a wrapped cause chain")
    void findsPositionThroughCauseChain() {
        JsonParseException parse = new JsonParseException(null, "boom",
                new JsonLocation(null, -1L, 9, 2));
        ProblemDetail problem = handler.handleUnreadable(new HttpMessageNotReadableException(
                "wrapped", new IllegalStateException("intermediate", parse),
                new MockHttpInputMessage(new byte[0])));

        assertThat(problem.getProperties()).containsEntry("line", 9);
    }

    private HttpMessageNotReadableException unreadable(Throwable cause) {
        return new HttpMessageNotReadableException(
                "not readable", cause, new MockHttpInputMessage(new byte[0]));
    }
}
