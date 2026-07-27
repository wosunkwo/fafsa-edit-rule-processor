package io.github.wosunkwo.fafsa.api;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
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
 *
 * <p>The one diagnostic that does cross the boundary is the <em>position</em> a parse failed at.
 * A line and column describe the shape of the request, not its contents, so they help a client
 * find their bug without this service repeating applicant data back to it.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /**
     * Malformed JSON, a bad date, or an unrecognised enum constant.
     *
     * <p>The response carries <em>where</em> the parser stopped but never <em>what</em> it was
     * reading. A caller with a truncated string or a stray comma otherwise has to bisect the
     * payload by hand to find it, and "check that the JSON is well formed" is not a useful reply to
     * a 40-line body. Position is structural, so it makes the fault findable without echoing any
     * applicant data back — which matters here because the body contains SSNs and this detail is
     * also what lands in the caller's logs.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        log.warn("Rejected unreadable request body: {}", e.getMostSpecificCause().getMessage());

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setTitle("Malformed request body");

        StringBuilder detail = new StringBuilder(
                "The request body could not be parsed as a FAFSA application. "
                        + "Check that the JSON is well formed, dates use YYYY-MM-DD, and "
                        + "dependencyStatus and maritalStatus use the documented values.");

        JsonLocation location = locationOf(e);
        if (location != null && location.getLineNr() > 0) {
            // Extension members, so a client can act on the position without parsing prose.
            problem.setProperty("line", location.getLineNr());
            detail.append(" The parser stopped at line ").append(location.getLineNr());
            if (location.getColumnNr() > 0) {
                problem.setProperty("column", location.getColumnNr());
                detail.append(", column ").append(location.getColumnNr());
            }
            detail.append('.');
        }

        problem.setDetail(detail.toString());
        return problem;
    }

    /**
     * Walks to the Jackson cause for its reported position.
     *
     * <p>Only {@code getLineNr()} and {@code getColumnNr()} are ever read. {@link JsonLocation}'s
     * {@code toString} and its content reference can embed a snippet of the source being parsed, so
     * neither is allowed anywhere near the response.
     */
    private JsonLocation locationOf(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof JsonProcessingException jsonProcessingException) {
                return jsonProcessingException.getLocation();
            }
        }
        return null;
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
