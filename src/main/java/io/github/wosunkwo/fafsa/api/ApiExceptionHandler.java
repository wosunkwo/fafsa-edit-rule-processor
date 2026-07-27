package io.github.wosunkwo.fafsa.api;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Translates failures into RFC 9457 problem details.
 *
 * <p>Two things this deliberately does not do: leak stack traces or class names to callers, and
 * report business problems here. Anything an applicant can fix is a violation in the validation
 * report; this handler only sees requests the service could not process at all.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Malformed JSON, a bad date, or an unrecognised enum constant. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        log.warn("Rejected unreadable request body: {}", e.getMostSpecificCause().getMessage());

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setTitle("Malformed request body");
        problem.setDetail("The request body could not be parsed as a FAFSA application. "
                + "Check that the JSON is well formed, dates use YYYY-MM-DD, and "
                + "dependencyStatus and maritalStatus use the documented values.");
        return problem;
    }

    /** Envelope-level constraints, such as an empty or oversized batch. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException e) {
        log.warn("Rejected request failing envelope constraints: {}", e.getMessage());

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setTitle("Invalid request");
        problem.setDetail("The request did not meet the endpoint's constraints. "
                + "A batch must contain between 1 and 1000 applications.");
        return problem;
    }

    /**
     * Last line of defence. The engine already isolates a misbehaving rule, so reaching this means
     * something outside rule evaluation broke; the detail stays generic while the log keeps the
     * full cause.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e) {
        log.error("Unhandled failure while processing request", e);

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        problem.setTitle("Internal error");
        problem.setDetail("The request could not be processed. Please retry, "
                + "and contact support if the problem persists.");
        return problem;
    }
}
