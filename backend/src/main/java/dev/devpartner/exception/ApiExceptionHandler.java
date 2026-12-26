package dev.devpartner.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * An exception handler turns a Java error into a response the frontend can read.
 * <p>Responsibility — When SkillPolicy rejects a skill, send the reason back to the editor with HTTP
 * status 400.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(InvalidSkillsException.class)
    public ProblemDetail invalidSkills(InvalidSkillsException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }
}
