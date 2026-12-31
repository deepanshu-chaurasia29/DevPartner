package dev.devpartner.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * An exception handler turns a Java error into a response the frontend can read.
 * <p>Responsibility — Tell the editor what needs fixing or when a newer list needs review.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ProblemDetail conflict() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "These details are already in use. Review and try again.");
    }

    @ExceptionHandler(StaleSkillsException.class)
    public ProblemDetail staleSkills(StaleSkillsException error) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
        problem.setProperty("current", error.current());
        return problem;
    }

    @ExceptionHandler({InvalidSkillsException.class, InvalidProfileException.class})
    public ProblemDetail invalidEdit(RuntimeException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }
}
