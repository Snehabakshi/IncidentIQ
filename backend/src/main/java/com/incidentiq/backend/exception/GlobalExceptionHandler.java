package com.incidentiq.backend.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(TenantAlreadyExistsException.class)
    public ProblemDetail handleTenantExists(TenantAlreadyExistsException ex){
        ProblemDetail problem =ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,ex.getMessage());
        problem.setTitle("Tenant Already Exists");
        return problem;
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation ( MethodArgumentNotValidException ex){
        Map<String,String> errors=new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error -> errors.put(error.getField(),error.getDefaultMessage()));
        ProblemDetail problem =ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Validation Failed");
        problem.setTitle("Invalid request");
        problem.setProperty("errors",errors);
        return problem;
    }
    @ExceptionHandler(TenantNotFoundException.class)
    public ProblemDetail handleTenantNotFound(TenantNotFoundException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,ex.getMessage());
        problem.setTitle("Tenant Not Found");
        return problem;
    }
    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ProblemDetail handleEmailExists(EmailAlreadyExistsException  ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,ex.getMessage());
        problem.setTitle("Email Already Registered");
        return problem;

    }
    @ExceptionHandler(InvalidCredentialsException.class)
    public ProblemDetail handleInvalidCredentials(InvalidCredentialsException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,ex.getMessage());
        problem.setTitle("Authentication failed");
        return problem;
    }
    @ExceptionHandler(ApiKeyNotFoundException.class)
    public ProblemDetail handleKeyNotFound(ApiKeyNotFoundException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,ex.getMessage());
        problem.setTitle("API KEY not found");
        return problem;
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Request body is missing, malformed, or has an invalid value");
        problem.setTitle("Invalid request");
        return problem;
    }
    @ExceptionHandler(EventPublishException.class)
    public ProblemDetail handlePublishFailure(EventPublishException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,"Event could not be queued, please retry");
        problem.setTitle("Event queue unavailable");
        return problem;
    }
    @ExceptionHandler(IncidentNotFoundException.class)
    public ProblemDetail handleIncidentNotFound(IncidentNotFoundException ex) {
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Incident not found");
        return problem;
    }
    @ExceptionHandler(SuggestionNotFoundException.class)
    public ProblemDetail handleSuggestionNotFound(SuggestionNotFoundException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,ex.getMessage());
        problem.setTitle("Suggestion Not Found");
        return problem;
    }
    @ExceptionHandler(LlmUnavailableException.class)
    public ProblemDetail handleLlmUnavailable(LlmUnavailableException ex){
        ProblemDetail problem=ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The AI suggestion service is temporarily unavailable. Please try again later.");
        problem.setTitle("AI Service Unavailable");
        return problem;
    }

}
